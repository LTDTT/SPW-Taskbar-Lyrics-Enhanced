<div align="center">

# Taskbar Lyrics · Enhanced

![Taskbar Lyrics Enhanced](docs/banner-v1.1.0.png)

**Bring Salt Player lyrics to the Windows taskbar — word-by-word lyrics, real-time audio spectrum, Apple Music-style motion.**

[![Release](https://img.shields.io/github/v/release/LTDTT/SPW-Taskbar-Lyrics-Enhanced?include_prereleases&label=Release)](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases)
[![CI](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/actions/workflows/build.yml/badge.svg)](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/actions/workflows/build.yml)
![JDK](https://img.shields.io/badge/JDK-26%2B-orange)
![Windows](https://img.shields.io/badge/Windows-10%2F11%20x64-blue)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

[Intro](#-intro) · [Features](#-features) · [Install](#-install) · [Configuration](#-configuration) · [Architecture](#-architecture) · [Development](#-development) · [Troubleshooting](#-troubleshooting) · [FAQ](#-faq)

</div>

---

## 📌 Intro

This is a **Workshop mod (Spmod)** for [Salt Player for Windows](https://saltplayer.com)
that renders the currently playing song's lyrics onto the free area of the Windows taskbar
(between the Start button and the system tray).

Design goals: **readable, beautiful, unobtrusive** — lyrics accurate to the character,
a spectrum that dances to real sound, everything configurable, fully local with zero network requests.

| Dimension | Details |
|---|---|
| Lyrics | Per-word timestamp rendering, AMLL-style long-note emphasis, sung/unsung dual tone, two lines (translation/next) |
| Audio visualization | WASAPI loopback capture + 2048-point FFT, 1–9 bars, peak caps / glow / gradient toggleable |
| Color | Monet dynamic color (Cover Monet / Gradient Monet) derived from album art |
| Multi-display | Independent secondary taskbar display (beta), hot-plug aware |
| Localization | Simplified Chinese / Traditional Chinese / English / Japanese / System |
| Privacy | Fully local, zero network requests (see [Security & Permissions](#-security--permissions)) |

---

## ✨ Features

### 📖 Word-by-word lyrics
- **Per-word timestamp rendering**: parses embedded word-level tags (Enhanced / TTML / LRC word extensions); character-level highlighting with zero drift
- **Long-note emphasis (AMLL-style)**: held notes gently scale up + glow + brighten; same-height rendering with tight clipping — no ghosting
- **Two-line display**: translation or next line on screen; line gap adjustable (auto / single / double / hidden)
- **Scan motion**: sung lyrics float up slightly; background pill shrinks to lyric length (~120ms smooth transition)
- **Three-level lyric source**: embedded tags (FLAC / MP3 / MP4) → sidecar `.lrc` → player line callbacks, with automatic fallback; GBK encoding compatible

### 📊 Real-time audio spectrum
- **True spectrum analysis**: WASAPI loopback capture + 2048-point Hann-window FFT (Parseval normalization), nine logarithmic bands from 40Hz to 16kHz
- **Level mapping**: asymmetric AGC (250ms attack / 4s release) + soft-shoulder compression (`1−e^(−rel^1.2)`) — punchy transients, never clipping
- **Display ballistics**: asymmetric exponential smoothing (rise 28/s, fall 9/s, VU-meter feel); peak caps fall under gravity (0.45/s)
- **Process-level loopback** (Windows 11): captures the player's audio only — notifications and web videos never shake the bars
- **Three-level fallback**: process loopback → global loopback → simulated motion; never a blank display
- **Variable bar count**: 1–9 bars (smart aggregation of nine log bands), peak caps / glow / gradient each toggleable

### 🎨 Monet colors & motion
- **Cover color extraction**: lyrics and spectrum recolor per album (Cover Monet / Gradient Monet); crossfade on track change
- **Five color modes**: theme (default) / white→purple gradient / cover / Monet / custom
- **Motion system**: enter/exit/switch animations with adjustable duration and easing curve

### 🖥️ Multi-display (beta)
- External displays get lyrics on their taskbar too; toggles, position and fine-tuning persist independently
- Hot-plug auto-detection; follows the player's display

### 🧩 Configuration
- **68+ settings in 7 groups**, every item documented; type exact values beside any slider
- **Settings search**: instant keyword filtering
- Instant apply: color, layout and motion changes take effect without restart

---

## 📦 Install

### Option 1: Steam Workshop (recommended)
1. Subscribe to [Taskbar Lyrics · Enhanced](https://steamcommunity.com/sharedfiles/filedetails/?id=3816965315)
2. Launch Salt Player → **Workshop → Mod Manager** → enable the mod

### Option 2: Manual import
1. Download `plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-x.y.z.spmod` from
   [Releases](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases)
2. Salt Player → Settings → Workshop → Mod Manager → **Import** → pick the `.spmod` → enable

> ⚠️ **A Salt Player restart is required on first enable.** The mod then requests the
> "library read" permission (first-track cover & embedded lyrics).
> Do not enable together with a locally imported copy — sources conflict.

---

## 🚀 Usage

1. Enable the mod, play any song — lyrics appear on the taskbar
2. Settings: **Settings → Workshop → Taskbar Lyrics · Enhanced** (searchable)
3. Track changes / pause / seeking respond instantly; cover art updates automatically

---

## ⚙️ Configuration

### Overview

| Group | Representative items |
|---|---|
| Text | Font family / weight / size / two-line mode / line gap |
| Layout | Position / horizontal·vertical offset / content limits / paddings |
| Background | Toggle / color / opacity / corner radius / shrink |
| Color | Sung / unsung / single-line contrast |
| Motion | Duration / curve / waiting progress / per-word / long-note emphasis / scan float |
| Visualization | Toggle / live audio / bar count / peak caps / glow / gradient / sensitivity / size / position |
| Secondary | Toggle / offsets / position fine-tune (beta) |

### Key settings

| Key | Description | Default |
|---|---|---|
| `text.textSize` | Body font size | 20 |
| `text.textShowSecondLine` | Two-line mode: auto / single / double / hidden | auto |
| `align.horizontalAlign` | Position: `left-edge` / `center` / `right-edge` | center |
| `align.textLimitLength` | Single-line length limit (0 = unlimited) | 0 |
| `background.backgroundOpacity` | Background opacity (0–100) | 63 |
| `background.backgroundCornerRadius` | Background corner radius | 7 |
| `background.backgroundShrink` | Background shrinks to lyric length | on |
| `animation.animationDuration` | Motion duration (ms) | 300 |
| `animation.animationLongToneEmphasis` | Long-note emphasis (scale + glow) | on |
| `viz.vizBars` | Spectrum bar count (1–9) | 4 |
| `viz.vizPeakCaps` | Peak caps | on |
| `viz.vizSensitivity` | Spectrum sensitivity (0–100) | 100 |

> The full 68+ items live in the Settings UI with per-item docs; use **Settings search** to jump straight to any of them.

---

## 🏗️ Architecture

### Module responsibilities

| Package | Responsibility |
|---|---|
| `PluginRuntime` | Lifecycle, per-display render thread, progress/word/motion/spectrum state machines, IPC dispatch |
| `config` | Read, validate and persist 68+ settings |
| `cover` | Image loading, thumbnails, cover cache (tri-state invalidation) |
| `lyrics` | Playback state machine, line/word parsing, three-level lyric sources, lyric store |
| `render` | Layout / measuring / painting / frame push, motion engine, spectrum, Monet colors, Win32 bindings |
| `secondary` | Secondary taskbar layout & persistence (beta) |

### Render pipeline

```
PluginRuntime (one render thread per display, display refresh rate 60–120fps)
   │  line selector + transition/word/long-note/spectrum state machines
   │  text measurement (FontMetricsTextMeasurer, per-line cache + LRU width cache)
   ▼
TaskbarPainter (offscreen compose: sung mask / background pill / spectrum bars / cover)
   │  BufferedImage mask cache (rebuilt on size/state change; plain fill in quiet passages)
   ▼
LayeredPaneLayer (D3D layered-window zero-copy frame push, brightness-aware dodge,
                  auto-rebuild on Win+P / hot-plug / backdrop change)
```

### Spectrum capture chain & protocol

```
spectrum-helper.exe (.NET Framework 4 helper, MIT, shipped in-package, compiled at runtime)
  ① Process loopback (Win11+): captures the player's audio only
  ② Global loopback (any Windows): system mix
  ③ Simulated motion (no capture): built-in sine motion
   │
   │  stdout protocol:
   │    "READY"                    ready
   │    "0.12,0.45,0.31,..."       one line per 2048 samples, 9 log-band levels (0..1)
   │    "0,0,0,0"                  silence >150ms resets
   ▼
RealSpectrumSource (9-slot buffer + VU ballistic smoothing)
   ▼
VizLevels (9 bands aggregated log-slice-wise into N bars)
   ▼
VizBars (gradient body + peak caps + optional glow)
```

### Threading & lifecycle
- **Render thread**: one per display (the main thread handles plugin-system communication and config events)
- **Capture process**: `spectrum-helper.exe` starts/stops with the plugin; exits when the host dies or the pipe closes
- **State machines**: progress, per-word, transitions and spectrum are independent and non-blocking; config changes run through one queue and apply instantly

---

## 🔧 Development

### Requirements
| Dependency | Version |
|---|---|
| JDK | **26+** (Temurin) |
| Gradle | 9.4.1 (wrapper bundled) |
| OS | Windows 10 / 11 x64 |

### Build & test

```powershell
# Build (runs unit tests)
.\gradlew.bat test plugin

# Tests only
.\gradlew.bat test

# Artifact
build\libs\plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-x.y.z.spmod
```

- **121 unit tests**: lyric timestamps/word parsing, layout & measuring, cache tri-state,
  tone mapping, spectrum aggregation, config round-trips, secondary persistence and more
- GitHub Actions builds and packages on every push / PR

### Release process & versioning
1. Change code with tests → `test plugin` green
2. **Bump the version** (`version` in `build.gradle.kts`; every packaging bumps it)
3. Update `RELEASE-NOTES.md`
4. Push → GitHub Release (attach `.spmod`) → sync the Steam Workshop

Versioning `x.y.z`: `y` = feature, `z` = fix; support tracks Salt Player's `1.19.x` line.

---

## 🔒 Security & Permissions

- **Permission sandbox**: only `user-profile-read` + `user-profile-write` + `library-read`
- **No networking**: no network permission requested; zero network requests; `spectrum-helper.cs` reads only local audio and files
- **Process boundary**: the spectrum helper is a separate process tied to the host; killable from Task Manager
- **Data**: all parsing and rendering is local — nothing collected, nothing uploaded

---

## 📊 Performance

- Rendering at display refresh rate (60–120fps) with D3D layered-window zero-copy frame push
- Per-line text measurement cache, LRU width cache, mask cache — rebuilt only on size/state change
- Quiet passages use a plain-fill fast path; band aggregation is zero-copy
- Spectrum helper CPU usage <1% (measured at 44.1kHz on an i5-class machine)

---

## 🧯 Troubleshooting

| Symptom | Cause | Fix |
|---|---|---|
| No lyrics | Permission missing / no lyric source | Restart & grant "library read"; check embedded lyrics or `.lrc` |
| Spectrum static / shows "Simulated motion" | No .NET4 / capture blocked | Update Windows (.NET4 built in); allow the helper or use simulated motion |
| Taskbar pushed toward center | Horizontal margin too small | Increase "horizontal margin" to keep it centered |
| Conflicts with other lyric plugins | Competing for the taskbar | Enable only one |
| Word timing off | No word-level timestamps | Use lyrics with word tags, or plain line mode |
| Secondary display silent | Beta limits | Check secondary toggle and which display hosts the player |

---

## ❓ FAQ

**Q: Which systems are supported?**
Windows 10 / 11 x64 with Salt Player for Windows 1.19.x.

**Q: Why a few seconds on first use of live audio?**
The helper is compiled once with the built-in C# compiler (~1–3s), then reused.

**Q: Any data collection?**
None. Zero network requests, zero uploads — see [Security & Permissions](#-security--permissions).

---

## 🤝 Contributing

1. Fork → branch (`feat/xxx` or `fix/xxx`) → PR
2. Keep `.\gradlew.bat test plugin` green and add/update tests
3. Bug reports: Salt Player version, Windows version, repro steps, expected behavior
4. New settings need: default, documented strings (4 languages), tests

---

## 📄 License

Released under the **MIT** license (see [LICENSE](LICENSE)).
Third-party copyright and notices: [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md);
changelog: [RELEASE-NOTES.md](RELEASE-NOTES.md).

---

## 🙏 Credits

- Based on the community original [wen125dukhvuidh/spw-taskbar-lyrics](https://github.com/wen125dukhvuidh/spw-taskbar-lyrics) (MIT); thanks to the author
- Taskbar embedding approach, settings system and lyric visual parameters referenced/replicated from [ANYNC/TaskbarLyrics](https://github.com/ANYNC/TaskbarLyrics) (MIT)
- Spectrum style, per-word motion and long-note emphasis design references: [GaBoron/SPW-island](https://github.com/GaBoron/SPW-island) (GPL-3.0) and [AMLL / applemusic-like-lyrics](https://github.com/Steve-xmh/applemusic-like-lyrics) — style & algorithm references only; all code independently implemented
- Spectrum bar polish recipe (peak caps / gradient / variable bar count) referenced from [karlstav/cava](https://github.com/karlstav/cava) (MIT)
- Monet color idea referenced from Material You dynamic color (Google)
- Thanks to [Salt Player](https://saltplayer.com) and [SPW Workshop API](https://github.com/Moriafly/spw-workshop-api) (Xuncorp / Moriafly)