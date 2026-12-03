[b]🎵 Lyrics that live in your Windows taskbar[/b]

Word-by-word lyrics · live audio spectrum · smooth motion · free and open source

Salt Player's lyrics, right on the taskbar. No window switching — just glance down and watch the line light up.

[hr][/hr]

[b]━━━ ✨ Features ━━━[/b]

[b]📖 Real word-by-word lyrics[/b]
[list]
[*] Character-level highlighting with zero drift
[*] Reads TTML, YRC and enhanced LRC — word lyrics from Apple Music or QQ Music just work
[*] Long notes get bigger and glow
[*] Sung and unsung text are clearly separated; translation or next line can share the row
[*] Embedded lyrics from mp3 / flac / m4a / ogg / opus / ape / wv / aiff / dsf / wav, plus a sidecar .lrc
[/list]

[b]📊 Live audio spectrum[/b]
[list]
[*] Analyzes what is actually playing (WASAPI loopback + 2048-point FFT)
[*] 1–9 bars, with peak caps, glow and gradient toggles
[*] Only reacts to the player — notification sounds and web videos won't shake the bars
[*] Falls back to a simulated rhythm when capture is unavailable, never a blank row
[/list]

[b]🎨 Colors from the cover art[/b]
[list]
[*] Lyric and spectrum colors follow the album cover
[*] The background pill stretches with the line length, about 120 ms easing
[/list]

[b]🖥️ Works on extra displays (beta)[/b]
[list]
[*] The taskbar on your external monitor shows lyrics too, with its own position and offsets
[*] Hot-plug aware, follows the display the player is on
[/list]

[b]🧩 Tune everything[/b]
[list]
[*] Seven groups, 50 settings, each documented, search finds any of them
[*] Font, colors, position and size adjustable on screen, exact values typable next to every slider
[*] Changes apply immediately, no restart
[/list]

[b]⚡ Easy on the CPU too[/b]
[list]
[*] Animation frame rate: auto / 30 / 60 / 120
[*] Low-performance mode: caps the frame rate, skips the cover crossfade, snaps the pill — text and layout unchanged
[*] Nothing is repainted while hidden, so CPU drops noticeably when paused
[*] Follows the Windows "show animations" setting: turn it off and everything switches instantly
[/list]

[hr][/hr]

[b]━━━ 🚀 Quick start ━━━[/b]

1. Subscribe, then enable the mod under Workshop → Mod management
2. Restart Salt Player and allow the "library read" permission
3. Press play — the lyrics are on the taskbar

Settings: Salt Player → Settings → Workshop → "Taskbar Lyrics · Enhanced"

[hr][/hr]

[b]━━━ ❓ FAQ ━━━[/b]

[b]The spectrum doesn't move, or shows "simulated rhythm"?[/b]
Live spectrum needs .NET Framework 4 (included in Windows 10/11). Keep the system up to date; if an antivirus blocked the helper once, the plugin retries on its own.

[b]No lyrics show up?[/b]
Grant the "library read" permission first, then check the track has embedded lyrics or a .lrc file sits next to it.

[b]Can I run it alongside other taskbar lyric mods?[/b]
No, they conflict. Enable only one, and don't run the local-import build together with the Workshop build.

[b]Which systems are supported?[/b]
Windows 10 / 11, with Salt Player for Windows 1.19.x.

[b]Does it upload my listening data?[/b]
No. There are no network requests at all; lyrics, covers and spectrum are processed locally.

[hr][/hr]

[b]━━━ 🆕 Recent changes (1.3.1) ━━━[/b]

[list]
[*] Added TTML and YRC word-by-word lyrics
[*] Embedded lyrics and covers now cover ogg / opus / ape / wv / aiff
[*] Fixed "lyrics lag about a second when picking a song from the library" and "cover shows only its centre"
[*] Added frame-rate tiers and a low-performance mode; no repaint while hidden
[*] Dragging cover size, corner radius and width no longer stutters
[/list]

[hr][/hr]

[b]━━━ 🙏 Credits & open source ━━━[/b]

[list]
[*] wen125dukhvuidh/spw-taskbar-lyrics (MIT) — the original project this is based on; thanks to the author
[*] ANYNC/TaskbarLyrics (MIT) — taskbar embedding approach, settings system and visual parameters referenced
[*] GaBoron/SPW-island (GPL-3.0) — design reference for spectrum and motion, code independently written
[*] AMLL / applemusic-like-lyrics (Steve-xmh et al., AGPL-3.0) — reference for Apple Music-style word motion curves
[*] karlstav/cava (MIT) — reference for the spectrum bar look (peak caps / gradient / variable bar count)
[*] Material You dynamic color (Google) — reference for the Monet color approach
[*] Salt Player and the SPW Workshop API (Xuncorp / Moriafly) — platform and API support
[*] JNA — native interop dependency
[/list]

Source: https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced

Report issues on GitHub or leave a comment below. Before posting, click
Settings → General → "Copy diagnostics" and paste the result with your message — far easier to work with than "it stuttered". Memory only; nothing is written or uploaded.
