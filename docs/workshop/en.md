[b]Taskbar Lyrics · Enhanced (final)[/b]
Salt Player's lyrics on your Windows taskbar: word-by-word highlighting, a live audio spectrum and smooth track-change animation. Free and open source.

[hr][/hr]

[b]Maintenance status[/b]
v1.25.5 is the final release. Features and stability are considered complete; the project is no longer maintained and will not be updated for future Salt Player / Workshop API changes. Source code and historical releases remain available. Compatible with Salt Player for Windows 1.20.x.

[hr][/hr]

[b]What it does[/b]

[b]Word-by-word lyrics[/b]
[list]
[*] Character-level highlighting that stays in sync
[*] Reads Enhanced LRC, TTML and YRC / QQ word lyrics
[*] Long notes gently scale up and glow; sung and unsung text are easy to tell apart
[*] Two-line layout: translation or next line; Japanese romaji mode uses three rows
[*] Embedded lyrics from mp3 / flac / m4a / ogg / opus / ape / wv / aiff / dsf / wav, with a sidecar .lrc fallback
[/list]

[b]Live audio spectrum[/b]
[list]
[*] Analyzes what the player is actually playing (WASAPI loopback + 2048-point FFT)
[*] 1 to 9 bars, with peak caps, glow and gradient toggles
[*] Four styles: bars / pills / dots / wave, with adjustable bar width
[*] Only reacts to the player; notification sounds and web videos will not shake the bars
[*] Falls back to a simulated rhythm when capture is unavailable
[/list]

[b]Look, font and colors[/b]
[list]
[*] Built-in MiSans VF is the default font; Korean / Cyrillic / Thai lyrics fall back to suitable system fonts per line
[*] Colors are derived from the album cover (Monet); grayscale covers use monochrome Monet instead of keeping the previous song's colors
[*] Left/right swipe can use push, crossfade or zoom; vertical swipes always use the vertical push animation
[*] The background pill follows the line length; corner radius, border and opacity are adjustable
[/list]

[b]Clicks and gestures[/b]
[list]
[*] Click the cover / lyrics / visualizer to pause, go back or skip
[*] Swipe left or right on the lyrics to change track (right = previous, left = next)
[*] Swipe up for next and down for previous (vertical swipes always use the vertical push, more sensitive)
[*] Empty areas never block taskbar clicks
[/list]

[b]Performance and displays[/b]
[list]
[*] Frame-rate tiers (auto / 30 / 60 / 120) plus a low-performance mode
[*] Animations are aligned to the compositor; static frames only repaint changed regions
[*] No repaint while hidden or truly static, so idle CPU stays low
[*] Secondary taskbars are supported, with hot-plug detection
[/list]

[hr][/hr]

[b]Quick start[/b]
[list]
[*] Subscribe, then enable the mod under Workshop -> Mod Manager
[*] Restart Salt Player and allow the "library read" permission
[*] Start playing - the lyrics appear on the taskbar
[/list]

Settings: Salt Player -> Settings -> Workshop -> "Taskbar Lyrics · Enhanced" (searchable).

[hr][/hr]

[b]Settings highlights[/b]
[list]
[*] 13 groups / 66 settings / 102 controls, with search and precise numeric input
[*] Theme presets: save layout, font, background, cover and spectrum as named themes and share them
[*] Full settings export/import as a plain-text backup
[*] Config files carry a version number; removed-feature keys are cleaned up on upgrade without touching user data
[/list]

[hr][/hr]

[b]FAQ[/b]

[b]Lyrics do not show up?[/b]
Grant the "library read" permission, and make sure the song has embedded lyrics or a sidecar .lrc file.

[b]Korean text shows as boxes?[/b]
The system lacks a suitable font. Install a Korean font (e.g. Malgun Gothic / Noto Sans) and restart the player.

[b]The spectrum is flat or shows a simulated rhythm?[/b]
Live spectrum needs .NET Framework 4 (included in Windows 10/11). Keep the system updated; if security software blocked it once, it retries automatically.

[b]Can I use it with another taskbar lyrics plugin?[/b]
No, they conflict - enable only one.

[b]Which systems are supported?[/b]
Windows 10 / 11 with Salt Player for Windows 1.20.x.

[b]Will it be updated?[/b]
No. v1.25.5 is the final release; the project is archived and will not follow future host updates. Feel free to fork it if you need to keep maintaining it.

[hr][/hr]

[b]Recent changes (1.25.5, final)[/b]
[list]
[*] Fix: with "Japanese romaji" and a translation, text alignment only moved the translation; now the whole group (romaji / main lyric / translation) aligns together
[*] Fix: a single `・` / `〜` / halfwidth katakana made the whole Japanese line fall back to a system font; display-layer normalization now keeps it in the built-in MiSans
[*] Fix: with "Japanese romaji" enabled, the previous line appeared indented during transitions; main line and romaji could be misaligned; the main lyric could be ellipsized with space to spare
[*] Multilingual: Korean / Cyrillic / Thai lyrics fall back to system fonts per line; grayscale covers use monochrome Monet; internal refactor and pixel-regression tests (500 tests passing)
[*] This project is no longer maintained; this is the final release
[/list]

[hr][/hr]

[b]Open source and credits[/b]
[list]
[*] wen125dukhvuidh/spw-taskbar-lyrics (MIT): the original base of this project
[*] ANYNC/TaskbarLyrics (MIT): taskbar embedding approach and visual parameters reference
[*] GaBoron/SPW-island (GPL-3.0): visualizer and motion design reference
[*] MiSans (Xiaomi): built-in default font, used as an embedded font
[*] JNA: native interop
[/list]

Source: https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced
When reporting issues, include Salt Player version, Windows version, reproduction steps and Settings -> Tools & backup -> "Copy diagnostics". It only reads memory - nothing is written or uploaded.
