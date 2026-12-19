<div align="center">

# 工作列歌詞 · 增強版

![工作列歌詞 · 增強版](../assets/banner.png)

**把 Salt Player 的歌詞顯示到 Windows 工作列上——逐字歌詞、即時音訊頻譜、Apple Music 式動效。**

[![Release](https://img.shields.io/github/v/release/LTDTT/SPW-Taskbar-Lyrics-Enhanced?include_prereleases&label=Release)](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases)
[![CI](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/actions/workflows/build.yml/badge.svg)](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/actions/workflows/build.yml)
![JDK](https://img.shields.io/badge/JDK-25%2B-orange)
![Windows](https://img.shields.io/badge/Windows-10%2F11%20x64-blue)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](../../LICENSE)

語言：[简体中文](../../README.md) · [English](README.en.md) · **繁體中文** · [日本語](README.ja.md)

[簡介](#-簡介) · [更新摘要](#-v1258最終版更新摘要) · [功能](#-功能亮點) · [安裝](#-安裝與使用) · [設定](#-設定體系) · [架構](#-架構) · [開發](#-開發與建置) · [疑難排解](#-疑難排解) · [維護](#-維護與封存) · [FAQ](#-常見問題)

</div>

---

> [!IMPORTANT]
> **最終版 / 停止維護**
>
> **v1.25.8 是本專案計畫內的最後一個版本。** 功能已相對完善，513 項測試全部通過；
> 專案**停止後續維護**——不再跟進 Salt Player／Workshop API 更新，也不再新增功能。
> 原始碼、歷史 Release 與文件仍可取得；下文「維護與封存」說明了相容性邊界與自行建置方式。

---

## 📌 簡介

本外掛是 [Salt Player for Windows](https://saltplayer.com) 的**創意工坊模組（Spmod）**，
把正在播放的歌曲歌詞渲染到 Windows 工作列的空閒區域（開始按鈕與系統匣之間）。

設計目標：**看得清、動得美、零打擾**——逐字歌詞精確到字，音訊頻譜跟著真實聲音律動，
所有樣式皆可調整，全程在本機執行、零網路請求。

| 面向 | 說明 |
|---|---|
| 歌詞渲染 | 逐字時間戳、AMLL 式長音強調、已唱／未唱雙色、雙行（翻譯／下一句）、日語風味羅馬音 |
| 音訊視覺化 | WASAPI 迴環擷取 + 2048 點 FFT；1~9 根柱；峰值帽／輝光／漸層獨立開關；四種樣式 |
| 取色 | 封面莫奈／漸層莫奈；黑白與灰階封面自動使用**單色莫奈** |
| 多語言 | 中日英使用內建 MiSans VF；韓文／西里爾／泰文等**按行回退**系統字型 |
| 互動 | 點擊封面／歌詞／頻譜控制播放；左右拖曳／上下拖曳切歌；四種切歌動畫樣式 |
| 多螢幕 | 副螢幕工作列獨立顯示（beta），熱插拔自適應 |
| 設定 | 13 組／68 項設定／105 個控制項；設定版本遷移、主題預設、匯入匯出 |
| 隱私 | 完全本機，零網路請求（見[安全與權限](#-安全與權限)） |

---

## 🆕 v1.25.8（最終版）更新摘要

| 類別 | 內容 |
|---|---|
| 多語言 | 韓文／西里爾／泰文等歌詞**按行回退**系統字型顯示；中日英仍使用內建 MiSans VF |
| 取色 | 黑白／灰階封面改用**單色莫奈**（依封面亮度衍生中性灰階），不再殘留上一首的顏色 |
| 架構 | 渲染器拆分為 `FrameLoop`／`WindowHost`／`FrameClock` 與一組純函式策略，行為不變 |
| 品質 | 像素級視覺回歸（12 張基線）納入 CI；測試 466 → 513 全數通過 |
| 修正 | 開啟「風味日語羅馬音」後，明明有空間卻把主行判為放不下而顯示「…」（浮點截斷）；沒有字級單元的整行羅馬音也未計入左側塊寬 |
| 修正（1.25.2） | 逐字羅馬音改以主行實際左緣為基準：置中／靠右對齊與換句過渡時不再與歌詞錯位 |
| 修正（1.25.3） | 換句過渡時舊行被套進目前行的區塊寬度重新置中／靠右對齊，出現整體縮排；改為每行依自身寬度規劃欄寬 |
| 修正（1.25.4） | 一行裡只有一個 MiSans 缺字的 `・`／`〜`／半形假名，整行日語就會回退系統字型；改為顯示層等價正規化（`・`→`•`、`〜`→`～`、半形假名→全形） |
| 修正（1.25.5） | 開啟風味日語羅馬音且有譯文時，文字對齊只作用在譯文、原歌詞不動；改為整組（羅馬音／原文／譯文）一起依對齊方式對齊 |
| 修正（1.25.6） | 回退字型快取按腳本區塊共用，♪ 與 emoji 等不同缺字可能共用錯誤字型；自訂字型不再做顯示層正規化 |
| 修正（1.25.7） | 逐字掃描不再每幀重啟 60ms 追趕（省 ~43ms）；截斷行平滑 70ms→20ms；新增「換句動畫」檔位與「逐字提前量」 |
| 優化（1.25.8） | 逐字掃描改為「低通＋速度前饋」平滑：維持零延遲的同時讓速度變化有柔和過渡 |
| 狀態 | **最終版，停止後續維護** |

**513 項測試**全部通過（含像素基線、設定契約、文件一致性）。

> 完整逐版記錄見 [CHANGELOG.md](../CHANGELOG.md)，本版發行說明見 [1.25.0 發行說明](../release/1.25.8.md)。

---

## ✨ 功能亮點

### 📖 逐字歌詞

- **逐字時間戳渲染**：解析 Enhanced LRC／TTML／YRC／QQ 逐字擴充／LRC 逐字，字級高亮零漂移；
- **長音強調（AMLL 式）**：長音字微放大 + 輝光 + 提亮，同高繪製、精準裁切，零重影；
- **雙行顯示**：翻譯／下一句／自動／不顯示；開啟「風味日語羅馬音」後固定三排；
- **掃描動效**：已唱部分輕微上浮；背景膠囊隨歌詞長短平滑伸縮；
- **四層歌詞來源**：手動指定檔案 → 內嵌標籤（FLAC／MP3／MP4 等）→ 同目錄 `.lrc` → 播放器逐行回呼，逐層自動後備；可在「歌詞來源」調整優先順序；相容 GBK；
- **雙語模糊對齊**：譯文行數與原文不同（只翻副歌、一句拆成兩句）時，依最接近的時間戳配對。

### 📊 即時音訊頻譜

- **真實頻譜**：WASAPI 迴環擷取 + 2048 點 Hann 窗 FFT（Parseval 歸一化），40Hz–16kHz 九段對數頻段；
- **電平映射**：不對稱 AGC（跟隨強音 250ms／跟隨弱音 4s）+ 軟肩壓縮——瞬態有衝勁、穩態不觸頂；
- **顯示彈道**：起 28/s、落 9/s 的不對稱指數平滑；峰值帽依重力回落；
- **行程級迴環**（Windows 11）：只擷取播放器的聲音，通知音、網頁影片不會攪動頻譜；
- **三層降級**：行程級迴環 → 全域迴環 → 模擬律動，永不黑屏；
- **四種樣式**：經典柱狀／膠囊／圓點／波形，柱數與柱寬可調。

### 🎨 取色與動效

- **封面取色**：歌詞、邊框、頻譜顏色隨封面衍生（封面莫奈）；支援多段漸層（漸層莫奈）；
- **單色莫奈**：純黑／純白／灰階封面依平均亮度衍生中性灰階，黑白封面也有層次，且不會沿用上一首的彩色；
- **配色模式**：跟隨主題／亮色／暗色／自訂／封面莫奈／漸層莫奈；
- **動畫**：入場／出場／換句／切歌皆有過渡；切歌可選**推屏／淡入淡出／縮放**，垂直手勢固定使用上推動畫。

### 🖱️ 點擊與手勢

- **點擊**：封面／歌詞／頻譜三塊區域分別設定為「暫停／繼續」「上一首」「下一首」，預設不回應；
  未設定時視窗維持點擊穿透，空白處不擋工作列；
- **左右拖曳**：右滑上一首、左滑下一首（方向與動作可調），觸發後先甩動回饋再推屏；
- **上下拖曳**：上滑下一首、下滑上一首，固定使用上推動畫，觸發距離更短；
- **互斥保護**：手勢開啟時不會誤判為點擊；拖曳過程中指標移出矮視窗仍能完成手勢。

### 🖥️ 多螢幕支援（beta）

- 外接顯示器的工作列同樣顯示歌詞，開關、位置、微調獨立設定並持久化；
- 熱插拔自動識別，跟隨播放器所在螢幕。

### 🔤 內建 MiSans VF 與多語言

- **預設字型**：內建 MiSans VF（可變字型，內嵌使用、未經修改），排版參數依它調校；
- **缺字回退**：內建字型不含韓文／西里爾／泰文等字形時，逐行回退到能顯示該書寫系統的系統字型
  （優先 Malgun Gothic／Noto 系列，再掃描系統字型目錄），結果依文字與書寫系統快取；
- **自訂字型**：在設定中輸入任意系統字型名稱即可替換，但自訂字型不保證觀感一致；
- 字型授權與聲明見 [THIRD-PARTY-NOTICES.md](../../THIRD-PARTY-NOTICES.md)。

### ⚡ 效能與無障礙

- **動畫幀率**：自動跟隨螢幕更新率／30／60／120 fps；
- **低效能模式**：幀率封頂 30、關閉裝飾動效（文字與排版不變）；
- **減少動效**：跟隨 Windows「顯示動畫」設定，關閉即瞬切；
- **動畫統一對齊 vblank**：換句捲動、淡入淡出、切歌推屏統一對齊 DWM 合成節拍後再繪製；
- **髒矩形重繪**：穩定幀只重繪逐字掃描／頻譜所在區域，背景與封面沿用上一幀像素；
- **靜止幀跳過／閒置零繪製**：畫面沒變且無動畫時整幀跳過，完全不可見時不再重繪推幀；
- **診斷**：設定 → 工具與備份 →「複製診斷資訊」，包含幀耗時、歌詞來源、字型回退、攔截計數等。

---

## 📦 安裝與使用

### 方式一：Steam 創意工坊（推薦）

1. 訂閱 [工作列歌詞 · 增強版](https://steamcommunity.com/sharedfiles/filedetails/?id=3816965315)；
2. 啟動 Salt Player → **創意工坊 → 模組管理** → 啟用「工作列歌詞 · 增強版」。

### 方式二：手動匯入

1. 從 [Releases](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases) 下載
   `plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-x.y.z.spmod`；
2. Salt Player → 設定 → 創意工坊 → 模組管理 → **匯入模組** → 選擇 `.spmod` → 啟用。

> ⚠️ 首次啟用需重新啟動 Salt Player，並授予「曲庫讀取」權限（讀取封面與內嵌歌詞）。
> 不要同時啟用 Steam 訂閱版與本機匯入版，會造成來源衝突。

### 基本使用

1. 播放任意歌曲，歌詞會出現在工作列；
2. 設定入口：**設定 → 創意工坊 → 工作列歌詞 · 增強版**（支援關鍵字搜尋）；
3. 切歌、暫停、拖曳進度即時回應，封面隨歌曲更新；
4. 在歌詞上左右／上下拖曳可切歌；可在設定裡開啟點擊控制。

---

## ⚙️ 設定體系

### 分組與設定檔

| 組 | 設定檔 | 內容 |
|---|---|---|
| 通用與位置 | `general.json` | 語言／顯示位置／無播放隱藏／無歌詞提示／水平・垂直微調 |
| 視窗與版面 | `display.json` | 寬度佔比／固定寬度／整體縮放／第二行模式 |
| 字型與文字 | `typography.json` | 字型／字號／加粗／筆畫補償／對齊／逐字掃描／歌詞偏移／羅馬音 |
| 背景與顏色 | `appearance.json` | 背景開關／透明度／尺寸／圓角／邊框／配色模式／文字陰影 |
| 文字顏色與陰影 | `appearance.json` | 自訂顏色、陰影參數 |
| 封面 | `cover.json` | 開關／位置／大小／間距／圓角 |
| 視覺化與頻譜 | `viz.json` | 開關／即時音訊／位置／樣式／柱寬／柱數／靈敏度／大小／配色／輝光／峰值帽 |
| 歌詞來源 | `general.json` | 內嵌／同名 lrc／手動檔案 |
| 字幕與時間 | `typography.json` | 逐字掃描／節奏自適應／偏移／羅馬音／譯文間距 |
| 動畫與效能 | `display.json` | 動畫幀率／低效能模式 |
| 點擊與手勢 | `general.json` | 點擊開關／三個區域動作／左右・上下滑動動作／觸發距離／切歌動畫樣式 |
| 副螢幕工作列 | `secondary.json` | 開關／位置／微調 |
| 工具與備份 | `tools.json` | 重新啟動／狀態／複製診斷／複製歌詞／搜尋設定／主題預設／匯入匯出／重設 |

> 多個分組可以共用同一個設定檔（例如「通用」與「歌詞來源」都在 `general.json`），
> 分組只影響設定頁面的排列，不影響儲存。

### 設定遷移與強健性

- **版本號**：設定檔內含隱藏鍵 `general.configVersion`；外掛升級後依版本決定遷移與清理；
- **舊鍵清理**：只清理已知分組中已移除功能的鍵，保留宿主或未來版本寫入的其他資料；
- **改名對映**：`ConfigMigration.RENAMED_KEYS` 支援將舊鍵的值搬到新鍵，搬移後再執行清理，避免改名遺失設定；
- **原子寫入**：清理時先寫入暫存檔再原子替換，避免宿主讀到只寫了一半的 JSON；
- **降級保護**：安裝回舊版本時，不會刪除新版本寫入的鍵；
- **主題預設**：版面／字型／背景／封面／頻譜可儲存為具名主題，支援匯入匯出；
- **完整備份**：所有設定可匯出為 `key=value` 文字，匯入時依預設值型別轉換，並將數值限制在有效範圍內。

### 重點設定項

| 設定鍵 | 說明 | 預設 |
|---|---|---|
| `general.anchor` | 顯示位置：`left` / `center` / `right` | center |
| `general.autoHideWhenNoPlayback` | 無播放時隱藏視窗 | 開 |
| `display.widthPercent` | 視窗佔工作列閒置區域的寬度百分比 | 100 |
| `display.secondLine` | 第二行：`none` / `next` / `translation` / `auto` | auto |
| `display.frameRate` | 動畫幀率：auto / 30 / 60 / 120 | auto |
| `typography.fontSize` | 字號（96 DPI 基準的邏輯像素） | 14 |
| `typography.wordScanning` | 逐字掃描動畫 | 開 |
| `appearance.foregroundMode` | 配色：system / light / dark / custom / monet / monet-gradient | system |
| `cover.size` | 封面大小（背景高度百分比） | 80 |
| `viz.style` | 頻譜樣式：bars / pills / dots / wave | bars |
| `general.swipeAnimation` | 左右滑切歌動畫：slide / fade / zoom | slide |
| `display.lineChangeAnimation` | 換句動畫：normal / quick / off | normal |
| `typography.wordLeadMs` | 逐字提前量（毫秒，正=提前亮） | 0 |

> 完整 **68 項設定**（13 組 / 105 個控制項）見設定介面；用「設定搜尋」可依關鍵字直達。

---

## 🏗️ 架構

### 元件職責

| 元件 | 職責 |
|---|---|
| `TaskbarLyricsPlugin` | 外掛入口：設定載入與遷移 → 字型預先載入 → `PluginRuntime.attach` |
| `PluginRuntime` | 生命週期、各螢幕渲染器管理、設定快照與輪詢、診斷出口 |
| `LyricsStore` | 播放狀態與位置時鐘、歌詞解析結果、換曲狀態機、歌單／封面快取協調 |
| `FrameLoop` | 每螢幕幀迴圈：建構幀、換句過渡、推屏編排、顯隱、幀節拍、狀態文字 |
| `WindowHost` | 視窗生命週期：工作列掃描與認領、幾何計算、建窗／重建／拆除、推幀、訊息幫浦 |
| `FrameClock` | 幀等待、歌詞事件提前喚醒、停止廣播、最後 1ms 自旋收尾 |
| `LyricsPainter` | Java2D 繪製：版面、遮罩快取、掃描／長音、髒區繪製、命中區域、字型回退 |
| `PushPolicy`／`PushRenderer` | 推屏狀態機（純函式 + 測試）與動畫合成（快照／甩動／四種樣式） |
| `ClickWatcher`／`GestureActionResolver` | 指標輪詢、全螢幕與視窗防護、手勢辨識；手勢 → 動作對映 |
| `DirtyRegion`／`RepaintPolicy`／`AnimationPolicy`／`FramePacing`／`VisibilityPolicy` | 幀迴圈決策（純函式，均有測試） |
| `config` | 設定讀寫、版本遷移、改名對映、備份、主題預設、極簡 JSON |
| `ui` | 設定搜尋視窗、主題預設視窗（Swing 自建視窗，宿主設定頁無法插入自訂控制項） |
| `Win32`／`TaskbarLayerWindow` | JNA 封裝；`WS_EX_LAYERED` 分層視窗 + `UpdateLayeredWindow` 推幀 |

### 一幀的資料流

```
宿主回呼 ──► LyricsStore（播放／位置／歌詞／封面）
                 │ contentSnapshot()
                 ▼
FrameLoop.buildFrame ──► LyricsFrame + key
                 │
                 ├─ advance()：是否起換句過渡（LineTransition）
                 ├─ PushPolicy：推屏狀態機（IDLE → NUDGE → PUSH）
                 ├─ PushRenderer：合成動畫幀（快照 + 甩動 + 樣式）
                 └─ LyricsPainter：繪製（穩定幀可走髒區）
                 ▼
WindowHost.pushFrame ──► TaskbarLayerWindow.UpdateLayeredWindow
```

### 執行緒模型

- **每螢幕一條渲染執行緒**：所有 Win32 呼叫都在建立視窗的執行緒上執行（訊息幫浦 + 推幀）；
- **點擊監聽執行緒**：每螢幕一條，每 10ms／20ms 輪詢滑鼠，向渲染執行緒投遞推屏請求（volatile 循序寫入）；
- **設定輪詢**：宿主變更通知即時生效；無通知時以 250ms（可見）／2s（完全不可見）為後備重新讀取；
- **頻譜擷取**：獨立小幫手行程，隨外掛啟停，宿主結束或管線關閉時自動收尾；
- **歌詞解析**：獨立執行緒池，解析結果透過不可變快照發布給渲染執行緒。

### 推屏動畫狀態機

```
IDLE ──(手勢請求)──► NUDGE（甩動回饋，等新歌）
                        │ nudgeStep
                        ├─ 新歌到達且甩動結束 ──► PUSH（420ms，凍結新歌首幀）
                        └─ 逾時／歌曲未變／畫面淡出 ──► IDLE
PUSH ──(進度 1.0)──► IDLE（記錄停留歌曲，供排隊推屏銜接）
```

- 推屏忙碌時請求不會被丟棄：動畫結束後，從「畫布上停留的歌曲」繼續推下一段；
- 開始推屏時只釋放甩動暫存圖，**舊頁面快照保留**用於合成（重構期間曾因此回歸一次，已補上測試）；
- 穩定幀才走髒區重繪；過渡幀與過渡結束後的第一幀整幀重繪，避免殘影。

### 字型與取色管線

```
MiSans VF（內建） ──可顯示？──► 直接繪製
        │否
        ▼
逐行選擇系統字型：AWT allFonts → 字型目錄檔案掃描（AWT 看不到的 GDI 字型）
        │  依文字／書寫系統區塊 LRU 快取（含查無結果）
        ▼
LyricsPainter 以該行字型繪製，中日英行仍使用 MiSans

封面 ──► 12 個色相群投票 → 主色相 → accent / lyric / deep / gradient
        │無彩色（黑白／灰階）
        ▼
單色莫奈：依平均亮度衍生中性灰階（含漸層端點）
```

### 專案結構

```
src/main/kotlin/io/github/hiki/spwtaskbarlyricsenhanced/
├── TaskbarLyricsPlugin.kt      # 外掛入口
├── PluginRuntime.kt            # 生命週期／設定快照／診斷
├── HostCapabilities.kt         # 宿主 API 能力探測（isPlaying 等）
├── Diag.kt / I18n.kt           # 診斷計數、介面文案
├── lyrics/                     # 播放狀態、解析、選擇器、快取
├── render/                     # 幀迴圈、繪圖、動畫、字型、取色、Win32 封裝
├── config/                     # 設定、遷移、備份、主題預設、MiniJson
├── actions/                    # 點擊動作與工具按鈕
└── ui/                         # 設定搜尋視窗、主題預設視窗
src/main/java/.../render/       # Win32 / TaskbarLayerWindow（JNA）
src/main/resources/             # preference_config.json、字型、GBK 表
src/test/                       # 513 項測試 + golden 基線
docs/                           # CHANGELOG、測試說明、架構、重構記錄、發行說明
```

### 測試策略

| 層級 | 內容 | 執行環境 |
|---|---|---|
| 純邏輯單元測試 | 手勢、推屏策略、位置時鐘、設定遷移／契約、主題、字型回退 | 所有平台 |
| 渲染結構不變量 | 與字型無關的幾何／層級斷言 | CI 必跑 |
| 像素基線 | `RenderGoldenTest` 12 個場景，使用內建 MiSans VF（確定性高） | CI 必跑 |
| 文件一致性 | 測試數量、設定數量與 README 的聲明一致 | CI 必跑 |

更新像素基線：`.\gradlew.bat test --tests "*RenderGoldenTest*" -Pgolden.update=true`。
像素基線以內建 MiSans VF 產生、不依賴主機字型，因此納入 CI；結果固定以 CI 的 JDK 26 光柵化為準，**升級 CI 的 JDK 時必須**以同一指令重新產生基線。

---

## 🔧 開發與建置

### 環境需求

| 依賴 | 版本 |
|---|---|
| JDK | **25+**（Temurin；CI 使用 JDK 26） |
| Gradle | 9.8.0（Wrapper 內附） |
| 作業系統 | Windows 10／11 x64 |
| 宿主 | Salt Player for Windows 1.20.x |
| Workshop API | `0.1.0-dev25`（編譯期依賴） |

### 建置與測試

```powershell
# 建置（含單元測試與外掛封裝）
.\gradlew.bat test plugin

# 僅測試
.\gradlew.bat test

# 產物
build\libs\plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-x.y.z.spmod
```

- GitHub Actions 在每次 push／PR 自動建置、執行全部測試並驗證 `.spmod` 資訊清單；
- 驗證指令碼：`.github\scripts\verify-spmod.ps1 -SpmodPath <jar> -ExpectedVersion <ver>`；
- 三層驗證細節見 [docs/TESTING.md](../TESTING.md)，架構與重構記錄見 [docs/ARCHITECTURE.md](../ARCHITECTURE.md)、[docs/refactor/](../refactor/)。

### 版本與分支

- 版本號 `x.y.z`：`y` 為功能版本，`z` 為修正版本；
- 每次封裝都必須遞增版本號；發行時標記 `vX.Y.Z` 標籤，由 Release 工作流程建置並附帶 SHA256。

---

## 📊 效能與佔用

| 指標 | 說明 |
|---|---|
| 幀耗時 | 穩定幀通常 <1ms（逐字掃描時約 1–3ms），推屏動畫約 1–4ms／幀（視機器而定） |
| 閒置 | 完全不可見時不重繪、不推幀；暫停且畫面靜止時整幀跳過 |
| 記憶體 | 內建字型約 20MB；封面快取、文字遮罩、寬度快取皆有上限 |
| 頻譜 | 小幫手行程 CPU 佔用 <1%（i5 等級、44.1kHz 實測） |
| 啟動 | 外掛 attach 時於背景預先載入字型，減少首幀等待 |

---

## 🔒 安全與權限

- **權限**：僅 `library-read`（曲庫讀取），設定由宿主代寫；
- **無網路**：不申請網路權限，零網路請求；頻譜小幫手只讀取本機音訊與檔案；
- **行程邊界**：頻譜小幫手為獨立行程，隨宿主結束，可單獨結束；
- **資料**：解析與渲染全部在本機完成，不收集、不上傳任何資料。

---

## 🧯 疑難排解

| 症狀 | 原因 | 處理 |
|---|---|---|
| 歌詞不顯示 | 權限未授予／無歌詞來源 | 重新啟動並授權「曲庫讀取」；確認內嵌歌詞或 `.lrc` |
| 韓文／泰文顯示成方框 | 系統沒有對應字型或回退失敗 | 安裝對應語言字型（如 Malgun Gothic／Noto Sans）；診斷資訊可見字型回退結果 |
| 頻譜不動／顯示模擬律動 | 無 .NET4／擷取被攔 | 更新系統；放行小幫手或改用模擬律動 |
| 覆蓋用色不像封面 | 封面為黑白／灰階 | 使用單色莫奈（屬預期行為） |
| 工作列被推到螢幕中間 | 水平邊距不足 | 調大水平邊距 |
| 與其他歌詞外掛衝突 | 多外掛爭用工作列 | 只啟用一個 |
| 逐字對不上 | 歌詞沒有逐字時間戳 | 換成帶逐字標籤的歌詞，或使用逐行模式 |
| 副螢幕不顯示 | beta 限制 | 檢查副螢幕開關與播放器所在螢幕 |

> 回報問題時請附上：Salt Player 版本、Windows 版本、重現步驟，以及設定 → 工具與備份 →
> 「複製診斷資訊」的內容（唯讀記憶體，不寫入磁碟、不上傳）。

---

## ❓ 常見問題

**支援哪些系統？**
Windows 10／11 x64，需要 Salt Player for Windows 1.20.x。最終版依 Workshop API dev25 建置，
不保證與未來宿主版本相容。

**會收集資料嗎？**
不會。零網路請求、零上傳。

**即時音訊視覺化第一次要等幾秒？**
首次會用系統內建的 C# 編譯器產生小幫手（一次性，約 1–3 秒），之後重複使用。

**為什麼最終版停止維護？**
功能與穩定性已相對完善；作者已將專案封存，原始碼與歷史版本仍可取得。

---

## 🧾 維護與封存

本專案**已停止維護**，以下是封存後仍需了解的資訊：

- **相容性邊界**：最後一版依 Salt Player 1.20.x（Workshop API `0.1.0-dev25`）建置；
  宿主升級後介面若有變化，可能使外掛失效，需自行調適；
- **自行建置**：儲存庫包含完整原始碼與 Wrapper，依「開發與建置」一節即可產出 `.spmod`；
  需自行處理 `spw-workshop-api` 版本與宿主的搭配；
- **Issue／PR**：封存後可能不再處理，請優先自行排查或 Fork；
- **已知限制**：
  - 不做 GPU 渲染（Java2D CPU 光柵化），極高解析度下幀耗時隨像素數成長；
  - 日語羅馬音依賴歌詞內建的 ruby／靜態規則，沒有完整的漢字讀音辭典；
  - 多語言按**行**回退，同一行混排（如韓英混排）會統一使用回退字型；
  - 不提供線上歌詞搜尋，維持零網路請求；
- **歷史產物**：Release 頁面保留所有 `.spmod` 與 SHA256，可隨時回退舊版本。

---

## 🙏 致謝

- 基於社群原作 [wen125dukhvuidh/spw-taskbar-lyrics](https://github.com/wen125dukhvuidh/spw-taskbar-lyrics)（MIT）修改；
- 工作列嵌入方案、設定體系與視覺參數參考 [ANYNC/TaskbarLyrics](https://github.com/ANYNC/TaskbarLyrics)（MIT）；
- 頻譜樣式、逐字動效與長音強調的設計思路參考
  [GaBoron/SPW-island（靈動詞島）](https://github.com/GaBoron/SPW-island)（GPL-3.0）與
  [AMLL](https://github.com/Steve-xmh/applemusic-like-lyrics)——僅作風格與演算法思路參考，程式碼皆為獨立實作；
- 頻譜質感配方參考 [karlstav/cava](https://github.com/karlstav/cava)（MIT）；
- 莫奈取色思路參考 Material You 動態配色（Google）；
- 感謝 [Salt Player](https://saltplayer.com) 與
  [SPW Workshop API](https://github.com/Moriafly/spw-workshop-api)（Xuncorp／Moriafly）；
- 內建 MiSans 字型由小米提供，內嵌使用，見 [THIRD-PARTY-NOTICES.md](../../THIRD-PARTY-NOTICES.md)。

---

## 📄 授權

本專案採用 **MIT** 授權（見 [LICENSE](../../LICENSE)）。
第三方版權與聲明見 [THIRD-PARTY-NOTICES.md](../../THIRD-PARTY-NOTICES.md)；
更新記錄見 [CHANGELOG.md](../CHANGELOG.md)。
