import argparse
import base64
import re
import shutil
import subprocess
import time
from pathlib import Path
from difflib import SequenceMatcher
from urllib.parse import urlparse, unquote

DOWNLOAD = Path("/storage/emulated/0/Download")
COURSES = DOWNLOAD / "Coursera"
SUBS = DOWNLOAD / "CourseraSubs"
MERGED = DOWNLOAD / "Coursera_Merged"
STATE = Path.home() / ".coursera_course_manager"
LOG = DOWNLOAD / "CourseraManager.log"

for folder in (COURSES, SUBS, MERGED, STATE):
    folder.mkdir(parents=True, exist_ok=True)

def log(message=""):
    line = str(message)
    print(line, flush=True)
    try:
        with LOG.open("a", encoding="utf-8") as f:
            f.write(time.strftime("[%Y-%m-%d %H:%M:%S] ") + line + "\\n")
    except Exception:
        pass

def slug_from(value):
    match = re.search(r"coursera\\.org/learn/([^/?#]+)", value)
    if match:
        return match.group(1)
    return value.strip().rstrip("/").split("/")[-1]

def cauth(cookie_file):
    for line in Path(cookie_file).read_text(encoding="utf-8", errors="ignore").splitlines():
        parts = line.split("\\t")
        if len(parts) >= 7 and parts[5] == "CAUTH":
            return parts[6]
    return ""

def download_course(slug, cookie_file, modules):
    log("Downloading course...")
    if modules == 0:
        subprocess.run([
            "dl_coursera",
            "--cookies", str(cookie_file),
            "--outdir", str(COURSES),
            slug
        ], check=True)
        return

    from dl_coursera_run import crawl, gather_dl_tasks, download, config_logger

    course_dir = COURSES / slug
    cache = course_dir / ".cache"
    cache.mkdir(parents=True, exist_ok=True)
    config_logger(str(cache / "main.log"))

    for name in ("gather.json", "download.dl_tasks_failed.json"):
        p = cache / name
        if p.exists():
            p.unlink()

    soc = crawl(str(cookie_file), slug, str(COURSES))
    chosen = soc.get("modules", [])[:modules]
    soc["modules"] = chosen

    tasks = gather_dl_tasks(str(COURSES), soc)
    prefixes = tuple(f"{i:02d}@" for i in range(1, modules + 1))
    selected = []

    for task in tasks:
        filename = str(task.get("filename", "")).replace("\\\\", "/")
        try:
            rel = str(Path(filename).relative_to(course_dir)).replace("\\\\", "/")
            first = rel.split("/", 1)[0]
        except Exception:
            first = ""
        if first.startswith(prefixes) or first == "resource":
            selected.append(task)

    log(f"Selected download tasks: {len(selected)}")
    download(selected, slug, str(COURSES))

def download_arabic(slug, cookie_file):
    token = cauth(cookie_file)
    if not token:
        log("Arabic subtitles skipped: CAUTH missing.")
        return

    subprocess.run([
        "coursera-transcripts",
        "--cookie", token,
        "--slug", slug,
        "--language", "ar",
        "--format", "srt",
        "--output", str(SUBS)
    ], check=False)

def norm(value):
    value = value.lower().replace("’", "'").replace("‘", "'")
    value = re.sub(r"^\\d+@", "", value)
    value = re.sub(r"[^a-z0-9]+", " ", value)
    return " ".join(value.split())

def arabic_count(text):
    return sum(0x0600 <= ord(c) <= 0x06FF for c in text)

def repair_arabic(text):
    candidates = [text]
    for enc in ("latin1", "cp1252"):
        try:
            candidates.append(text.encode(enc).decode("utf-8"))
        except Exception:
            pass
    return max(candidates, key=arabic_count)

def place_arabic(slug):
    course = COURSES / slug
    subroot = SUBS / slug
    if not course.exists() or not subroot.exists():
        return 0

    videos = sorted(course.rglob("*.mp4"))
    subtitles = sorted(subroot.rglob("*.srt"))
    used = set()
    copied = 0

    for video in videos:
        parts = [norm(p) for p in video.relative_to(course).parts[:-1] if norm(p)]
        whole = " ".join(parts)
        candidates = []

        for sub in subtitles:
            if sub in used:
                continue
            title = norm(sub.stem)
            scores = [SequenceMatcher(None, title, whole).ratio()]
            for part in parts:
                score = SequenceMatcher(None, title, part).ratio()
                if title in part or part in title:
                    score += 0.35
                scores.append(score)
            candidates.append((max(scores), sub))

        if not candidates:
            continue

        score, sub = max(candidates, key=lambda x: x[0])
        if score < 0.30:
            continue

        used.add(sub)
        text = sub.read_text(encoding="utf-8-sig", errors="replace")
        video.with_suffix(".ar.srt").write_text(repair_arabic(text), encoding="utf-8")
        copied += 1

    log(f"Arabic SRT beside videos: {copied}")
    return copied

def download_pdfs(slug):
    try:
        import requests
        from bs4 import BeautifulSoup
    except Exception:
        log("PDF scan skipped: dependencies missing.")
        return

    course = COURSES / slug
    session = requests.Session()
    session.headers["User-Agent"] = "Mozilla/5.0"
    seen = set()
    count = 0

    for html in course.rglob("*.html"):
        try:
            rel = html.relative_to(course)
            module = rel.parts[0] if rel.parts else "Course Resources"
            soup = BeautifulSoup(html.read_text(encoding="utf-8", errors="ignore"), "html.parser")
        except Exception:
            continue

        for link in soup.find_all("a", href=True):
            url = link["href"].strip()
            label = link.get_text(" ", strip=True)
            test = (url + " " + label).lower()

            if not url.startswith(("http://", "https://")):
                continue
            if not any(word in test for word in (".pdf", " pdf", "download", "handout", "workbook", "worksheet", "slides")):
                continue
            if url in seen:
                continue
            seen.add(url)

            try:
                response = session.get(url, timeout=60, allow_redirects=True)
                response.raise_for_status()
                ctype = response.headers.get("content-type", "").lower()
                if not (response.content.startswith(b"%PDF") or "application/pdf" in ctype):
                    continue

                outdir = course / module / "PDF Resources"
                outdir.mkdir(parents=True, exist_ok=True)
                name = unquote(Path(urlparse(url).path).name) or f"resource_{count + 1}.pdf"
                name = re.sub(r'[\\\\/:*?"<>|]', "_", name)
                if not name.lower().endswith(".pdf"):
                    name += ".pdf"
                (outdir / name).write_bytes(response.content)
                count += 1
            except Exception as exc:
                log(f"PDF failed: {exc}")

    log(f"PDF resources downloaded: {count}")

def merge_arabic(slug):
    try:
        import arabic_reshaper
    except Exception:
        log("Merge skipped: arabic-reshaper missing.")
        return

    source = COURSES / slug
    target = MERGED / slug
    merged = 0

    for video in source.rglob("*.mp4"):
        ar = video.with_suffix(".ar.srt")
        if not ar.exists():
            continue

        out = target / video.relative_to(source)
        out.parent.mkdir(parents=True, exist_ok=True)

        if out.exists() and out.stat().st_size > 1024:
            merged += 1
            continue

        raw = ar.read_text(encoding="utf-8-sig", errors="replace")
        fixed_lines = []
        for line in raw.splitlines():
            stripped = line.strip()
            if not stripped or re.match(r"^\\d+$", stripped) or "-->" in line:
                fixed_lines.append(line)
            else:
                fixed_lines.append(chr(0x200F) + arabic_reshaper.reshape(line))

        fixed = STATE / "fixed_arabic.srt"
        fixed.write_text("\\n".join(fixed_lines), encoding="utf-8")

        result = subprocess.run([
            "ffmpeg", "-y", "-loglevel", "error",
            "-i", str(video), "-i", str(fixed),
            "-map", "0:v:0", "-map", "0:a?", "-map", "1:0",
            "-c:v", "copy", "-c:a", "copy", "-c:s", "mov_text",
            "-metadata:s:s:0", "language=ara",
            "-metadata:s:s:0", "title=Arabic",
            "-disposition:s:0", "default",
            str(out)
        ])
        if result.returncode == 0:
            merged += 1

    log(f"Merged MP4 files: {merged}")

def audit(slug):
    course = COURSES / slug
    videos = len(list(course.rglob("*.mp4")))
    english = len([p for p in course.rglob("*.srt") if not p.name.endswith(".ar.srt")])
    arabic = len(list(course.rglob("*.ar.srt")))
    pdfs = len(list(course.rglob("*.pdf")))
    html = len(list(course.rglob("*.html")))
    log("=== AUDIT ===")
    log(f"Videos: {videos}")
    log(f"English SRT: {english}")
    log(f"Arabic SRT: {arabic}")
    log(f"PDF files: {pdfs}")
    log(f"HTML readings: {html}")

def gdrive_ready():
    try:
        out = subprocess.check_output(["rclone", "listremotes"], text=True)
        return "gdrive:" in out.splitlines()
    except Exception:
        return False

def upload_to_drive(slug, include_merged):
    if not gdrive_ready():
        raise RuntimeError("Google Drive remote gdrive is not configured.")

    course = COURSES / slug
    remote = f"gdrive:Coursera/{slug}"
    log(f"Uploading to {remote} ...")
    subprocess.run([
        "rclone", "copy", str(course), remote,
        "--create-empty-src-dirs", "--transfers", "4", "--checkers", "8"
    ], check=True)

    if include_merged and (MERGED / slug).exists():
        subprocess.run([
            "rclone", "copy", str(MERGED / slug),
            f"gdrive:Coursera/{slug}-MP4-Arabic",
            "--create-empty-src-dirs", "--transfers", "4", "--checkers", "8"
        ], check=True)

    log("Google Drive upload complete.")

def remove_local(slug, include_merged):
    for p in (COURSES / slug, SUBS / slug):
        if p.exists():
            shutil.rmtree(p, ignore_errors=True)
    if include_merged and (MERGED / slug).exists():
        shutil.rmtree(MERGED / slug, ignore_errors=True)
    log("Local copy removed after Drive upload.")

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--course", required=True)
    parser.add_argument("--modules", type=int, default=0)
    parser.add_argument("--arabic", default="1")
    parser.add_argument("--merge", default="0")
    parser.add_argument("--pdf", default="1")
    parser.add_argument("--destination", choices=("local", "drive"), default="local")
    parser.add_argument("--keep-local", default="0")
    parser.add_argument("--cookies-b64", required=True)
    args = parser.parse_args()

    slug = slug_from(args.course)
    cookie_file = STATE / "coursera-cookies.txt"
    cookie_file.write_bytes(base64.b64decode(args.cookies_b64))

    LOG.write_text("", encoding="utf-8")
    log("=== Coursera Course Manager ===")
    log(f"Course: {slug}")
    log(f"Destination: {args.destination}")

    download_course(slug, cookie_file, max(args.modules, 0))

    if args.arabic == "1":
        download_arabic(slug, cookie_file)
        place_arabic(slug)

    if args.pdf == "1":
        download_pdfs(slug)

    audit(slug)

    include_merged = args.merge == "1"
    if include_merged:
        merge_arabic(slug)

    if args.destination == "drive":
        upload_to_drive(slug, include_merged)
        if args.keep_local != "1":
            remove_local(slug, include_merged)

    log("DONE")

if __name__ == "__main__":
    main()
