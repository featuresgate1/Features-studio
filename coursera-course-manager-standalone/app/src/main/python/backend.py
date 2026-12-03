import json
import os
import re
import time
from pathlib import Path
from urllib.parse import urlparse, unquote
from http.cookiejar import MozillaCookieJar

import requests
from bs4 import BeautifulSoup

from dl_coursera_run import crawl, gather_dl_tasks, config_logger


_CANCEL_TOKEN = "__CANCELLED__"


def _slug(value):
    value = (value or "").strip()
    m = re.search(r"coursera\.org/learn/([^/?#]+)", value)
    if m:
        return m.group(1)
    return value.rstrip("/").split("/")[-1]


def _count_files(root, suffix):
    return len([
        p for p in Path(root).rglob("*")
        if p.is_file() and p.name.lower().endswith(suffix)
    ])


def _fix_url(url):
    pattern = re.compile(r"https://github\.com/([^/]+)/([^/]+)/blob/(.+)")
    m = pattern.fullmatch(url or "")
    if m:
        return (
            "https://raw.githubusercontent.com/"
            f"{m.group(1)}/{m.group(2)}/refs/heads/{m.group(3)}"
        )
    return url


class ProgressState:
    def __init__(self, state_dir):
        self.state_dir = Path(state_dir)
        self.state_dir.mkdir(parents=True, exist_ok=True)

        self.progress_file = self.state_dir / "progress.json"
        self.cancel_file = self.state_dir / "cancel.flag"
        self.completed_dir = self.state_dir / "completed"
        self.completed_dir.mkdir(parents=True, exist_ok=True)

        try:
            self.cancel_file.unlink()
        except FileNotFoundError:
            pass

        for marker in self.completed_dir.glob("*.txt"):
            try:
                marker.unlink()
            except OSError:
                pass

        self._marker_seq = 0
        self.write(0, "Preparing…", "Starting download engine")

    def cancelled(self):
        return self.cancel_file.exists()

    def check_cancel(self):
        if self.cancelled():
            raise RuntimeError(_CANCEL_TOKEN)

    def write(
        self,
        percent,
        status,
        detail="",
        current=0,
        total=0,
        bytes_done=0,
        bytes_total=0,
    ):
        data = {
            "percent": max(0, min(100, int(round(percent)))),
            "status": str(status or ""),
            "detail": str(detail or ""),
            "current": int(current or 0),
            "total": int(total or 0),
            "bytes_done": int(bytes_done or 0),
            "bytes_total": int(bytes_total or 0),
            "timestamp": time.time(),
        }

        tmp = self.progress_file.with_suffix(".tmp")
        tmp.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
        os.replace(tmp, self.progress_file)

    def mark_completed(self, filename):
        self._marker_seq += 1
        marker = self.completed_dir / f"{self._marker_seq:08d}.txt"
        tmp = marker.with_suffix(".tmp")
        tmp.write_text(str(Path(filename).resolve()), encoding="utf-8")
        os.replace(tmp, marker)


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

    return [
        p for p in sorted(Path(course_dir).rglob("*.srt"))
        if not p.name.lower().endswith(".ar.srt")
    ]


def _arabic_dest(src):
    name = src.name
    if name.lower().endswith(".en.srt"):
        return src.with_name(name[:-7] + ".ar.srt")
    return src.with_name(src.stem + ".ar.srt")


def _translate_text(session, text, progress):
    progress.check_cancel()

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
        progress.check_cancel()
        try:
            r = session.get(
                "https://translate.googleapis.com/translate_a/single",
                params=params,
                timeout=(10, 20),
            )
            r.raise_for_status()
            data = r.json()
            return "".join(
                item[0] for item in data[0]
                if item and item[0]
            )
        except Exception:
            progress.check_cancel()
            if attempt == 3:
                raise
            time.sleep(1.0 * (attempt + 1))

    return text


def _translate_srt(src, dest, progress, file_index, file_total):
    raw = src.read_text(encoding="utf-8-sig", errors="replace")
    blocks = re.split(r"\n\s*\n", raw.strip())
    session = requests.Session()
    session.headers["User-Agent"] = "Mozilla/5.0"

    output = []
    cue_total = max(1, len(blocks))

    for cue_index, block in enumerate(blocks):
        progress.check_cancel()

        lines = block.splitlines()
        if len(lines) < 3 or "-->" not in lines[1]:
            output.append(block)
        else:
            number = lines[0]
            timing = lines[1]
            text = "\n".join(lines[2:])

            try:
                arabic = _translate_text(session, text, progress)
            except Exception:
                progress.check_cancel()
                arabic = text

            output.append(number + "\n" + timing + "\n" + arabic)

        file_fraction = (cue_index + 1) / cue_total
        overall_fraction = (file_index + file_fraction) / max(1, file_total)
        percent = 85 + (overall_fraction * 8)

        progress.write(
            percent,
            "Creating Arabic subtitles…",
            f"{file_index + 1}/{file_total} · {src.parent.name}",
            file_index + 1,
            file_total,
        )

        time.sleep(0.03)

    progress.check_cancel()
    dest.write_text("\n\n".join(output) + "\n", encoding="utf-8")
    progress.mark_completed(dest)


def _fallback_arabic(course_dir, progress):
    sources = _english_subtitles(course_dir)

    missing = []
    for src in sources:
        dest = _arabic_dest(src)
        if not dest.exists() or dest.stat().st_size <= 100:
            missing.append((src, dest))

    if not missing:
        progress.write(93, "Arabic subtitles ready", "No fallback translation needed")
        return 0

    created = 0
    total = len(missing)

    for index, (src, dest) in enumerate(missing):
        progress.check_cancel()
        _translate_srt(src, dest, progress, index, total)
        created += 1

    progress.write(93, "Arabic subtitles ready", f"{created} fallback subtitle files created")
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


def _download_external_pdfs(course_dir, cookie_file, progress):
    root = Path(course_dir)
    session = _load_cookie_session(cookie_file)
    seen = set()
    candidates = []

    progress.write(93, "Checking PDF resources…", "Scanning downloaded readings")

    for html in root.rglob("*.html"):
        progress.check_cancel()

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

            key = (str(html), url)
            if key in seen:
                continue

            seen.add(key)
            candidates.append((html, url))

    added = 0
    total = len(candidates)

    if total == 0:
        progress.write(97, "PDF resources checked", "No extra PDF links found")
        return 0

    for index, (html, url) in enumerate(candidates):
        progress.check_cancel()

        progress.write(
            93 + (4 * (index / max(1, total))),
            "Checking PDF resources…",
            f"{index + 1}/{total}",
            index + 1,
            total,
        )

        try:
            r = session.get(url, timeout=(10, 30), allow_redirects=True)
            r.raise_for_status()
            progress.check_cancel()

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

            progress.mark_completed(dest)
            added += 1

        except RuntimeError:
            raise
        except Exception:
            pass

    progress.write(97, "PDF resources checked", f"{added} extra PDF files found")
    return added


def _download_tasks(tasks, progress):
    total = len(tasks)

    if total == 0:
        progress.write(85, "Course files ready", "No network files were required")
        return

    session = requests.Session()
    session.headers["User-Agent"] = "Mozilla/5.0"

    for index, task in enumerate(tasks):
        progress.check_cancel()

        url = _fix_url(task["url"])
        filename = Path(task["filename"])
        filename.parent.mkdir(parents=True, exist_ok=True)

        display = filename.name
        parent = filename.parent.name
        if parent:
            display = f"{parent} / {display}"

        if filename.exists() and filename.stat().st_size > 0:
            progress.mark_completed(filename)
            finished_fraction = (index + 1) / total
            progress.write(
                10 + (75 * finished_fraction),
                f"Downloading {index + 1}/{total}",
                display,
                index + 1,
                total,
            )
            continue

        part = filename.with_name(filename.name + ".part")
        if part.exists():
            try:
                part.unlink()
            except OSError:
                pass

        last_error = None

        for attempt in range(3):
            progress.check_cancel()
            bytes_done = 0

            try:
                with session.get(
                    url,
                    stream=True,
                    timeout=(15, 45),
                    allow_redirects=True,
                ) as r:
                    r.raise_for_status()

                    try:
                        bytes_total = int(r.headers.get("content-length") or 0)
                    except Exception:
                        bytes_total = 0

                    with open(part, "wb") as out:
                        last_progress_write = 0.0

                        for chunk in r.iter_content(chunk_size=256 * 1024):
                            progress.check_cancel()

                            if not chunk:
                                continue

                            out.write(chunk)
                            bytes_done += len(chunk)

                            now = time.monotonic()
                            if now - last_progress_write >= 0.25:
                                if bytes_total > 0:
                                    file_fraction = min(1.0, bytes_done / bytes_total)
                                else:
                                    file_fraction = 0.0

                                overall_fraction = (index + file_fraction) / total
                                percent = 10 + (75 * overall_fraction)

                                progress.write(
                                    percent,
                                    f"Downloading {index + 1}/{total}",
                                    display,
                                    index + 1,
                                    total,
                                    bytes_done,
                                    bytes_total,
                                )
                                last_progress_write = now

                progress.check_cancel()
                os.replace(part, filename)
                progress.mark_completed(filename)

                finished_fraction = (index + 1) / total
                progress.write(
                    10 + (75 * finished_fraction),
                    f"Downloading {index + 1}/{total}",
                    display,
                    index + 1,
                    total,
                    bytes_done,
                    bytes_total,
                )

                last_error = None
                break

            except RuntimeError as exc:
                if str(exc) == _CANCEL_TOKEN:
                    try:
                        part.unlink()
                    except OSError:
                        pass
                    raise
                last_error = exc

            except Exception as exc:
                last_error = exc

            try:
                part.unlink()
            except OSError:
                pass

            if attempt < 2:
                progress.write(
                    10 + (75 * (index / total)),
                    f"Retrying file {index + 1}/{total}",
                    display,
                    index + 1,
                    total,
                )
                time.sleep(1.5 * (attempt + 1))

        if last_error is not None:
            raise last_error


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
    progress = ProgressState(state)

    cookie_file = state / "coursera-cookies.txt"
    cookie_file.write_text(cookies_text, encoding="utf-8")

    course_dir = outdir / slug
    cache = course_dir / ".cache"
    cache.mkdir(parents=True, exist_ok=True)
    config_logger(str(cache / "main.log"))

    progress.check_cancel()
    progress.write(2, "Scanning course…", "Connecting to Coursera")

    soc = crawl(
        str(cookie_file),
        slug,
        str(outdir),
        False,
        include_quiz=False,
    )

    progress.check_cancel()
    progress.write(8, "Course found", "Preparing lessons and files")

    module_count = int(modules or 0)
    if module_count > 0:
        soc["modules"] = soc.get("modules", [])[:module_count]

    tasks = gather_dl_tasks(
        str(outdir),
        soc,
        subtitle_langs=["en", "ar"],
    )

    progress.check_cancel()
    progress.write(
        10,
        "Starting downloads…",
        f"{len(tasks)} network files",
        0,
        len(tasks),
    )

    _download_tasks(tasks, progress)

    progress.check_cancel()
    progress.write(85, "Course files downloaded", "Checking subtitles")

    fallback_created = 0
    if bool(arabic_fallback):
        fallback_created = _fallback_arabic(course_dir, progress)
    else:
        progress.write(93, "Subtitles ready", "Automatic Arabic fallback is off")

    progress.check_cancel()

    pdf_added = 0
    if bool(scan_pdfs):
        pdf_added = _download_external_pdfs(course_dir, cookie_file, progress)
    else:
        progress.write(97, "PDF scan skipped", "Extra PDF search is off")

    progress.check_cancel()
    progress.write(98, "Finalizing course…", "Preparing final files")

    videos = _count_files(course_dir, ".mp4")
    pdfs = _count_files(course_dir, ".pdf")
    arabic = len(list(course_dir.rglob("*.ar.srt")))
    english = len([
        p for p in course_dir.rglob("*.srt")
        if p.name.lower().endswith(".en.srt")
    ])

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
