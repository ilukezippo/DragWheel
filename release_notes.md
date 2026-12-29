**Drag a file, tap a key, drop it on the wheel.** Offline file converter and toolbox for Windows.

**Install:** download `DragWheel-Setup-1.2.6.exe` below and run it (asks for admin, installs to `C:\Program Files\DragWheel`).
The installer is not code-signed yet, so Windows may warn: if Edge holds the download, choose *… → Keep → Show more → Keep anyway*; if SmartScreen warns when you run it, choose *More info → Run anyway*.

**Portable:** `DragWheel-Portable-1.2.6.zip` — unzip anywhere and run `DragWheel.exe`.

Requires Windows 10 (1809+) or 11, 64-bit.

## What's new in 1.2.6

#### Fixed
- **YouTube in Float when YouTube asks "confirm you're not a bot":** YouTube sometimes blocks a home connection for a while, and then no tool can fetch its videos. DragWheel now notices, says so, and plays the video in a small Chrome (or Edge) window kept on top, where you're signed in. A float already playing carries on there from the same moment. Floats play YouTube again once YouTube stops asking
- DragWheel no longer updates yt-dlp on every link while YouTube is blocking (it doesn't help), so you hear back about 10 seconds sooner
- A crash when a float's video stopped working

