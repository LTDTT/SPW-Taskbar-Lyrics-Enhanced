🎵 Lyrics that live in your Windows taskbar

Word-by-word lyrics · live audio spectrum · smooth motion · free and open source

Show Salt Player's lyrics right on the taskbar — no window switching while you listen. Just glance down and watch the line light up.


━━━━━━ ✨ Features ━━━━━━

📖 Real word-by-word lyrics
· Character-level highlighting with zero drift (word timestamps)
· Reads TTML, YRC and enhanced LRC — word-level lyrics exported by Apple Music or QQ Music just work
· Long notes get bigger and glow (AMLL-style long-tone emphasis)
· Sung and unsung text are clearly separated; translation or the next line can share the row
· Sung text lifts slightly (Apple Music-style scan effect)
· Embedded lyrics are read from mp3 / flac / m4a / ogg / opus / ape / wv / aiff / dsf / wav; a sidecar .lrc works too

📊 Live audio visualization
· Analyzes what is actually playing (WASAPI loopback + 2048-point FFT)
· 1–9 bars, each with its own peak cap, glow and gradient toggles
· Only reacts to the player: notification sounds and web videos won't shake the bars
· Falls back to a simulated rhythm when capture is unavailable — never a blank row

🎨 Colors taken from the cover art
· Lyric and spectrum colors follow the album cover (Monet-style, cover or gradient)
· The background pill stretches with the line length (about 120 ms easing, same idea as Apple Music)

🖥️ Works on extra displays (beta)
· The taskbar on your external monitor shows lyrics too, with its own position and offsets
· Hot-plug aware; follows the display the player is on

🧩 Tune everything
· Seven groups, 50 settings, each one documented; search finds any of them
· Font, colors, position and size are all adjustable, with exact values typable next to every slider
· Changes apply immediately, no restart

⚡ Easy on the CPU too
· Animation frame rate: auto / 30 / 60 / 120
· Low-performance mode: caps the frame rate, skips the cover crossfade, snaps the background pill — text and layout stay identical
· Nothing is repainted while the bar is fully hidden; CPU drops noticeably when paused
· Follows the Windows "show animations" setting: turn it off and everything switches instantly


━━━━━━ 🚀 Quick start ━━━━━━

1️⃣ Subscribe, then enable the mod under Workshop → Mod management
2️⃣ Restart Salt Player and allow the "library read" permission (used for cover art and embedded lyrics)
3️⃣ Press play — the lyrics are on the taskbar

Settings: Salt Player → Settings → Workshop → "Taskbar Lyrics · Enhanced".


━━━━━━ ❓ FAQ ━━━━━━

Q: The spectrum doesn't move / shows "simulated rhythm"?
A: Live spectrum needs .NET Framework 4 (included in Windows 10/11). Keep the system up to date; if an antivirus blocked the helper once, the plugin retries on its own.

Q: No lyrics show up?
A: Grant the "library read" permission first, then check that the track has embedded lyrics or that a .lrc file sits next to it.

Q: Can I use it alongside other taskbar lyric mods?
A: No — they conflict. Enable only one, and don't run the local-import build together with the Workshop build.

Q: Which systems are supported?
A: Windows 10 / 11, with Salt Player for Windows 1.19.x.

Q: Does it upload my listening data?
A: No. There are no network requests at all; lyrics, covers and spectrum are processed locally.


━━━━━━ 🆕 Recent changes (1.3.1) ━━━━━━

· Added TTML and YRC word-by-word lyrics; previously the brackets and numbers in a YRC line were drawn on the taskbar
· Embedded lyrics and covers now cover ogg / opus / ape / wv / aiff
· Fixed "lyrics lag about a second when picking a song from the library" and "cover shows only its centre"
· Added animation frame-rate tiers and a low-performance mode; no repaint while hidden
· Dragging cover size, corner radius and width no longer stutters


━━━━━━ 🙏 Credits & open source ━━━━━━

· wen125dukhvuidh/spw-taskbar-lyrics (MIT) — the original project this is based on; thanks to the author
· ANYNC/TaskbarLyrics (MIT) — taskbar embedding approach, settings system and visual parameters referenced/replicated
· GaBoron/SPW-island (GPL-3.0) — design reference for the spectrum pipeline and motion (code independently written)
· AMLL / applemusic-like-lyrics (Steve-xmh et al., AGPL-3.0) — reference for Apple Music-style word motion curves
· karlstav/cava (MIT) — reference for the spectrum bar look (peak caps / gradient / variable bar count)
· Material You dynamic color (Google) — reference for the Monet color approach
· Salt Player and the SPW Workshop API (Xuncorp / Moriafly) — platform and API support
· JNA — native interop dependency

Source: https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced

Report issues on GitHub or leave a comment below. Before posting, click
Settings → General → "Copy diagnostics" and paste the result along with your message —
it contains the last few dozen events in order, which is far easier to work with than "it stuttered". It is memory-only; nothing is written to disk or uploaded.
