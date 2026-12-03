import json
import os
import re
import time
from pathlib import Path
from urllib.parse import urlparse, unquote
from http.cookiejar import MozillaCookieJar

import requests
from bs4 import BeautifulSoup

from dl_coursera_run import crawl, gather_dl_tasks, download, config_logger


def _slug(value):
    value = (value or "").strip()
    m = re.search(r"coursera\.org/learn/([^/?#]+)", value)
    if m:
        return m.group(1)
    return value.rstrip("/").split("/")[-1]


def _count_files(root, suffix):
    return len([p for p in Path(root).rglob("*") if p.is_file() and p.name.lower().endswith(suffix)])


def _english_subtitles(course_dir):
    result = []
    for p in sorted(Path(course_dir).rglob("*.srt")):
        n = p.name.lower()
        if n.endswith(".ar.srt"):
            continue
        if n.endswith(".en.srt"):
            result.append(p)
    if result:
        return result

    # dl_coursera uses plain .srt when only one requested language is available.
    return [
        p for p in sorted(Path(course_dir).rglob("*.srt"))
        if not p.name.lower().endswith(".ar.srt")
    ]


def _arabic_dest(src):
    name = src.name
    if name.lower().endswith(".en.srt"):
        return src.with_name(name[:-7] + ".ar.srt")
    return src.with_name(src.stem + ".ar.srt")


def _translate_text(session, text):
    if not text.strip():
        return text

    params = {
        "client": "gtx",
        "sl": "en",
        "tl": "ar",
        "dt": "t",
        "q": text,
    }

    for attempt in range(4):
        try:
            r = session.get(
                "https://translate.googleapis.com/translate_a/single",
                params=params,
                timeout=30,
            )
            r.raise_for_status()
            data = r.json()
            return "".join(
                item[0] for item in data[0]
                if item and item[0]
            )
        except Exception:
            if attempt == 3:
                raise
            time.sleep(1.5 * (attempt + 1))

    return text


def _translate_srt(src, dest):
    raw = src.read_text(encoding="utf-8-sig", errors="replace")
    blocks = re.split(r"\n\s*\n", raw.strip())
    session = requests.Session()
    session.headers["User-Agent"] = "Mozilla/5.0"

    output = []
    for block in blocks:
        lines = block.splitlines()
        if len(lines) < 3 or "-->" not in lines[1]:
            output.append(block)
            continue

        number = lines[0]
        timing = lines[1]
        text = "\n".join(lines[2:])
        try:
            arabic = _translate_text(session, text)
        except Exception:
            arabic = text
        output.append(number + "\n" + timing + "\n" + arabic)
        time.sleep(0.06)

    dest.write_text("\n\n".join(output) + "\n", encoding="utf-8")


def _fallback_arabic(course_dir):
    if list(Path(course_dir).rglob("*.ar.srt")):
        return 0

    created = 0
    for src in _english_subtitles(course_dir):
        dest = _arabic_dest(src)
        if dest.exists() and dest.stat().st_size > 100:
            continue
        _translate_srt(src, dest)
        created += 1
    return created


def _load_cookie_session(cookie_file):
    session = requests.Session()
    session.headers["User-Agent"] = "Mozilla/5.0"
    try:
        jar = MozillaCookieJar(str(cookie_file))
        jar.load(ignore_discard=True, ignore_expires=True)
        session.cookies.update(jar)
    except Exception:
        pass
    return session


def _download_external_pdfs(course_dir, cookie_file):
    root = Path(course_dir)
    session = _load_cookie_session(cookie_file)
    seen = set()
    added = 0

    for html in root.rglob("*.html"):
        try:
            soup = BeautifulSoup(
                html.read_text(encoding="utf-8", errors="ignore"),
                "html.parser",
            )
        except Exception:
            continue

        for a in soup.find_all("a", href=True):
            url = a["href"].strip()
            label = a.get_text(" ", strip=True)
            test = (url + " " + label).lower()

            if not url.startswith(("http://", "https://")):
                continue
            if not any(k in test for k in (
                ".pdf", " pdf", "handout", "worksheet", "workbook", "slides"
            )):
                continue
            if url in seen:
                continue
            seen.add(url)

            try:
                r = session.get(url, timeout=45, allow_redirects=True)
                r.raise_for_status()
                ctype = r.headers.get("content-type", "").lower()
                if not (r.content.startswith(b"%PDF") or "application/pdf" in ctype):
                    continue

                out_dir = html.parent / "PDF Resources"
                out_dir.mkdir(parents=True, exist_ok=True)
                name = unquote(Path(urlparse(url).path).name) or f"resource_{added + 1}.pdf"
                name = re.sub(r'[\\/:*?"<>|]', "_", name)
                if not name.lower().endswith(".pdf"):
                    name += ".pdf"

                dest = out_dir / name
                if not dest.exists():
                    dest.write_bytes(r.content)
                added += 1
            except Exception:
                pass

    return added


def run_download(
    course_url,
    modules,
    cookies_text,
    work_root,
    arabic_fallback=True,
    scan_pdfs=True,
):
    slug = _slug(course_url)
    if not slug:
        raise ValueError("Invalid Coursera course URL.")

    work_root = Path(work_root)
    outdir = work_root / "courses"
    outdir.mkdir(parents=True, exist_ok=True)

    state = work_root / "state"
    state.mkdir(parents=True, exist_ok=True)

    cookie_file = state / "coursera-cookies.txt"
    cookie_file.write_text(cookies_text, encoding="utf-8")

    course_dir = outdir / slug
    cache = course_dir / ".cache"
    cache.mkdir(parents=True, exist_ok=True)
    config_logger(str(cache / "main.log"))

    # Crawl the whole course first so module selection is reliable.
    soc = crawl(
        str(cookie_file),
        slug,
        str(outdir),
        False,
        include_quiz=False,
    )

    module_count = int(modules or 0)
    if module_count > 0:
        soc["modules"] = soc.get("modules", [])[:module_count]

    # Request both official languages in a single pass.
    tasks = gather_dl_tasks(
        str(outdir),
        soc,
        subtitle_langs=["en", "ar"],
    )
    download(tasks)

    fallback_created = 0
    if bool(arabic_fallback) and not list(course_dir.rglob("*.ar.srt")):
        fallback_created = _fallback_arabic(course_dir)

    pdf_added = 0
    if bool(scan_pdfs):
        pdf_added = _download_external_pdfs(course_dir, cookie_file)

    videos = _count_files(course_dir, ".mp4")
    pdfs = _count_files(course_dir, ".pdf")
    arabic = len(list(course_dir.rglob("*.ar.srt")))
    english = len([
        p for p in course_dir.rglob("*.srt")
        if p.name.lower().endswith(".en.srt")
    ])

    # If Coursera supplied only English, dl_coursera may name it simply .srt.
    if english == 0:
        english = len([
            p for p in course_dir.rglob("*.srt")
            if not p.name.lower().endswith(".ar.srt")
        ])

    result = {
        "slug": slug,
        "course_dir": str(course_dir),
        "videos": videos,
        "english_srt": english,
        "arabic_srt": arabic,
        "pdfs": pdfs,
        "fallback_arabic_created": fallback_created,
        "extra_pdfs_created": pdf_added,
    }
    return json.dumps(result, ensure_ascii=False)
