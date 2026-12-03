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


class DownloadCancelled(Exception):
    pass


UNKNOWN_WEIGHT = 1024 * 1024
CHUNK_SIZE = 256 * 1024


def _slug(value):
    value = (value or "").strip()
    m = re.search(r"coursera\.org/learn/([^/?#]+)", value)
    if m:
        return m.group(1)
    return value.rstrip("/").split("/")[-1]


def _cancelled(callback):
    try:
        return bool(callback.isCancelled())
    except Exception:
        return False


def _check_cancel(callback):
    if _cancelled(callback):
        raise DownloadCancelled("Download stopped by user.")


def _progress(callback, percent, status, detail=""):
    _check_cancel(callback)
    percent = max(0, min(100, int(percent)))
    try:
        callback.onProgress(percent, str(status), str(detail or ""))
    except Exception:
        pass


def _file_complete(callback, course_dir, file_path):
    _check_cancel(callback)
    file_path = Path(file_path)
    if not file_path.exists() or not file_path.is_file():
        return
    try:
        rel = file_path.relative_to(course_dir).as_posix()
    except Exception:
        return
    try:
        callback.onFileComplete(str(file_path), rel)
    except Exception as exc:
        raise RuntimeError(f"Could not save {rel}: {exc}")


def _format_bytes(value):
    value = float(max(0, value))
    units = ["B", "KB", "MB", "GB", "TB"]
    index = 0
    while value >= 1024 and index < len(units) - 1:
        value /= 1024.0
        index += 1
    if index == 0:
        return f"{int(value)} {units[index]}"
    return f"{value:.1f} {units[index]}"


def _count_files(root, suffix):
    return len([
        p for p in Path(root).rglob("*")
        if p.is_file() and p.name.lower().endswith(suffix)
    ])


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


def _translate_text(session, text, callback):
    _check_cancel(callback)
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
        _check_cancel(callback)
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
            time.sleep(1.2 * (attempt + 1))

    return text


def _translate_srt(src, dest, callback, file_index, file_total):
    raw = src.read_text(encoding="utf-8-sig", errors="replace")
    blocks = re.split(r"\n\s*\n", raw.strip())
    session = requests.Session()
    session.headers["User-Agent"] = "Mozilla/5.0"

    output = []
    last_update = 0.0

    for block_index, block in enumerate(blocks, 1):
        _check_cancel(callback)

        lines = block.splitlines()
        if len(lines) < 3 or "-->" not in lines[1]:
            output.append(block)
        else:
            number = lines[0]
            timing = lines[1]
            text = "\n".join(lines[2:])
            try:
                arabic = _translate_text(session, text, callback)
            except DownloadCancelled:
                raise
            except Exception:
                arabic = text

            output.append(number + "\n" + timing + "\n" + arabic)

        now = time.time()
        if now - last_update > 0.35 or block_index == len(blocks):
            file_fraction = block_index / max(1, len(blocks))
            total_fraction = ((file_index - 1) + file_fraction) / max(1, file_total)
            percent = 89 + int(total_fraction * 4)
            _progress(
                callback,
                percent,
                "Creating Arabic subtitles…",
                f"{file_index}/{file_total} subtitle files",
            )
            last_update = now

    dest.write_text("\n\n".join(output) + "\n", encoding="utf-8")


def _fallback_arabic(course_dir, callback):
    sources = _english_subtitles(course_dir)
    missing = []

    for src in sources:
        dest = _arabic_dest(src)
        if not (dest.exists() and dest.stat().st_size > 100):
            missing.append((src, dest))

    if not missing:
        return 0

    created = 0
    for index, (src, dest) in enumerate(missing, 1):
        _check_cancel(callback)
        _translate_srt(src, dest, callback, index, len(missing))
        _file_complete(callback, Path(course_dir), dest)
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


def _remote_size(session, url, callback):
    _check_cancel(callback)
    try:
        response = session.head(
            url,
            allow_redirects=True,
            timeout=12,
        )
        if response.ok:
            value = response.headers.get("content-length")
            if value and value.isdigit():
                return int(value)
    except Exception:
        pass
    return 0


def _preflight_sizes(tasks, callback):
    session = requests.Session()
    session.headers["User-Agent"] = "Mozilla/5.0"
    sizes = []
    total_tasks = len(tasks)

    for index, task in enumerate(tasks, 1):
        _check_cancel(callback)

        filename = Path(task["filename"])
        if filename.exists() and filename.stat().st_size > 0:
            size = filename.stat().st_size
        else:
            size = _remote_size(session, task["url"], callback)

        sizes.append(size)

        percent = 5 + int((index / max(1, total_tasks)) * 4)
        _progress(
            callback,
            percent,
            "Checking download size…",
            f"{index}/{total_tasks} files",
        )

    return sizes


def _download_tasks(tasks, sizes, course_dir, callback):
    total_files = len(tasks)
    if total_files == 0:
        _progress(callback, 88, "No downloadable files found", "")
        return

    session = requests.Session()
    session.headers["User-Agent"] = "Mozilla/5.0"

    weights = [
        size if size > 0 else UNKNOWN_WEIGHT
        for size in sizes
    ]
    total_weight = max(1, sum(weights))
    done_weight = 0

    for index, task in enumerate(tasks, 1):
        _check_cancel(callback)

        url = task["url"]
        filename = Path(task["filename"])
        filename.parent.mkdir(parents=True, exist_ok=True)

        weight = weights[index - 1]

        if filename.exists() and filename.stat().st_size > 0:
            _file_complete(callback, course_dir, filename)
            done_weight += weight
            overall = 10 + int(78 * (done_weight / total_weight))
            _progress(
                callback,
                overall,
                "Downloading course…",
                f"{index}/{total_files} files · {_format_bytes(done_weight)} / {_format_bytes(total_weight)}",
            )
            continue

        part = Path(str(filename) + ".part")
        existing = part.stat().st_size if part.exists() else 0
        headers = {}

        if existing > 0:
            headers["Range"] = f"bytes={existing}-"

        response = session.get(
            url,
            stream=True,
            allow_redirects=True,
            timeout=(20, 90),
            headers=headers,
        )
        response.raise_for_status()

        if existing > 0 and response.status_code != 206:
            existing = 0
            if part.exists():
                part.unlink()

        response_length = response.headers.get("content-length")
        response_length = int(response_length) if response_length and response_length.isdigit() else 0
        actual_total = existing + response_length if response_length > 0 else 0

        if sizes[index - 1] <= 0 and actual_total > 0:
            total_weight += actual_total - weights[index - 1]
            weights[index - 1] = actual_total
            weight = actual_total

        mode = "ab" if existing > 0 else "wb"
        received = existing
        last_update = 0.0

        with open(part, mode) as output:
            for chunk in response.iter_content(chunk_size=CHUNK_SIZE):
                _check_cancel(callback)
                if not chunk:
                    continue

                output.write(chunk)
                received += len(chunk)

                now = time.time()
                if now - last_update >= 0.25:
                    current_weight = min(weight, received)
                    global_fraction = (done_weight + current_weight) / max(1, total_weight)
                    overall = 10 + int(78 * min(1.0, global_fraction))
                    _progress(
                        callback,
                        overall,
                        "Downloading course…",
                        f"{index}/{total_files} files · {filename.name} · {_format_bytes(received)}",
                    )
                    last_update = now

        part.replace(filename)

        # Save each completed file to the selected phone/Drive folder immediately.
        _file_complete(callback, course_dir, filename)

        done_weight += weight
        overall = 10 + int(78 * min(1.0, done_weight / max(1, total_weight)))
        _progress(
            callback,
            overall,
            "Downloading course…",
            f"{index}/{total_files} files · {_format_bytes(done_weight)} / {_format_bytes(total_weight)}",
        )


def _publish_generated_files(course_dir, task_files, callback):
    task_files = {str(Path(p).resolve()) for p in task_files}

    for file_path in sorted(Path(course_dir).rglob("*")):
        _check_cancel(callback)
        if not file_path.is_file():
            continue
        if ".cache" in file_path.parts:
            continue
        if file_path.name.endswith(".part"):
            continue
        if str(file_path.resolve()) in task_files:
            continue
        _file_complete(callback, Path(course_dir), file_path)


def _download_external_pdfs(course_dir, cookie_file, callback):
    root = Path(course_dir)
    session = _load_cookie_session(cookie_file)
    seen = set()
    added = 0
    html_files = list(root.rglob("*.html"))

    for html_index, html in enumerate(html_files, 1):
        _check_cancel(callback)
        _progress(
            callback,
            93,
            "Checking PDF resources…",
            f"{html_index}/{max(1, len(html_files))} readings",
        )

        try:
            soup = BeautifulSoup(
                html.read_text(encoding="utf-8", errors="ignore"),
                "html.parser",
            )
        except Exception:
            continue

        for a in soup.find_all("a", href=True):
            _check_cancel(callback)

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

                _file_complete(callback, root, dest)
                added += 1
            except DownloadCancelled:
                raise
            except Exception:
                pass

    return added


def run_download(
    course_url,
    modules,
    cookies_text,
    work_root,
    callback,
    arabic_fallback=True,
    scan_pdfs=True,
):
    slug = _slug(course_url)
    if not slug:
        raise ValueError("Invalid Coursera course URL.")

    callback.onCourseReady(slug)
    _progress(callback, 1, "Connecting to Coursera…", "Reading course structure")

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

    _check_cancel(callback)

    soc = crawl(
        str(cookie_file),
        slug,
        str(outdir),
        False,
        include_quiz=False,
    )

    _progress(
        callback,
        4,
        "Course scanned",
        f"{len(soc.get('modules', []))} modules found",
    )

    module_count = int(modules or 0)
    if module_count > 0:
        soc["modules"] = soc.get("modules", [])[:module_count]

    _check_cancel(callback)

    tasks = gather_dl_tasks(
        str(outdir),
        soc,
        subtitle_langs=["en", "ar"],
    )

    # Publish HTML/readings generated by gather_dl_tasks immediately.
    _publish_generated_files(
        course_dir,
        [task["filename"] for task in tasks],
        callback,
    )

    sizes = _preflight_sizes(tasks, callback)
    _progress(
        callback,
        9,
        "Ready to download",
        f"{len(tasks)} files",
    )

    _download_tasks(tasks, sizes, course_dir, callback)

    fallback_created = 0
    if bool(arabic_fallback):
        fallback_created = _fallback_arabic(course_dir, callback)

    pdf_added = 0
    if bool(scan_pdfs):
        pdf_added = _download_external_pdfs(course_dir, cookie_file, callback)

    _progress(callback, 94, "Finalizing course…", "Checking downloaded files")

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
