# Coursera Course Manager

Android APK that uses Termux as the download engine.

## Features
- Coursera URL input.
- Full course or first 1–5 modules.
- Local download to `Download/Coursera/<slug>`.
- Optional Google Drive destination through `rclone`.
- Keeps English subtitles downloaded with the course.
- Tries official Arabic SRT subtitles and places `.ar.srt` beside matching videos.
- Optional MP4 copy with an internal Arabic subtitle track.
- Finds real PDF files linked from downloaded readings.
- Final audit written to `Download/CourseraManager.log`.
- WebView login plus manual Netscape Cookie-Editor import.

## Google Drive
Tap **ربط Google Drive لأول مرة**, then in Termux run `rclone config`.
Create a remote named exactly `gdrive` and choose Google Drive.
When Drive is selected, the app uploads to:

`gdrive:Coursera/<course-slug>`

If "keep local copy" is disabled, the local course is deleted only after a successful Drive upload.

## First-run Termux setup
The app copies a one-time setup command that installs:
- Python
- FFmpeg
- rclone
- dl_coursera
- coursera-transcripts
- BeautifulSoup / requests / arabic-reshaper

It also enables `allow-external-apps=true`.

## Access
The app only downloads Coursera content that the authenticated account can access.
