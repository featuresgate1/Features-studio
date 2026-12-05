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


def _fix_url(url):
    pattern = re.compile(r"https://github\.com/([^/]+)/([^/]+)/blob/(.+)")
    m = pattern.fullmatch(url or "")
    if m:
        return (
            "https://raw.githubusercontent.com/"
            f"{m.group(1)}/{m.group(2)}/refs/heads/{m.group(3)}"
        )
    return url


def _count_files(root, suffix):
    return len([
        p for p in Path(root).rglob("*")
        if p.is_file() and p.name.lower().endswith(suffix)
    ])


class Reporter:
    def __init__(self, callback, course_dir):
        self.callback = callback
        self.course_dir = Path(course_dir).resolve()

    def check_cancel(self):
        try:
            if bool(self.callback.isCancelled()):
                raise RuntimeError(_CANCEL_TOKEN)
        except RuntimeError:
            raise
        except Exception:
            pass

    def progress(self, percent, status, detail=""):
        self.check_cancel()
        value = max(0, min(100, int(round(percent))))
        try:
            self.callback.onProgress(value, str(status or ""), str(detail or ""))
        except Exception:
            pass

    def completed(self, filename):
        self.check_cancel()

        path = Path(filename).resolve()
        try:
            relative = path.relative_to(self.course_dir)
        except ValueError:
            return

        relative_text = str(relative).replace("\\", "/")

        if relative_text.startswith(".cache/"):
            return

        self.callback.onFileComplete(
            str(path),
            relative_text,
        )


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


def _translate_text(session, text, reporter):
    reporter.check_cancel()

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
        reporter.check_cancel()

        try:
            r = session.get(
                "https://translate.googleapis.com/translate_a/single",
                params=params,
                timeout=(10, 20),
            )
            r.raise_for_status()

            data = r.json()

            return "".join(
                item[0]
                for item in data[0]
                if item and item[0]
            )

        except Exception:
            reporter.check_cancel()

            if attempt == 3:
                raise

            time.sleep(1.0 * (attempt + 1))

    return text


def _translate_srt(
    src,
    dest,
    reporter,
    file_index,
    file_total,
):
    raw = src.read_text(
        encoding="utf-8-sig",
        errors="replace",
    )

    blocks = re.split(
        r"\n\s*\n",
        raw.strip(),
    )

    session = requests.Session()
    session.headers["User-Agent"] = "Mozilla/5.0"

    output = []
    cue_total = max(1, len(blocks))

    for cue_index, block in enumerate(blocks):
        reporter.check_cancel()

        lines = block.splitlines()

        if len(lines) < 3 or "-->" not in lines[1]:
            output.append(block)

        else:
            number = lines[0]
            timing = lines[1]
            text = "\n".join(lines[2:])

            try:
                arabic = _translate_text(
                    session,
                    text,
                    reporter,
                )
            except Exception:
                reporter.check_cancel()
                arabic = text

            output.append(
                number + "\n" +
                timing + "\n" +
                arabic
            )

        file_fraction = (cue_index + 1) / cue_total
        overall_fraction = (
            file_index + file_fraction
        ) / max(1, file_total)

        percent = 80 + (overall_fraction * 8)

        reporter.progress(
            percent,
            "Creating Arabic subtitles…",
            f"{file_index + 1}/{file_total} · {src.parent.name}",
        )

        time.sleep(0.03)

    reporter.check_cancel()

    dest.write_text(
        "\n\n".join(output) + "\n",
        encoding="utf-8",
    )

    reporter.completed(dest)


def _fallback_arabic(course_dir, reporter):
    sources = _english_subtitles(course_dir)

    missing = []

    for src in sources:
        dest = _arabic_dest(src)

        if (
            not dest.exists()
            or dest.stat().st_size <= 100
        ):
            missing.append((src, dest))

    if not missing:
        reporter.progress(
            88,
            "Arabic subtitles ready",
            "Official Arabic subtitles are available.",
        )
        return 0

    total = len(missing)
    created = 0

    for index, (src, dest) in enumerate(missing):
        reporter.check_cancel()

        _translate_srt(
            src,
            dest,
            reporter,
            index,
            total,
        )

        created += 1

    reporter.progress(
        88,
        "Arabic subtitles ready",
        f"{created} Arabic subtitle files created.",
    )

    return created


def _load_cookie_session(cookie_file):
    session = requests.Session()
    session.headers["User-Agent"] = "Mozilla/5.0"

    try:
        jar = MozillaCookieJar(str(cookie_file))
        jar.load(
            ignore_discard=True,
            ignore_expires=True,
        )
        session.cookies.update(jar)

    except Exception:
        pass

    return session


def _download_external_pdfs(
    course_dir,
    cookie_file,
    reporter,
):
    root = Path(course_dir)
    session = _load_cookie_session(cookie_file)

    seen = set()
    candidates = []

    reporter.progress(
        88,
        "Checking PDF resources…",
        "Scanning downloaded readings.",
    )

    for html in root.rglob("*.html"):
        reporter.check_cancel()

        try:
            soup = BeautifulSoup(
                html.read_text(
                    encoding="utf-8",
                    errors="ignore",
                ),
                "html.parser",
            )
        except Exception:
            continue

        for a in soup.find_all("a", href=True):
            url = a["href"].strip()
            label = a.get_text(" ", strip=True)

            test = (url + " " + label).lower()

            if not url.startswith(
                ("http://", "https://")
            ):
                continue

            if not any(
                key in test
                for key in (
                    ".pdf",
                    " pdf",
                    "handout",
                    "worksheet",
                    "workbook",
                    "slides",
                )
            ):
                continue

            key = (str(html), url)

            if key in seen:
                continue

            seen.add(key)
            candidates.append((html, url))

    total = len(candidates)

    if total == 0:
        reporter.progress(
            94,
            "PDF resources checked",
            "No extra PDF links found.",
        )
        return 0

    added = 0

    for index, (html, url) in enumerate(candidates):
        reporter.check_cancel()

        reporter.progress(
            88 + (6 * (index / max(1, total))),
            "Checking PDF resources…",
            f"{index + 1}/{total}",
        )

        try:
            r = session.get(
                url,
                timeout=(10, 30),
                allow_redirects=True,
            )
            r.raise_for_status()

            reporter.check_cancel()

            content_type = (
                r.headers
                .get("content-type", "")
                .lower()
            )

            if not (
                r.content.startswith(b"%PDF")
                or "application/pdf" in content_type
            ):
                continue

            out_dir = html.parent / "PDF Resources"
            out_dir.mkdir(
                parents=True,
                exist_ok=True,
            )

            name = (
                unquote(
                    Path(
                        urlparse(url).path
                    ).name
                )
                or f"resource_{added + 1}.pdf"
            )

            name = re.sub(
                r'[\\/:*?"<>|]',
                "_",
                name,
            )

            if not name.lower().endswith(".pdf"):
                name += ".pdf"

            dest = out_dir / name

            if not dest.exists():
                dest.write_bytes(r.content)

            reporter.completed(dest)
            added += 1

        except RuntimeError:
            raise

        except Exception:
            pass

    reporter.progress(
        94,
        "PDF resources checked",
        f"{added} extra PDF files found.",
    )

    return added


def _download_tasks(tasks, reporter):
    total = len(tasks)

    if total == 0:
        reporter.progress(
            80,
            "Course files ready",
            "No additional network files were required.",
        )
        return

    session = requests.Session()
    session.headers["User-Agent"] = "Mozilla/5.0"

    for index, task in enumerate(tasks):
        reporter.check_cancel()

        url = _fix_url(task["url"])
        filename = Path(task["filename"])

        filename.parent.mkdir(
            parents=True,
            exist_ok=True,
        )

        display = filename.name
        if filename.parent.name:
            display = filename.parent.name + " / " + filename.name

        if filename.exists() and filename.stat().st_size > 0:
            reporter.completed(filename)
            reporter.progress(
                10 + (70 * ((index + 1) / total)),
                f"Downloading {index + 1}/{total}",
                display,
            )
            continue

        part = filename.with_name(filename.name + ".part")
        last_error = None

        for attempt in range(4):
            reporter.check_cancel()

            resume_from = part.stat().st_size if part.exists() else 0
            headers = {}

            if resume_from > 0:
                headers["Range"] = f"bytes={resume_from}-"

            try:
                with session.get(
                    url,
                    stream=True,
                    timeout=(15, 45),
                    allow_redirects=True,
                    headers=headers,
                ) as response:

                    # If the server accepts Range, continue appending.
                    # If it ignores Range and returns 200, restart only this file.
                    if resume_from > 0 and response.status_code == 206:
                        mode = "ab"
                        bytes_done = resume_from

                        content_range = response.headers.get("content-range", "")
                        m = re.search(r"/(\d+)$", content_range)

                        if m:
                            bytes_total = int(m.group(1))
                        else:
                            remaining = int(response.headers.get("content-length") or 0)
                            bytes_total = resume_from + remaining if remaining else 0

                    elif resume_from > 0 and response.status_code == 416:
                        # A stale partial file: restart this file cleanly.
                        try:
                            part.unlink()
                        except OSError:
                            pass
                        continue

                    else:
                        response.raise_for_status()
                        mode = "wb"
                        bytes_done = 0

                        if resume_from > 0:
                            try:
                                part.unlink()
                            except OSError:
                                pass

                        try:
                            bytes_total = int(
                                response.headers.get("content-length") or 0
                            )
                        except Exception:
                            bytes_total = 0

                    response.raise_for_status()

                    with open(part, mode) as out:
                        last_update = 0.0

                        for chunk in response.iter_content(
                            chunk_size=256 * 1024
                        ):
                            reporter.check_cancel()

                            if not chunk:
                                continue

                            out.write(chunk)
                            bytes_done += len(chunk)

                            now = time.monotonic()
                            if now - last_update >= 0.20:
                                file_fraction = (
                                    min(1.0, bytes_done / bytes_total)
                                    if bytes_total > 0
                                    else 0.0
                                )

                                overall_fraction = (
                                    index + file_fraction
                                ) / total

                                percent = 10 + (70 * overall_fraction)

                                if bytes_total > 0:
                                    mb_done = bytes_done / 1048576
                                    mb_total = bytes_total / 1048576
                                    detail = (
                                        f"{display} · "
                                        f"{mb_done:.1f}/{mb_total:.1f} MB"
                                    )
                                else:
                                    detail = (
                                        f"{display} · "
                                        f"{bytes_done / 1048576:.1f} MB"
                                    )

                                if resume_from > 0:
                                    detail += " · Resumed"

                                reporter.progress(
                                    percent,
                                    f"Downloading {index + 1}/{total}",
                                    detail,
                                )

                                last_update = now

                reporter.check_cancel()

                os.replace(part, filename)
                reporter.completed(filename)

                reporter.progress(
                    10 + (70 * ((index + 1) / total)),
                    f"Downloading {index + 1}/{total}",
                    display,
                )

                last_error = None
                break

            except RuntimeError as exc:
                # Pause/stop is intentional: preserve the .part file so Resume
                # can continue from its current byte offset.
                if str(exc) == _CANCEL_TOKEN:
                    raise
                last_error = exc

            except Exception as exc:
                last_error = exc

            if attempt < 3:
                current_partial = part.stat().st_size if part.exists() else 0
                suffix = (
                    f" · {current_partial / 1048576:.1f} MB saved"
                    if current_partial > 0
                    else ""
                )

                reporter.progress(
                    10 + (70 * (index / total)),
                    f"Retrying {index + 1}/{total}",
                    display + suffix,
                )

                time.sleep(1.5 * (attempt + 1))

        if last_error is not None:
            raise last_error



def _subtitle_langs(mode):
    mode = (mode or "both").lower()
    if mode == "en":
        return ["en"]
    if mode == "ar":
        return ["ar"]
    if mode == "none":
        return []
    return ["en", "ar"]


def scan_course(
    course_url,
    cookies_text,
    work_root,
):
    slug = _slug(course_url)
    if not slug:
        raise ValueError("Invalid Coursera course URL.")

    work_root = Path(work_root)
    preview_root = work_root / "preview"
    preview_root.mkdir(parents=True, exist_ok=True)

    state = work_root / "state"
    state.mkdir(parents=True, exist_ok=True)

    cookie_file = state / "coursera-cookies.txt"
    cookie_file.write_text(cookies_text, encoding="utf-8")

    course_dir = preview_root / slug
    cache = course_dir / ".cache"
    cache.mkdir(parents=True, exist_ok=True)

    config_logger(str(cache / "preview.log"))

    soc = crawl(
        str(cookie_file),
        slug,
        str(preview_root),
        False,
        include_quiz=False,
    )

    modules = soc.get("modules", []) or []
    module_rows = []

    # Build one lightweight task list without subtitles to estimate file count/size.
    estimate_soc = dict(soc)
    tasks = gather_dl_tasks(
        str(preview_root),
        estimate_soc,
        subtitle_langs=[],
    )

    session = requests.Session()
    session.headers["User-Agent"] = "Mozilla/5.0"

    task_sizes = {}
    total_estimated = 0

    for task in tasks:
        url = _fix_url(task.get("url"))
        filename = str(task.get("filename", ""))

        if not url:
            continue

        size = 0
        try:
            r = session.head(
                url,
                timeout=(8, 12),
                allow_redirects=True,
            )
            if r.ok:
                size = int(r.headers.get("content-length") or 0)
        except Exception:
            size = 0

        task_sizes[filename] = size
        total_estimated += size

    for index, module in enumerate(modules):
        module_name = (
            module.get("name")
            or module.get("title")
            or f"Module {index + 1}"
        )

        prefix = f"{index + 1:02d}@"
        module_tasks = []

        for task in tasks:
            filename = str(task.get("filename", "")).replace("\\", "/")
            try:
                rel = str(
                    Path(filename).relative_to(course_dir)
                ).replace("\\", "/")
            except Exception:
                rel = filename

            first = rel.split("/", 1)[0] if rel else ""
            if first.startswith(prefix):
                module_tasks.append(task)

        estimated = sum(
            task_sizes.get(str(task.get("filename", "")), 0)
            for task in module_tasks
        )

        video_count = 0
        for task in module_tasks:
            name = str(task.get("filename", "")).lower()
            if name.endswith(".mp4"):
                video_count += 1

        module_rows.append({
            "index": index,
            "name": module_name,
            "videos": video_count,
            "files": len(module_tasks),
            "estimated_bytes": estimated,
        })

    title = (
        soc.get("name")
        or soc.get("title")
        or soc.get("course_name")
        or slug.replace("-", " ").title()
    )

    return json.dumps({
        "slug": slug,
        "title": title,
        "module_count": len(modules),
        "modules": module_rows,
        "estimated_bytes": total_estimated,
    }, ensure_ascii=False)


def run_download(
    course_url,
    selected_modules_json,
    cookies_text,
    work_root,
    callback,
    subtitle_mode="both",
    arabic_fallback=True,
    scan_pdfs=True,
):
    slug = _slug(course_url)

    if not slug:
        raise ValueError(
            "Invalid Coursera course URL."
        )

    work_root = Path(work_root)

    outdir = work_root / "courses"
    outdir.mkdir(
        parents=True,
        exist_ok=True,
    )

    state = work_root / "state"
    state.mkdir(
        parents=True,
        exist_ok=True,
    )

    cookie_file = (
        state /
        "coursera-cookies.txt"
    )

    cookie_file.write_text(
        cookies_text,
        encoding="utf-8",
    )

    course_dir = outdir / slug

    cache = course_dir / ".cache"
    cache.mkdir(
        parents=True,
        exist_ok=True,
    )

    config_logger(
        str(cache / "main.log")
    )

    reporter = Reporter(
        callback,
        course_dir,
    )

    callback.onCourseReady(slug)

    reporter.progress(
        2,
        "Scanning course…",
        "Connecting to Coursera.",
    )

    soc = crawl(
        str(cookie_file),
        slug,
        str(outdir),
        False,
        include_quiz=False,
    )

    reporter.progress(
        8,
        "Course found",
        "Preparing lessons and files.",
    )

    selected_indexes = []
    try:
        parsed = json.loads(selected_modules_json or "[]")
        selected_indexes = [
            int(x) for x in parsed
            if isinstance(x, (int, float)) or str(x).isdigit()
        ]
    except Exception:
        selected_indexes = []

    if selected_indexes:
        all_modules = soc.get("modules", []) or []
        soc["modules"] = [
            module
            for index, module in enumerate(all_modules)
            if index in selected_indexes
        ]

    tasks = gather_dl_tasks(
        str(outdir),
        soc,
        subtitle_langs=_subtitle_langs(subtitle_mode),
    )

    reporter.progress(
        10,
        "Starting downloads…",
        f"{len(tasks)} files queued.",
    )

    _download_tasks(
        tasks,
        reporter,
    )

    reporter.progress(
        80,
        "Course files downloaded",
        "Checking subtitles.",
    )

    fallback_created = 0

    wants_arabic = (subtitle_mode or "both").lower() in ("both", "ar")

    if bool(arabic_fallback) and wants_arabic:
        fallback_created = (
            _fallback_arabic(
                course_dir,
                reporter,
            )
        )
    else:
        reporter.progress(
            88,
            "Subtitles ready",
            "Automatic Arabic fallback is off.",
        )

    reporter.check_cancel()

    pdf_added = 0

    if bool(scan_pdfs):
        pdf_added = (
            _download_external_pdfs(
                course_dir,
                cookie_file,
                reporter,
            )
        )
    else:
        reporter.progress(
            94,
            "PDF scan skipped",
            "Extra PDF search is off.",
        )

    reporter.check_cancel()

    reporter.progress(
        94,
        "Preparing final files…",
        "Finishing readings and playlists.",
    )

    videos = _count_files(
        course_dir,
        ".mp4",
    )

    pdfs = _count_files(
        course_dir,
        ".pdf",
    )

    arabic = len(
        list(
            course_dir.rglob(
                "*.ar.srt"
            )
        )
    )

    english = len([
        p
        for p
        in course_dir.rglob("*.srt")
        if p.name.lower().endswith(
            ".en.srt"
        )
    ])

    if english == 0:
        english = len([
            p
            for p
            in course_dir.rglob("*.srt")
            if not p.name.lower().endswith(
                ".ar.srt"
            )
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

    return json.dumps(
        result,
        ensure_ascii=False,
    )
