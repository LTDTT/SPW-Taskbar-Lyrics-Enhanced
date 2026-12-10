<div align="center">

# Taskbar Lyrics · Enhanced

![Taskbar Lyrics Enhanced](../assets/banner.png)

**Bring Salt Player lyrics to the Windows taskbar — word-by-word lyrics, real-time audio spectrum, Apple Music-style motion.**

[![Release](https://img.shields.io/github/v/release/LTDTT/SPW-Taskbar-Lyrics-Enhanced?include_prereleases&label=Release)](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases)
[![CI](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/actions/workflows/build.yml/badge.svg)](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/actions/workflows/build.yml)
![JDK](https://img.shields.io/badge/JDK-25%2B-orange)
![Windows](https://img.shields.io/badge/Windows-10%2F11%20x64-blue)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](../../LICENSE)

Language：[简体中文](../../README.md) · **English** · [繁體中文](README.zh-TW.md) · [日本語](README.ja.md)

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

> **Final version / maintenance stopped**: v1.25.0 is the last planned release. The project is considered feature-complete and is no longer maintained; source and historical releases remain available.

## 🆕 What's new in v1.25.0 (final): multilingual lyric fallback (Korean/Cyrillic/Thai), monochrome Monet for grayscale covers, internal refactor, 481 tests.

| Area | Change |
|---|---|
| Font | Built-in **MiSans VF** (variable font) is the default; layout tuned for it, custom system fonts still supported |
| Input | Click the cover / lyrics / visualizer to control playback; **swipe left/right to change track** (right = previous, left = next) with a push animation |
| Config | Config files carry a version number; keys of removed features are cleaned up on upgrade; settings apply instantly |
| Fixes | "Settings changed but nothing happens", fractional cover radius, gestures firing anywhere on screen, push animation overlapping the normal song switch |
| Motion | Smoother push and ellipsis animations; static-frame skipping plus frame-time diagnostics |
| Quality | Renderer structural invariants, config contract and docs-consistency tests, all in CI |

> Full history: [CHANGELOG.md](../CHANGELOG.md).

## ✨ Features

### 📖 Word-by-word lyrics
- **Per-word timestamp rendering**: parses embedded word-level tags (Enhanced / TTML / YRC / LRC word extensions); character-level highlighting with zero drift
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
- **51 settings in 12 groups (90 controls)**, split as General / Lyrics source / Window / Animation / Font / Subtitles & timing / Background / Text color / Cover / Visualizer / Secondary display / Tools; type exact values beside any slider
- **Settings search**: instant keyword filtering
- Instant apply: color, layout and motion changes take effect without restart


### ⚡ Performance & accessibility
- **Frame-rate tiers**: follow the display / 30 / 60 / 120 fps
- **Low-performance mode**: 30 fps cap, no spin-wait, no cover crossfade, no shrink easing (text and layout unchanged)
- **Reduced motion**: follows the Windows "show animations" setting; instant switches when it is off
- **Zero drawing while hidden**: no canvas repaint and no `UpdateLayeredWindow` call
- **Diagnostics button**: Settings → General → "Copy diagnostics" puts the recent event timeline on the clipboard (memory only, nothing written or uploaded)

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

| Group | File | Contents |
|---|---|---|
| General (position & behavior) | `general.json` | Language / anchor / hide when idle / no-lyrics hint / offsets |
| Display (size) | `display.json` | Width / fixed width / layout scale / second line / **frame rate** / **low performance** |
| Typography (font) | `typography.json` | Font / size / bold / gamma / align / word scan / lyric offset / adaptive timing |
| Appearance (background & color) | `appearance.json` | Palette / background / background size, radius, border / text shadow / shrink |
| Cover | `cover.json` | Toggle / size / gap / radius / side |
| Visualization (spectrum) | `viz.json` | Toggle / live audio / bars / peak caps / glow / sensitivity / size / slot / palette |
| Extra displays | `secondary.json` | Toggle / anchor / offsets |

### Key settings

| Key | Meaning | Default |
|---|---|---|
| `general.anchor` | Anchor: `left` / `center` / `right` | center |
| `general.autoHideWhenNoPlayback` | Hide the window when nothing is playing | on |
| `display.widthPercent` | Window width as a share of the free taskbar area | 100 |
| `display.secondLine` | Second line: `none` / `next` / `translation` / `auto` | auto |
| `display.frameRate` | Animation frame rate: `auto` / `30` / `60` / `120` | auto |
| `display.lowPerformance` | Low-performance mode (caps 30 fps, no crossfades) | off |
| `typography.fontSize` | Font size (logical px at 96 DPI) | 14 |
| `typography.textGammaPercent` | Stroke gamma compensation (100 = off) | 130 |
| `typography.wordScanning` | Per-word scan animation | on |
| `appearance.foregroundMode` | Palette: `system` / `dark` / `light` / `custom` / `monet` / `monet-gradient` | system |
| `cover.size` | Cover size (percent of box height) | 80 |
| `viz.bars` | Spectrum bar count (1–9) | 4 |

> **66 settings** across 13 groups (102 controls) live in the Settings UI; the built-in **settings search** finds any of them by keyword.

---

## 🏗️ Architecture

### Module responsibilities

| Package | Responsibility |
|---|---|
| `PluginRuntime` | Lifecycle, per-display render thread, progress/word/motion/spectrum state machines, IPC dispatch |
| `config` | Read, validate and persist 59 settings; config versioning and stale-key cleanup |
| `cover` | Image loading, thumbnails, cover cache (tri-state invalidation) |
| `lyrics` | Playback state machine, line/word parsing, three-level lyric sources, lyric store |
| `render` | Layout / measuring / painting / frame push, motion engine, spectrum, Monet colors, Win32 bindings |
| `secondary` | Secondary taskbar layout & persistence (beta) |

### Render pipeline

```
PluginRuntime (one render thread per display, display refresh rate 60–120fps)
   │  line selector + transition/word/long-note/spectrum state machines
   │  text measurement (FontMetrics, per-line cache + LRU width cache)
   ▼
LyricsPainter (offscreen compose: sung mask / background pill / spectrum bars / cover)
   │  BufferedImage mask cache (rebuilt on size/state change; plain fill in quiet passages)
   ▼
TaskbarLayerWindow (WS_EX_LAYERED layered-window frame push (DIB + UpdateLayeredWindow), brightness-aware dodge,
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
| JDK | **25+** (Temurin) |
| Gradle | 9.8.0 (wrapper bundled) |
| OS | Windows 10 / 11 x64 |
- The three verification layers (unit tests / renderer invariants / pixel goldens) and how to run them: [docs/TESTING.md](../TESTING.md)
- Code/docs drift is guarded by `DocsConsistencyTest`: config keys, test counts and format claims in the READMEs are checked automatically

### Build & test

```powershell
# Build (runs unit tests)
.\gradlew.bat test plugin

# Tests only
.\gradlew.bat test

# Artifact
build\libs\plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-x.y.z.spmod
```

- **481 tests**: lyric parsing (LRC / YRC / bilingual pairing / BOM & lenient decoding), container parsing (mp3·flac·m4a·ogg·opus·ape·wv·aiff·dsf·wav), layout & measuring,
  cache tri-state, tone mapping, spectrum aggregation, config round-trips plus a **config contract test**, secondary persistence, and **renderer structural invariants**
- GitHub Actions builds and packages on every push / PR

### Release process & versioning
1. Change code with tests → `test plugin` green
2. **Bump the version** (`version` in `build.gradle.kts`; every packaging bumps it)
3. Update `docs/CHANGELOG.md`
4. Push → GitHub Release (attach `.spmod`) → sync the Steam Workshop

Versioning `x.y.z`: `y` = feature, `z` = fix; support tracks Salt Player's `1.20.x` line.

---

## 🔒 Security & Permissions

- **Permission sandbox**: only `library-read` (config files are written by the host)
- **No networking**: no network permission requested; zero network requests; `spectrum-helper.cs` reads only local audio and files
- **Process boundary**: the spectrum helper is a separate process tied to the host; killable from Task Manager
- **Data**: all parsing and rendering is local — nothing collected, nothing uploaded

---

## 📊 Performance

- Rendering follows the display refresh rate by default; can be lowered to 30 fps, and low-performance mode caps it at 30 fps
- Layered-window push: rows written bottom-up into a DIB, then `UpdateLayeredWindow`; overall opacity is applied by DWM
- Per-line text metrics cache, LRU text-width cache and mask cache; rebuilt only when size/state changes
- **No repaint while fully hidden**: after pausing or playback ending, the canvas is no longer redrawn every 33 ms
- Solid-colour fast path for short silent bars; zero-copy band aggregation
- Spectrum helper stays under 1% CPU (measured on an i5 at 44.1 kHz)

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
| Lyrics lag briefly on track switch | Old builds mistook switching for engine churn (fixed in 1.2.44) | Update to 1.3.0; if it persists, use "copy diagnostics" and share the timeline |
| Cover shows only its centre | Old builds used the memory cap as the crop size (fixed in 1.2.40) | Update to 1.3.0 |

---

## ❓ FAQ

**Q: Which systems are supported?**
Windows 10 / 11 x64 with Salt Player for Windows 1.20.x.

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

Released under the **MIT** license (see [LICENSE](../../LICENSE)).
Third-party copyright and notices: [THIRD-PARTY-NOTICES.md](../../THIRD-PARTY-NOTICES.md);
changelog: [CHANGELOG.md](../CHANGELOG.md).

---

## 🙏 Credits

- Based on the community original [wen125dukhvuidh/spw-taskbar-lyrics](https://github.com/wen125dukhvuidh/spw-taskbar-lyrics) (MIT); thanks to the author
- Taskbar embedding approach, settings system and lyric visual parameters referenced/replicated from [ANYNC/TaskbarLyrics](https://github.com/ANYNC/TaskbarLyrics) (MIT)
- Spectrum style, per-word motion and long-note emphasis design references: [GaBoron/SPW-island](https://github.com/GaBoron/SPW-island) (GPL-3.0) and [AMLL / applemusic-like-lyrics](https://github.com/Steve-xmh/applemusic-like-lyrics) — style & algorithm references only; all code independently implemented
- Spectrum bar polish recipe (peak caps / gradient / variable bar count) referenced from [karlstav/cava](https://github.com/karlstav/cava) (MIT)
- Monet color idea referenced from Material You dynamic color (Google)
- Thanks to [Salt Player](https://saltplayer.com) and [SPW Workshop API](https://github.com/Moriafly/spw-workshop-api) (Xuncorp / Moriafly)