**[简体中文](README.md)** | [繁體中文](README.zh-TW.md) | **English** | [日本語](README.ja.md)

<div align="center">

# Taskbar Lyrics · Enhanced

**A Salt Player for Windows plugin that displays lyrics in the Windows taskbar**

Word-by-word lyrics · Embedded lyrics & cover art · Smooth transitions · Secondary displays (beta) · Completely free & open source

Based on the community original [wen125dukhvuidh/spw-taskbar-lyrics](https://github.com/wen125dukhvuidh/spw-taskbar-lyrics) (MIT), modified

Thanks to the original author [wen125dukhvuidh](https://github.com/wen125dukhvuidh)

[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
[![Salt Player](https://img.shields.io/badge/Salt%20Player-1.19.x-brightgreen.svg)](https://saltplayer.com)
[![Release](https://img.shields.io/badge/release-v1.1.2-orange.svg)](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases)
[![Tests](https://img.shields.io/badge/tests-108%20passed-success.svg)](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced)

[Install](#install) · [Configuration](#configuration) · [Build](#build) · [FAQ](#faq)

<img src="docs/banner-v1.1.0.png" width="100%" alt="Taskbar Lyrics Enhanced">

</div>

---

Lyrics are drawn directly into the free area of the taskbar: per-pixel transparent layered window, automatic avoidance of icons and the system tray, fade in/out on show/hide — **all done inside the player process, no external programs required**. This project continuously enhances the community original with real-world bug fixes and performance improvements.

## Features

**Lyrics & animation**
- Word-by-word lyrics: fixes the original bug where timestamps were displayed along with the lyrics, and adds true per-word rendering — word-level timestamps are rendered directly; when unavailable, timing is synthesized per character weight with 90 ms smooth catch-up
- Smoother transitions: line-roll scrolling, fade in/out, cover crossfade — animation curves matched item by item to the original
- **Long-note emphasis** (AMLL-style): held notes gently **scale up with a glow and float**; **sung/unsung contrast strengthened** so the scan position is obvious at a glance
- **Apple-Music-style motion**: sung lyrics float up slightly; the background pill **shrinks to fit the lyric length**
- **Monet colors**: lyrics and spectrum can follow cover-derived tones (cover Monet / gradient Monet)

**Lyrics & cover sources**
- Embedded tag lyrics (FLAC / MP3 / MP4) → sidecar `.lrc` → player line callbacks, three-level fallback
- GBK-encoded lyrics supported (the host JVM lacks the GBK charset; the plugin ships its own mapping table)
- Embedded cover extraction: multi-stage downsampling + light sharpening, baked rounded corners, async decoding with no song-switch stutter

**Personalization**
- Seven settings groups (General / Display / Typography / Appearance / Cover / Visualizer / Secondary) — **68 items**, each documented (all sliders come with a precise numeric input box)
- Type exact values next to every slider; one-click reset of all settings
- Text color follows the system light/dark theme or custom; font, bold, stroke compensation adjustable

**Secondary displays (beta)**
- Toggle lyrics on secondary taskbars; position can follow the main display or be set independently (left/center/right)
- Independent horizontal/vertical fine-tuning per secondary display

**Language**
- Simplified Chinese / Traditional Chinese / English / follow system — toasts, status texts and the "No lyrics" hint all follow

**Audio visualization widget**
- **Real-time audio spectrum** via WASAPI loopback (self-contained .NET helper), 4 mini bars embedded in the taskbar lyrics window (geometry & style modeled after SPW-island), placeable **between cover and lyrics / far left / far right**
- Adjustable sensitivity and size; colors follow the theme / gradient / **cover colors** / custom, with a soft glow on the bars

**Fixes & optimizations**
- Fixed display refresh-rate detection (animation frame rate now truly follows the screen refresh rate)
- Fixed fixed width being clamped by the free taskbar area (it can now span the whole taskbar)
- Fixed lyric timestamp residue; shared caches across panes and zero per-frame struct allocations for lower memory & CPU usage

## Install

**Option 1 · Steam Workshop (recommended)**
Subscribe on the [Steam Workshop](https://steamcommunity.com/sharedfiles/filedetails/?id=3847201260), then enable it in the player under **Workshop → Mod Manager** (创意工坊 → 模组管理).

**Option 2 · Local import**
Download the `.spmod` from [Releases](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases) → in the player go to **Settings → Workshop → Mod Manager → Import mod** (设置 → 创意工坊 → 模组管理 → 导入模组) → enable.

> On first enable, **restart the player** and grant the `library-read` (library access) permission when prompted — it is used for the first song's cover art and embedded lyrics.
>
> ⚠️ Do not use "local import + Steam subscription" at the same time: the player will flag a source conflict and disable both.

## Configuration

| Group | Main options |
| --- | --- |
| General | **Language**, display position, hide when idle, no-lyrics hint, horizontal/vertical fine-tuning |
| Secondary | Secondary taskbar toggle, position (follow main or custom), independent fine-tuning |
| Visualizer | Bars toggle, placement (cover-text / far left / far right), sensitivity, size, color (incl. cover colors) |
| Display | Width %, fixed width, overall scaling, second line (translation/next/auto) |
| Typography | Font, size, bold, stroke compensation, text alignment, word scanning, lyric offset |
| Appearance | Text color (system/light/dark/custom), background, border, shadow, corner radius |
| Cover | Show toggle, size, gap, corner radius, position |

- All sliders support **direct precise input**, automatically rounded and clamped to valid ranges
- "Reset all settings" restores every default in one click (takes effect immediately, not undoable)
- Changes apply instantly; the settings page shows stale values until closed and reopened (host limitation)

## Language support

The plugin's own UI text supports **Simplified Chinese / Traditional Chinese / English**, switchable under "General → Language" or following the system (zh-TW/HK/MO automatically get Traditional Chinese).

> Note: the settings page's own labels are rendered by the player (the host schema has no localization fields) and do not switch with this setting.

## Build

```powershell
# JDK 25 or newer required
$env:JAVA_HOME = "path-to-your-jdk"
.\gradlew.bat plugin    # produces build/libs/plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-<version>.spmod
.\gradlew.bat test      # unit tests (108 cases)
```

Packaging is done by the official `com.xuncorp.spw.workshop` Gradle plugin; the first build downloads dependencies from Tencent Cloud / Aliyun mirrors.

```
src/             plugin source (kotlin/java) and unit tests
docs/DESIGN.md   design notes and measured data
```

Issues and PRs are welcome: [Issue / PR](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/issues).

## FAQ

**Settings don't seem to apply?** Effects take place within 250 ms. The settings page shows stale values because the host does not auto-refresh — simply close and reopen it.

**No lyrics on the taskbar?** Check that the mod is enabled, the permission is granted, the track has lyrics, and the free taskbar area is at least 140 px wide. The "Show current status" button displays diagnostics.

**Instrumental tracks show "No lyrics"?** That is normal behavior; disable the hint under "General".

## Known limitations

- Only handles the taskbar at the **bottom of the screen** (top/side not supported); secondary taskbars are supported
- Word-by-word highlight is synthesized when no word-level timing exists; fast passages may drift slightly
- Dragging sliders shows floating-point values — a host limitation; close and reopen the settings page to see values rounded to one decimal
- The spectrum uses **real capture** (WASAPI loopback; a small .NET helper is compiled automatically on first use); requires .NET Framework 4 (bundled with Win10/11) and falls back to simulated motion when unavailable

## License & credits

This project is released under the **MIT** license (see [LICENSE](LICENSE)). Third-party copyright notes are in [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md); the changelog is in [RELEASE-NOTES.md](RELEASE-NOTES.md).

- Based on the community original [wen125dukhvuidh/spw-taskbar-lyrics](https://github.com/wen125dukhvuidh/spw-taskbar-lyrics) (MIT), modified — special thanks to the original author
- The taskbar embedding approach, settings system and lyric visual parameters reference / reproduce [ANYNC/TaskbarLyrics](https://github.com/ANYNC/TaskbarLyrics) (MIT)
- Spectrum styling, per-word motion and long-note emphasis are designed after [GaBoron/SPW-island](https://github.com/GaBoron/SPW-island) (GPL-3.0) and [AMLL / applemusic-like-lyrics](https://github.com/Steve-xmh/applemusic-like-lyrics) — design/algorithm reference only; all code is independently implemented
- Monet color extraction follows the idea of Material You dynamic color (Google)
- Thanks to [Salt Player](https://saltplayer.com) and the [SPW Workshop API](https://github.com/Moriafly/spw-workshop-api) (Xuncorp / Moriafly)

When using this project, please keep the copyright notices and license texts above.