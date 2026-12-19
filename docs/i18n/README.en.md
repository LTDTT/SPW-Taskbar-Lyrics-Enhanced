<div align="center">

# Taskbar Lyrics · Enhanced

![Taskbar Lyrics · Enhanced](../assets/banner.png)

**Bring Salt Player lyrics to the Windows taskbar — word-by-word lyrics, real-time audio spectrum, Apple Music-style motion.**

[![Release](https://img.shields.io/github/v/release/LTDTT/SPW-Taskbar-Lyrics-Enhanced?include_prereleases&label=Release)](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases)
[![CI](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/actions/workflows/build.yml/badge.svg)](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/actions/workflows/build.yml)
![JDK](https://img.shields.io/badge/JDK-25%2B-orange)
![Windows](https://img.shields.io/badge/Windows-10%2F11%20x64-blue)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](../../LICENSE)

Language: [简体中文](../../README.md) · **English** · [繁體中文](README.zh-TW.md) · [日本語](README.ja.md)

[Introduction](#-introduction) · [v1.25.8 Summary](#-v1258-final-release-summary) · [Features](#-feature-highlights) · [Installation](#-installation--usage) · [Configuration](#-configuration) · [Architecture](#-architecture) · [Development](#-development--build) · [Troubleshooting](#-troubleshooting) · [Maintenance](#-maintenance--archive) · [FAQ](#-faq)

</div>

---

> [!IMPORTANT]
> **Final version / maintenance stopped**
>
> **v1.25.8 is the last planned release of this project.** The feature set is fairly complete and all 513 tests pass;
> the project is **no longer maintained** — it will not track Salt Player or Workshop API updates, and no new features will be added.
> The source code, historical releases and documentation remain available; "Maintenance & Archive" below covers the compatibility boundary and how to build it yourself.

---

## 📌 Introduction

This plugin is a **Workshop mod (Spmod)** for [Salt Player for Windows](https://saltplayer.com).
It renders the lyrics of the currently playing song into the free area of the Windows taskbar
(between the Start button and the system tray).

Design goals: **legible, beautiful in motion, unobtrusive** — lyrics highlighted to the character,
a spectrum that moves with the actual sound, every visual adjustable, and everything running locally with zero network requests.

| Dimension | Details |
|---|---|
| Lyric rendering | Per-word timestamps, AMLL-style long-note emphasis, sung/unsung two-tone coloring, two lines (translation / next line), Japanese-style romaji |
| Audio visualization | WASAPI loopback capture + 2048-point FFT; 1–9 bars; peak caps / glow / gradient independently toggleable; four styles |
| Color extraction | Cover Monet / Gradient Monet; black-and-white and grayscale covers automatically use **monochrome Monet** |
| Multilingual | Built-in MiSans VF for Chinese, Japanese and English; Korean / Cyrillic / Thai etc. **fall back per line** to a system font |
| Interaction | Click the cover / lyrics / spectrum to control playback; swipe left/right or up/down to change tracks; four track-change animation styles |
| Multi-display | Independent lyrics on secondary taskbars (beta), hot-plug aware |
| Configuration | 13 groups / 68 settings / 105 controls; config-version migration, theme presets, import and export |
| Privacy | Fully local, zero network requests (see [Security & Permissions](#-security--permissions)) |

---

## 🆕 v1.25.8 (Final) Release Summary

| Area | Change |
|---|---|
| Multilingual | Korean / Cyrillic / Thai etc. **fall back per line** to a system font; Chinese, Japanese and English still use the built-in MiSans VF |
| Color | Black-and-white / grayscale covers switch to **monochrome Monet** (a neutral grayscale derived from cover brightness) and no longer retain the previous track's color |
| Architecture | The renderer was split into `FrameLoop` / `WindowHost` / `FrameClock` plus a set of pure policy functions, with no behavior change |
| Quality | Pixel-level visual regression (12 golden baselines) now runs in CI; tests went from 466 → 513, all green |
| Fix | With "Japanese romaji" enabled, the main lyric could be ellipsized even with space to spare (float truncation); full-line romaji (LRC without word cells) was not counted in the left block width |
| Fix (1.25.2) | Per-character romaji is now anchored to the main line's actual left edge, so it no longer drifts from the lyrics with center/right alignment or during line transitions |
| Fix (1.25.3) | During line transitions the previous line was laid out inside the current line's block width, so with center/right alignment it appeared indented; each line now uses its own width |
| Fix (1.25.4) | A single MiSans-missing character (`・`, `〜`, halfwidth katakana) sent the whole Japanese line to a system font; display-layer normalization now maps them to supported equivalents (`・`→`•`, `〜`→`～`, halfwidth→fullwidth) |
| Fix (1.25.5) | With "Japanese romaji" and a translation present, text alignment only moved the translation and left the original lyric anchored left; the whole group (romaji / main lyric / translation) now aligns together |
| Fix (1.25.6) | Fallback font cache was keyed by script only, so different missing glyphs (♪ vs emoji) could share a wrong font; custom fonts no longer go through display normalization |
| Fix (1.25.7) | Word scan no longer restarts its 60ms catch-up every frame (~43ms lag removed); truncated lines 70ms→20ms; new \"Line-change animation\" mode and \"Word lead\" offset |
| Improvement (1.25.8) | Word scan now uses a low-pass + velocity-feedforward filter: soft transitions on speed changes while keeping zero steady lag |
| Status | **Final version, no further maintenance** |

**513 tests** all pass (including pixel baselines, config contracts and documentation consistency).

> For the full version-by-version history see [CHANGELOG.md](../CHANGELOG.md); the release notes for this version are in [docs/release/1.25.0.md](../release/1.25.8.md).

---

## ✨ Feature Highlights

### 📖 Word-by-Word Lyrics

- **Per-word timestamp rendering**: parses Enhanced LRC, TTML, YRC, QQ word-level extensions and LRC word-level timing — character-level highlighting with zero drift
- **Long-note emphasis (AMLL-style)**: held syllables are slightly enlarged, glow and brighten; drawn at the same height and clipped tightly — zero ghosting
- **Two-line display**: translation / next line / auto / off; with "Japanese-style romaji" enabled, the layout is fixed at three rows
- **Scan motion**: the sung portion lifts slightly; the background pill expands and contracts smoothly with the length of the lyric
- **Four-level lyric source**: manually specified file → embedded tags (FLAC / MP3 / MP4 etc.) → sidecar `.lrc` in the same folder → player line callbacks, with automatic fallback; the priority can be adjusted under "Lyric source"; GBK compatible
- **Bilingual fuzzy alignment**: when the translation has a different number of lines from the original (only the chorus is translated, or one line is split into two), lines are paired by nearest timestamp

### 📊 Real-Time Audio Spectrum

- **Real spectrum**: WASAPI loopback capture + 2048-point Hann-window FFT (Parseval normalization), nine logarithmic bands from 40 Hz to 16 kHz
- **Level mapping**: asymmetric AGC (250 ms attack / 4 s release) + soft-shoulder compression — transients have punch, steady signals never pin the meter
- **Display ballistics**: asymmetric exponential smoothing (rise 28/s, fall 9/s); peak caps fall back under gravity
- **Process-level loopback** (Windows 11): captures only the player's audio, so notification sounds and web videos do not disturb the spectrum
- **Three-level fallback**: process loopback → global loopback → simulated motion; never a blank display
- **Four styles**: classic bars / pills / dots / wave, with adjustable bar count and bar width

### 🎨 Color Extraction & Motion

- **Cover color extraction**: lyrics, border and spectrum colors are derived from the cover (Cover Monet); multi-step gradients are supported (Gradient Monet)
- **Monochrome Monet**: pure black / pure white / grayscale covers derive a neutral grayscale ramp from their average brightness — monochrome covers still have depth, and never inherit color from the previous track
- **Color modes**: follow theme / light / dark / custom / Cover Monet / Gradient Monet
- **Motion**: enter, exit, line-change and track-change transitions; track changes can use **push / fade / zoom**, and vertical gestures always use the push animation

### 🖱️ Clicks & Gestures

- **Clicks**: the cover / lyrics / spectrum regions can each be assigned "play-pause / previous / next", and are inactive by default; until configured, the window remains click-through, so empty areas do not block the taskbar
- **Horizontal drag**: swipe right for previous, left for next (direction and action configurable); a nudge is played before the push
- **Vertical drag**: swipe up for next, down for previous, always with the push animation and a shorter trigger distance
- **Mutual exclusion**: with gestures enabled, a drag is never mistaken for a click; a drag that starts inside the short taskbar window still completes when the pointer leaves it

### 🖥️ Multi-Display Support (beta)

- The taskbars of external monitors show lyrics too; enable/disable, position and fine-tuning are set independently and persisted
- Hot-plugged displays are detected automatically, and the lyrics follow the display the player is on

### 🔤 Built-in MiSans VF & Multilingual Support

- **Default font**: built-in MiSans VF (variable font, used embedded and unmodified); the typography parameters are tuned for it
- **Missing-glyph fallback**: when the built-in font lacks glyphs for Korean / Cyrillic / Thai etc., the line falls back to a system font that can display that script (preferring Malgun Gothic / Noto families, then scanning the system font directory); results are cached by text and script
- **Custom fonts**: type any system font name in settings to replace the default, though custom fonts are not guaranteed to look consistent
- Font licensing and notices: [THIRD-PARTY-NOTICES.md](../../THIRD-PARTY-NOTICES.md)

### ⚡ Performance & Accessibility

- **Animation frame rate**: follow the display refresh rate / 30 / 60 / 120 fps
- **Low-performance mode**: caps the frame rate at 30 and turns off decorative motion (text and layout unchanged)
- **Reduced motion**: follows the Windows "show animations" setting — turn it off and transitions become instant
- **Vblank-aligned animation**: line scrolling, fades and push transitions all wait for the DWM composition tick before drawing
- **Dirty-region repaint**: stable frames redraw only the word-scan / spectrum regions; the background and cover keep the previous frame's pixels
- **Static-frame skipping / zero drawing when idle**: a frame is skipped entirely when nothing has changed and no animation is running; when fully invisible, no repaint or frame push happens
- **Diagnostics**: Settings → Tools & Backup → "Copy diagnostics info", including frame timings, lyric source, font fallback, interception counts etc.

---

## 📦 Installation & Usage

### Option 1: Steam Workshop (recommended)

1. Subscribe to [Taskbar Lyrics · Enhanced](https://steamcommunity.com/sharedfiles/filedetails/?id=3816965315)
2. Launch Salt Player → **Workshop → Mod Manager** → enable "Taskbar Lyrics · Enhanced"

### Option 2: Manual import

1. Download `plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-x.y.z.spmod` from
   [Releases](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases)
2. Salt Player → Settings → Workshop → Mod Manager → **Import mod** → select the `.spmod` → enable

> ⚠️ The first time you enable the mod, restart Salt Player and grant the "Library read" permission
> (used to read cover art and embedded lyrics). Do not enable the Steam-subscribed copy and the
> locally imported copy at the same time — their sources will conflict.

### Basic Usage

1. Play any song and the lyrics appear on the taskbar
2. Settings entry: **Settings → Workshop → Taskbar Lyrics · Enhanced** (keyword search supported)
3. Track changes, pause and seeking respond instantly; the cover updates with the song
4. Drag left/right or up/down on the lyrics to change tracks; click controls can be enabled in settings

---

## ⚙️ Configuration

### Groups & Config Files

| Group | Config file | Contents |
|---|---|---|
| General & Position | `general.json` | Language / display position / hide when nothing is playing / no-lyrics hint / horizontal and vertical fine-tuning |
| Window & Layout | `display.json` | Width percentage / fixed width / overall scale / second-line mode |
| Typography & Text | `typography.json` | Font / font size / bold / stroke compensation / alignment / word scanning / lyric offset / romaji |
| Background & Color | `appearance.json` | Background toggle / opacity / size / corner radius / border / color mode / text shadow |
| Text Color & Shadow | `appearance.json` | Custom colors, shadow parameters |
| Cover | `cover.json` | Toggle / position / size / gap / corner radius |
| Visualization & Spectrum | `viz.json` | Toggle / live audio / position / style / bar width / bar count / sensitivity / size / color / glow / peak caps |
| Lyric Source | `general.json` | Embedded / same-name lrc / manual file |
| Subtitles & Timing | `typography.json` | Word scanning / adaptive timing / offset / romaji / translation gap |
| Animation & Performance | `display.json` | Animation frame rate / low-performance mode |
| Clicks & Gestures | `general.json` | Click toggles / actions for the three regions / horizontal and vertical swipe actions / trigger distance / track-change animation style |
| Secondary Taskbar | `secondary.json` | Toggle / position / fine-tuning |
| Tools & Backup | `tools.json` | Restart / status / copy diagnostics / copy lyrics / search settings / theme presets / export and import / reset |

> Multiple groups may share one config file (for example "General" and "Lyric Source" both live in `general.json`);
> groups only affect how the settings page is laid out, not where values are stored.

### Config Migration & Robustness

- **Version number**: config files carry a hidden `general.configVersion` key; after a plugin upgrade, migration and cleanup are decided by version
- **Stale-key cleanup**: only keys of removed features in known groups are deleted; other data written by the host or by future versions is preserved
- **Rename mapping**: `ConfigMigration.RENAMED_KEYS` moves old key values to the new keys, then cleanup runs — so a rename never loses a setting
- **Atomic writes**: cleanup writes a temporary file first and atomically replaces the original, so the host never reads half-written JSON
- **Downgrade protection**: rolling back to an older version does not delete keys written by a newer version
- **Theme presets**: layout / font / background / cover / spectrum can be saved as named themes and imported or exported
- **Full backup**: all settings export as `key=value` text; on import, values are converted according to their default types and numeric values are clamped to range

### Key Settings

| Key | Description | Default |
|---|---|---|
| `general.anchor` | Display position: `left` / `center` / `right` | center |
| `general.autoHideWhenNoPlayback` | Hide the window when nothing is playing | on |
| `display.widthPercent` | Window width as a percentage of the free taskbar area | 100 |
| `display.secondLine` | Second line: `none` / `next` / `translation` / `auto` | auto |
| `display.frameRate` | Animation frame rate: auto / 30 / 60 / 120 | auto |
| `typography.fontSize` | Font size (logical pixels at 96 DPI) | 14 |
| `typography.wordScanning` | Word-by-word scan animation | on |
| `appearance.foregroundMode` | Color mode: system / light / dark / custom / monet / monet-gradient | system |
| `cover.size` | Cover size (percentage of background height) | 80 |
| `viz.style` | Spectrum style: bars / pills / dots / wave | bars |
| `general.swipeAnimation` | Track-change animation for horizontal swipes: slide / fade / zoom | slide |
| `display.lineChangeAnimation` | Line-change animation: normal / quick / off | normal |
| `typography.wordLeadMs` | Word-highlight lead in ms (positive = earlier) | 0 |

> The full **68 settings** (13 groups / 105 controls) are in the settings UI; the built-in **Settings search** takes you straight to any of them by keyword.

---

## 🏗️ Architecture

### Component Responsibilities

| Component | Responsibility |
|---|---|
| `TaskbarLyricsPlugin` | Plugin entry: config load and migration → font preload → `PluginRuntime.attach` |
| `PluginRuntime` | Lifecycle, per-display renderer management, config snapshots and polling, diagnostics outlet |
| `LyricsStore` | Playback state and position clock, parsed lyrics, track-change state machine, playlist / cover cache coordination |
| `FrameLoop` | Per-display frame loop: frame construction, line-change transitions, push orchestration, show/hide, frame pacing, status text |
| `WindowHost` | Window lifecycle: taskbar scan and claim, geometry, window creation / rebuild / teardown, frame push, message pump |
| `FrameClock` | Frame waiting, early wake-up on lyric events, stop broadcast, final 1 ms spin to finish |
| `LyricsPainter` | Java2D drawing: layout, mask cache, scan / long-note rendering, dirty-region drawing, hit regions, font fallback |
| `PushPolicy` / `PushRenderer` | Push state machine (pure functions + tests) and animation composition (snapshot / nudge / four styles) |
| `ClickWatcher` / `GestureActionResolver` | Pointer polling, fullscreen and window guards, gesture recognition; gesture → action mapping |
| `DirtyRegion` / `RepaintPolicy` / `AnimationPolicy` / `FramePacing` / `VisibilityPolicy` | Frame-loop decisions (pure functions, all covered by tests) |
| `config` | Config I/O, version migration, rename mapping, backup, theme presets, minimal JSON |
| `ui` | Settings search window and theme preset window (custom Swing windows; the host settings page cannot host custom controls) |
| `Win32` / `TaskbarLayerWindow` | JNA wrappers; `WS_EX_LAYERED` layered window + `UpdateLayeredWindow` frame push |

### Frame Data Flow

```
Host callback ──► LyricsStore (playback / position / lyrics / cover)
                     │ contentSnapshot()
                     ▼
FrameLoop.buildFrame ──► LyricsFrame + key
                     │
                     ├─ advance(): start a line transition? (LineTransition)
                     ├─ PushPolicy: push state machine (IDLE → NUDGE → PUSH)
                     ├─ PushRenderer: composite the animated frame (snapshot + nudge + style)
                     └─ LyricsPainter: draw (stable frames may use dirty regions)
                     ▼
WindowHost.pushFrame ──► TaskbarLayerWindow.UpdateLayeredWindow
```

### Threading Model

- **One render thread per display**: all Win32 calls run on the thread that created the window (message pump + frame push)
- **Click listener thread**: one per display; polls the mouse at 10 ms / 20 ms and posts push requests to the render thread (ordered volatile writes)
- **Config polling**: host change notifications take effect immediately; without notifications, config is re-read as a fallback every 250 ms (visible) / 2 s (fully hidden)
- **Spectrum capture**: a separate helper process that starts and stops with the plugin and cleans up automatically when the host exits or the pipe closes
- **Lyric parsing**: a dedicated thread pool; results are published to the render thread as immutable snapshots

### Push Animation State Machine

```
IDLE ──(gesture request)──► NUDGE (nudge feedback, waiting for a new song)
                        │ nudgeStep
                        ├─ new song arrived and nudge finished ──► PUSH (420 ms, freezes the new song's first frame)
                        └─ timeout / song unchanged / screen faded out ──► IDLE
PUSH ──(progress 1.0)──► IDLE (records the resting song so queued pushes can continue)
```

- Requests are not dropped while a push is in progress: when the animation finishes, the next push continues from the song currently resting on the canvas
- Starting a push releases only the temporary nudge image; the **old page snapshot is kept** for compositing (a refactor once regressed this, and a test now covers it)
- Only stable frames take the dirty-region repaint path; transition frames and the first frame after a transition are fully redrawn to avoid residue

### Font & Color Pipeline

```
MiSans VF (built in) ──can render?──► draw directly
        │ no
        ▼
Choose a system font per line: AWT allFonts → scan font-directory files (GDI fonts AWT cannot see)
        │  LRU cache by text / script block (negative results included)
        ▼
LyricsPainter draws the line with that font; Chinese, Japanese and English lines still use MiSans

Cover ──► vote across 12 hue families → dominant hue → accent / lyric / deep / gradient
        │ achromatic (black-and-white / grayscale)
        ▼
Monochrome Monet: neutral grayscale derived from average brightness (gradient endpoints included)
```

### Project Structure

```
src/main/kotlin/io/github/hiki/spwtaskbarlyricsenhanced/
├── TaskbarLyricsPlugin.kt      # Plugin entry
├── PluginRuntime.kt            # Lifecycle / config snapshots / diagnostics
├── HostCapabilities.kt         # Host API capability probing (isPlaying etc.)
├── Diag.kt / I18n.kt           # Diagnostic counters, UI copy
├── lyrics/                     # Playback state, parsing, selection, caches
├── render/                     # Frame loop, painting, animation, fonts, color extraction, Win32 wrappers
├── config/                     # Settings, migration, backup, theme presets, MiniJson
├── actions/                    # Click actions and tool buttons
└── ui/                         # Settings search window, theme preset window
src/main/java/.../render/       # Win32 / TaskbarLayerWindow (JNA)
src/main/resources/             # preference_config.json, fonts, GBK tables
src/test/                       # 513 tests + golden baselines
docs/                           # CHANGELOG, testing notes, architecture, refactor records, release notes
```

### Testing Strategy

| Layer | Content | Environment |
|---|---|---|
| Pure logic unit tests | Gestures, push policy, position clock, config migration/contract, themes, font fallback | All platforms |
| Renderer structural invariants | Font-independent geometry / layer assertions | Always in CI |
| Pixel golden baselines | `RenderGoldenTest`, 12 scenarios, using the built-in MiSans VF (deterministic) | Always in CI |
| Documentation consistency | Test counts and settings counts match the claims in the README | Always in CI |

To update the pixel golden baselines: `.\gradlew.bat test --tests "*RenderGoldenTest*" -Pgolden.update=true`.

> The pixel golden baselines use the built-in MiSans VF and are pinned to the **JDK 26** rasterization output
> (CI and the author's machine match; the bytecode target is 25). Upgrading CI's JDK on its own causes
> anti-aliasing differences, so the baselines must be regenerated and committed.

---

## 🔧 Development & Build

### Requirements

| Dependency | Version |
|---|---|
| JDK | **25+** (Temurin; CI uses JDK 26) |
| Gradle | 9.8.0 (bundled with the wrapper) |
| OS | Windows 10 / 11 x64 |
| Host | Salt Player for Windows 1.20.x |
| Workshop API | `0.1.0-dev25` (compile-time dependency) |

### Build & Test

```powershell
# Build (unit tests + plugin packaging)
.\gradlew.bat test plugin

# Tests only
.\gradlew.bat test

# Artifact
build\libs\plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-x.y.z.spmod
```

- GitHub Actions builds on every push / PR, runs all tests and validates the `.spmod` manifest
- Validation script: `.github\scripts\verify-spmod.ps1 -SpmodPath <jar> -ExpectedVersion <ver>`
- Pixel golden baselines (built-in MiSans VF, 12 scenarios) run in CI and are pinned to JDK 26; after an intentional
  render change or a CI JDK upgrade, regenerate them with `.\gradlew.bat test --tests "*RenderGoldenTest*" -Pgolden.update=true`
- For the three verification layers see [docs/TESTING.md](../TESTING.md); for architecture and refactoring records see
  [docs/ARCHITECTURE.md](../ARCHITECTURE.md) and [docs/refactor/](../refactor/)

### Versioning & Branches

- Version numbers are `x.y.z`: `y` is the feature version, `z` the fix version
- The version must be bumped for every package; releases are tagged `vX.Y.Z` and built by the Release workflow with a SHA256 attached

---

## 📊 Performance & Footprint

| Metric | Details |
|---|---|
| Frame time | Stable frames typically <1 ms (~1–3 ms while word scanning); push animations ~1–4 ms per frame (machine-dependent) |
| Idle | No repaint or frame push while fully invisible; frames are skipped entirely while paused with a static picture |
| Memory | Built-in font ~20 MB; cover caches, text masks and width caches are all bounded |
| Spectrum | Helper process CPU usage <1% (measured on an i5-class CPU at 44.1 kHz) |
| Startup | Fonts are preloaded in the background when the plugin attaches, reducing the first-frame wait |

---

## 🔒 Security & Permissions

- **Permission**: only `library-read` (library access); config files are written by the host on the plugin's behalf
- **No network**: no network permission is requested and no network requests are made; the spectrum helper reads only local audio and files
- **Process boundary**: the spectrum helper is a separate process that exits with the host and can be ended on its own
- **Data**: parsing and rendering are entirely local — nothing is collected or uploaded

---

## 🧯 Troubleshooting

| Symptom | Cause | Fix |
|---|---|---|
| No lyrics | Permission not granted / no lyric source | Restart and grant "Library read"; check embedded lyrics or a sidecar `.lrc` |
| Korean / Thai shows as boxes | No suitable system font, or fallback failed | Install a font for that language (e.g. Malgun Gothic / Noto Sans); diagnostics show the font fallback result |
| Spectrum static / shows simulated motion | No .NET4 / capture blocked | Update Windows; allow the helper or switch to simulated motion |
| Extracted colors don't match the cover | Cover is black-and-white / grayscale | Monochrome Monet is in use (expected behavior) |
| Taskbar pushed toward the middle of the screen | Horizontal margin too small | Increase the horizontal margin |
| Conflicts with another lyric plugin | Multiple plugins competing for the taskbar | Enable only one |
| Word timing doesn't line up | Lyrics have no word-level timestamps | Use lyrics with word-level tags, or switch to line-by-line mode |
| Secondary display shows nothing | Beta limitation | Check the secondary-display toggle and which display hosts the player |

> When reporting a problem, please include: the Salt Player version, the Windows version, reproduction steps, and the output of
> Settings → Tools & Backup → "Copy diagnostics info" (read-only, in memory; nothing written to disk or uploaded).

---

## ❓ FAQ

**Which systems are supported?**
Windows 10 / 11 x64, with Salt Player for Windows 1.20.x. The final version is built against Workshop API dev25 and is not guaranteed to work with future host versions.

**Do you collect any data?**
No. Zero network requests, zero uploads.

**Why does live audio visualization take a few seconds the first time?**
The first run compiles the helper with the C# compiler that ships with Windows (one-off, roughly 1–3 seconds); later runs reuse it.

**Why was maintenance stopped at the final version?**
The feature set and stability are fairly complete; the author has archived the project, and the source and historical versions remain available.

---

## 🧾 Maintenance & Archive

This project is **no longer maintained**. The following is still worth knowing after the archive:

- **Compatibility boundary**: the last version is built against Salt Player 1.20.x (Workshop API `0.1.0-dev25`); if a host update changes the interface, the plugin may stop working and will need to be adapted by you
- **Building it yourself**: the repository contains the full source and the wrapper; follow "Development & Build" above to produce a `.spmod`. You will need to match the `spw-workshop-api` version to your host yourself
- **Issues / PRs**: they may no longer be handled after the archive; please investigate on your own or fork the project first
- **Known limitations**:
  - No GPU rendering (Java2D CPU rasterization); frame time grows with the pixel count at very high resolutions
  - Japanese romaji relies on ruby annotations in the lyrics or static rules; there is no full kanji reading dictionary
  - Multilingual fallback is **per line**, so mixed scripts on one line (e.g. Korean and English) all use the fallback font
  - No online lyric search, keeping the zero-network-request design
- **Historical artifacts**: the Releases page keeps every `.spmod` and its SHA256, so you can roll back to an older version at any time

---

## 🙏 Credits

- Based on and modified from the community original [wen125dukhvuidh/spw-taskbar-lyrics](https://github.com/wen125dukhvuidh/spw-taskbar-lyrics) (MIT)
- Taskbar embedding approach, settings system and visual parameters reference [ANYNC/TaskbarLyrics](https://github.com/ANYNC/TaskbarLyrics) (MIT)
- Spectrum styling, word-by-word motion and long-note emphasis draw on design ideas from
  [GaBoron/SPW-island](https://github.com/GaBoron/SPW-island) (GPL-3.0) and
  [AMLL](https://github.com/Steve-xmh/applemusic-like-lyrics) — style and algorithm references only; all code is an independent implementation
- Spectrum texture recipe referenced from [karlstav/cava](https://github.com/karlstav/cava) (MIT)
- Monet color extraction draws on Material You dynamic color (Google)
- Thanks to [Salt Player](https://saltplayer.com) and the
  [SPW Workshop API](https://github.com/Moriafly/spw-workshop-api) (Xuncorp / Moriafly)
- The built-in MiSans font is provided by Xiaomi and used embedded; see [THIRD-PARTY-NOTICES.md](../../THIRD-PARTY-NOTICES.md)

---

## 📄 License

This project is released under the **MIT** license (see [LICENSE](../../LICENSE)).
Third-party copyrights and notices: [THIRD-PARTY-NOTICES.md](../../THIRD-PARTY-NOTICES.md);
changelog: [CHANGELOG.md](../CHANGELOG.md).
