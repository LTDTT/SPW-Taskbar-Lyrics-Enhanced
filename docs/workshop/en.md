[b]Taskbar Lyrics · Enhanced[/b]
Salt Player's lyrics on your Windows taskbar: word-by-word highlighting, a live audio spectrum and smooth motion. Free and open source.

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

[b]Look, font and switch animation[/b]
[list]
[*] Left/right swipe can use push, crossfade or zoom, each with matching feedback
[*] Built-in MiSans VF (variable font) is the default, tuned for it; system fonts can still be used
[*] Colors are derived from the album cover (Monet-style), with smooth transitions between tracks
[*] The background pill follows the line length; corner radius, border and opacity are adjustable
[/list]

[b]Clicks and gestures[/b]
[list]
[*] Click the cover / lyrics / visualizer to pause, go back or skip
[*] Swipe left or right on the lyrics to change track (right = previous, left = next)
[*] Swipe up for next and down for previous (vertical swipes always use the vertical push animation)
[*] A tap on the lyrics pauses / resumes by default; empty areas never block taskbar clicks
[/list]

[b]Performance and displays[/b]
[list]
[*] Frame-rate tiers (auto / 30 / 60 / 120) plus a low-performance mode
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

[b]FAQ[/b]

[b]Lyrics do not show up?[/b]
Grant the "library read" permission, and make sure the song has embedded lyrics or a sidecar .lrc file.

[b]The spectrum is flat or shows a simulated rhythm?[/b]
Live spectrum needs .NET Framework 4 (included in Windows 10/11). Keep the system updated; if security software blocked it once, it retries automatically.

[b]Can I use it with another taskbar lyrics plugin?[/b]
No, they conflict - enable only one.

[b]Which systems are supported?[/b]
Windows 10 / 11 with Salt Player for Windows 1.20.x.

[b]Does it upload my listening data?[/b]
No. There are no network requests; lyrics, covers and spectrum are processed locally.

[hr][/hr]

[b]Recent changes (1.20.1)[/b]
[list]
[*] New vertical swipe gestures: swipe up for next, swipe down for previous, with the vertical push animation and a lower trigger distance
[*] New track-switch animations: push / crossfade / zoom, each with matching feedback
[*] Theme presets with import/export: save and share layout, font, background, cover and spectrum settings
[*] Host API upgraded to dev25, supporting Salt Player 1.20.x
[*] Fixed fullscreen misfires, push-animation stutter/loss, pause rollback, line-change remnants
[*] 1.20.1 reverts the rendering cache that hurt animation feel; frames are painted per frame again
[/list]

[hr][/hr]

[b]Open source and credits[/b]
[list]
[*] wen125dukhvuidh/spw-taskbar-lyrics (MIT): the original base of this project
[*] ANYNC/TaskbarLyrics (MIT): taskbar embedding approach and visual parameters reference
[*] GaBoron/SPW-island (GPL-3.0): visualizer and motion design reference
[*] MiSans (Xiaomi): built-in default font, used as an embedded font
[*] JNA: native interop dependency
[/list]

Source: https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced
Issues and comments are welcome on GitHub; attaching Settings -> Tools & backup -> "Copy diagnostics" makes debugging much faster. It only reads memory - nothing is written or uploaded.
