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

[簡介](#-簡介) · [功能](#-功能亮點) · [安裝](#-安裝) · [配置參考](#-配置參考) · [架構](#-架構) · [開發](#-開發與構建) · [疑難排解](#-疑難排解) · [FAQ](#-常見問題)

</div>

---

## 📌 簡介

本外掛是一個 [Salt Player for Windows](https://saltplayer.com) 的**創意工坊模組（Spmod）**，
把正在播放的歌曲歌詞渲染到 Windows 工作列的閒置區域（開始按鈕與系統匣之間）。

設計目標：**看得清、動得美、零打擾**——逐字歌詞精確到字，音訊頻譜跟著真實聲音律動，
全部樣式可調，全程本機執行、零網路請求。

| 維度 | 說明 |
|---|---|
| 歌詞渲染 | 逐字時間戳渲染、AMLL 式長音強調、已唱/未唱雙色、雙行（翻譯/預告） |
| 音訊可視化 | WASAPI 迴環擷取 + 2048 點 FFT，1~9 根柱，峰值帽 / 輝光 / 漸層可開關 |
| 取色 | 莫奈動態取色（封面莫奈 / 漸層莫奈），色彩隨專輯封面派生 |
| 多螢幕 | 副螢幕工作列獨立顯示（beta），熱插拔自適應 |
| 在地化 | 簡體中文 / 繁體中文 / English / 日本語 / 跟隨系統 |
| 隱私 | 完全本機，零網路請求（詳見[安全與權限](#-安全與權限)） |

---

> **最終版 / 停止維護**：v1.25.0 是本專案計畫內的最後一個版本，功能已相對完善，專案停止後續維護（原始碼與歷史 Release 仍可取得）。

## 🆕 v1.25.0（最終版）更新摘要：多語言歌詞回退、黑白封面單色莫奈、內部重構、測試 481 項。

| 類別 | 內容 |
|---|---|
| 字型 | 內建 **MiSans VF**（可變字型）為預設，排版依它調校；仍可自訂系統字型 |
| 互動 | 點封面 / 歌詞 / 頻譜控制播放；**左右拖動切歌**（右滑上一首、左滑下一首），帶推屏動畫 |
| 設定 | 設定檔帶版本號，升級自動清理已移除功能的舊鍵；改設定即時生效 |
| 修正 | 「設定改了沒反應」、封面圓角被寫成小數、手勢在螢幕任意位置誤觸發、推屏與換歌動畫疊加 |
| 動畫 | 推屏 / 省略號動畫平滑化；靜止影格跳過 + 影格耗時診斷 |
| 品質 | 渲染結構不變量、設定契約、文件一致性測試，全部進 CI |

> 完整逐版記錄見 [CHANGELOG.md](../CHANGELOG.md)。

## ✨ 功能亮點

### 📖 逐字歌詞
- **逐字時間戳渲染**：逐字解析內嵌逐字標籤（Enhanced / TTML / YRC / LRC 逐字擴展），字級高亮零漂移
- **長音強調（AMLL 式）**：長音字微放大 + 輝光 + 提亮；同高繪製 + 嚴絲合縫裁切，零重影
- **雙行顯示**：翻譯或下一句歌詞同屏顯示，行間距可調（自動 / 單行 / 雙行 / 隱藏）
- **掃描動效**：已唱歌詞輕微上浮；背景膠囊隨歌詞長短自動伸縮（約 120ms 平滑過渡）
- **三級歌詞來源**：內嵌標籤（FLAC / MP3 / MP4）→ 同目錄 `.lrc` → 播放器逐行回呼，自動兜底；GBK 編碼相容

### 📊 即時音訊頻譜
- **真實頻譜分析**：WASAPI 迴環擷取 + 2048 點 Hann 窗 FFT（Parseval 歸一化），40Hz–16kHz 九段對數頻段
- **電平映射**：不對稱 AGC（跟上強音 250ms / 跟下弱音 4s）+ 軟肩壓縮（`1−e^(−rel^1.2)`）——瞬態有衝勁、穩態不頂滿
- **顯示彈道**：起 28/s、落 9/s 的不對稱指數平滑（VU 表手感）；峰值帽按重力回落（0.45/s）
- **行程級迴圈**（Windows 11）：只擷取播放器的聲音——通知音、網頁影片不會攪動頻譜
- **三級降級**：行程級迴圈 → 全域迴圈 → 模擬律動，永不黑屏
- **可變柱數**：1~9 根柱（9 個對數頻段智慧聚合），峰值帽 / 輝光 / 漸層均為獨立開關

### 🎨 莫奈取色與動效
- **封面取色**：歌詞與頻譜顏色隨專輯封面派生（封面莫奈 / 漸層莫奈），封面切換交叉淡化
- **五種配色**：跟隨主題（預設）/ 白→紫漸層 / 封面取色 / 莫奈 / 自訂
- **動效系統**：入場/出場/切換三態動畫，時長與緩動曲線可調

### 🖥️ 多螢幕支援（beta）
- 外接顯示器的工作列同樣顯示歌詞；開關、位置、微調獨立設定並持久化
- 熱插拔自動識別，跟隨播放器所在螢幕

### 🧩 配置體系
- **12 組 51 項設定（90 個控制項）**，逐項帶說明；滑桿旁可直接輸入精確數值
- **設定搜尋窗**：關鍵字即時過濾，直達目標項
- 即時生效：配色、排版、動效改動無需重啟


### ⚡ 效能與無障礙
- **動畫幀率檔位**：自動跟隨螢幕更新率 / 30 / 60 / 120 fps
- **低效能模式**：幀率封頂 30、幀尾不自旋、封面換圖不淡化、背景收縮不平滑（文字與版面不變）
- **減少動效**：跟隨 Windows「顯示動畫」設定，關閉即瞬切
- **閒置零繪製**：完全不可見時不再重繪畫布、也不再呼叫 `UpdateLayeredWindow`
- **診斷按鈕**：設定 → 一般 → 「複製診斷資訊」，把最近事件時序複製到剪貼簿（唯讀記憶體，不落盤、不上傳）

---

## 📦 安裝

### 方式一：Steam 創意工坊（推薦）
1. 訂閱 [工作列歌詞 · 增強版](https://steamcommunity.com/sharedfiles/filedetails/?id=3816965315)
2. 啟動 Salt Player → **創意工坊 → 模組管理** → 啟用「工作列歌詞 · 增強版」

### 方式二：手動匯入
1. 從 [Releases](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases) 下載
   `plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-x.y.z.spmod`
2. Salt Player → 設定 → 創意工坊 → 模組管理 → **匯入模組** → 選擇 `.spmod` → 啟用

> ⚠️ **首次啟用需重新啟動 Salt Player**。重啟後會請求「曲庫讀取」權限（讀取首曲封面與內嵌歌詞）。
> 請勿與本機匯入版同時啟用，會來源衝突。

---

## 🚀 使用

1. 啟用模組後播放任意歌曲，歌詞即顯示在工作列上
2. 設定入口：**設定 → 創意工坊 → 工作列歌詞 · 增強版**（支援搜尋）
3. 切歌 / 暫停 / 進度拖動即時回應，專輯封面隨歌曲自動更新

---

## ⚙️ 配置參考

### 設定總覽

| 組 | 設定檔 | 內容 |
|---|---|---|
| 一般（位置與行為） | `general.json` | 語言 / 顯示位置 / 無播放時隱藏 / 無歌詞提示 / 微調 |
| 顯示（尺寸） | `display.json` | 寬度佔比 / 固定寬度 / 整體縮放 / 第二行 / **動畫幀率** / **低效能模式** |
| 排版（字型） | `typography.json` | 字型 / 字號 / 加粗 / 筆畫補償 / 對齊 / 逐字掃描 / 歌詞偏移 / 逐字節奏 |
| 外觀（顏色與背景） | `appearance.json` | 配色 / 背景開關·透明度·顏色 / 背景尺寸·圓角·邊框 / 文字陰影 / 背景收縮 |
| 封面 | `cover.json` | 開關 / 大小 / 間距 / 圓角 / 位置 |
| 視覺化（頻譜條） | `viz.json` | 開關 / 即時音訊 / 柱數 / 峰值帽 / 輝光 / 靈敏度 / 大小 / 位置 / 配色 |
| 副顯示器 | `secondary.json` | 開關 / 顯示位置 / 微調 |

### 重點設定項

| 設定鍵 | 說明 | 預設 |
|---|---|---|
| `general.anchor` | 顯示位置：`left` / `center` / `right` | center |
| `general.autoHideWhenNoPlayback` | 無播放時隱藏視窗 | 開 |
| `display.widthPercent` | 視窗佔工作列可用區的寬度百分比 | 100 |
| `display.secondLine` | 第二行：`none` / `next` / `translation` / `auto` | auto |
| `display.frameRate` | 動畫幀率：`auto` / `30` / `60` / `120` | auto |
| `display.lowPerformance` | 低效能模式（幀率上限 30、不做交疊淡化） | 關 |
| `typography.fontSize` | 字號（邏輯像素，96 DPI 基準） | 14 |
| `typography.textGammaPercent` | 筆畫補償（100 = 不補償） | 130 |
| `typography.wordScanning` | 逐字掃描動畫 | 開 |
| `appearance.foregroundMode` | 配色：`system` / `dark` / `light` / `custom` / `monet` / `monet-gradient` | system |
| `cover.size` | 封面大小（背景高度的百分比） | 80 |
| `viz.bars` | 頻譜條數量（1–9） | 4 |

> 完整 **66 項設定**（13 組 / 102 個控制項）見「設定」介面；用**設定搜尋**可關鍵詞直達。

---

## 🏗️ 架構

### 模組職責

| 套件 | 職責 |
|---|---|
| `PluginRuntime` | 生命週期、每螢幕渲染執行緒、進度/逐字/頻譜狀態機、IPC 派發 |
| `config` | 59 項配置的讀取、校驗、持久化，以及設定版本遷移 / 舊鍵清理 |
| `cover` | 圖像載入、縮圖、封面快取（三態失效） |
| `lyrics` | 播放狀態機、逐行/逐字解析、三級歌詞來源、歌詞儲存 |
| `render` | 版面 / 度量 / 繪圖 / 推幀、動效引擎、頻譜、莫奈取色、Win32 封裝 |
| `secondary` | 副螢幕工作列版面與持久化（beta） |

### 渲染管線

```
PluginRuntime（每螢幕一條渲染執行緒，跟隨顯示器更新率 60–120fps）
   │  逐行選擇器 + 轉場/逐字/長音/頻譜狀態機
   │  文字度量（FontMetrics，按行快取 + LRU 寬度快取）
   ▼
LyricsPainter（離屏合成：雙行已唱遮罩 / 背景膠囊 / 頻譜條 / 封面）
   │  BufferedImage 掩膜快取（尺寸/狀態變化才重建；安靜段跳過漸層）
   ▼
TaskbarLayerWindow（WS_EX_LAYERED 分層視窗推幀（寫入 DIB 後 UpdateLayeredWindow），亮度自適應閃避，
                  Win+P / 熱插拔 / 底色變化自動重建）
```

### 頻譜擷取鏈路與協定

```
spectrum-helper.exe（.NET Framework 4 小助手，MIT，隨包分發、執行時自動編譯）
  ① 行程級迴圈（Win11+）：只擷取播放器自己的聲音
  ② 全域迴圈（任意 Windows）：系統混音
  ③ 模擬律動（無擷取條件）：內建正弦律動
   │
   │  stdout 協定：
   │    "READY"                       就緒
   │    "0.12,0.45,0.31,..."          每 2048 取樣一行，9 個對數頻段電平（0..1）
   │    "0,0,0,0"                     靜音逾 150ms 復位
   ▼
RealSpectrumSource（9 槽緩衝 + VU 彈道平滑）
   ▼
VizLevels（9 段按對數切片聚合為 N 柱）
   ▼
VizBars（漸層柱身 + 峰值帽 + 可選輝光）
```

### 執行緒與生命週期
- **渲染執行緒**：每螢幕一條（主執行緒負責與外掛系統通訊與配置事件）
- **擷取行程**：`spectrum-helper.exe` 隨外掛啟動/停止，宿主結束或管道關閉自動收尾
- **狀態機**：進度、逐字、轉場、頻譜各自獨立，互不阻塞；配置變更走同一佇列即時生效

---

## 🔧 開發與構建

### 環境要求
| 依賴 | 版本 |
|---|---|
| JDK | **25+**（Temurin） |
| Gradle | 9.8.0（Wrapper 自帶） |
| 作業系統 | Windows 10 / 11 x64 |
- 三層驗證（單元測試 / 渲染結構不變量 / 像素基準）的分工與執行方式見 [docs/TESTING.md](../TESTING.md)
- 文件與程式碼的一致性由 `DocsConsistencyTest` 把關：README 的鍵名、測試數量、格式宣告都會自動核對

### 構建與測試

```powershell
# 構建（含單元測試）
.\gradlew.bat test plugin

# 僅測試
.\gradlew.bat test

# 產物
build\libs\plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-x.y.z.spmod
```

- **481 項測試**：歌詞解析（LRC / YRC / 雙語配對 / BOM 與容錯編碼）、容器解析（mp3·flac·m4a·ogg·opus·ape·wv·aiff·dsf·wav）、版面與度量、快取三態、
  色調映射、頻譜聚合、設定往返與**契約測試**、副螢幕持久化、**渲染結構不變量**等
- GitHub Actions 每次 push / PR 自動構建打包

### 發布流程與版本策略
1. 修改程式碼並補測試 → `test plugin` 全綠
2. **遞增版本號**（`build.gradle.kts` 的 `version`，每次打包必遞增）
3. 更新 `docs/CHANGELOG.md`
4. 提交推送 → GitHub Release（附 `.spmod`）→ Steam 工坊同步

版本號 `x.y.z`：`y` 為功能版本，`z` 為修復版本；對 `1.20.x` 的支援隨 Salt Player 主版本演進。

---

## 🔒 安全與權限

- **權限沙箱**：僅 `library-read`（曲庫讀取；設定由宿主代寫）
- **無網路**：不請求網路權限，零網路請求；`spectrum-helper.cs` 只讀本機音訊與檔案
- **行程邊界**：頻譜小助手為獨立行程，隨宿主結束，可在工作管理員獨立結束
- **資料**：所有解析與渲染本機完成，不收集、不上傳任何資料

---

## 📊 效能

- 渲染預設跟隨螢幕更新率；可降到 30fps，低效能模式再封頂 30fps
- 分層視窗推幀：自下而上寫入 DIB 後 `UpdateLayeredWindow`，整體透明度交給 DWM 合成
- 文字度量按行快取、文字寬度 LRU、遮罩快取，僅尺寸/狀態變化時重建
- **完全不可見時不重繪也不推圖**：暫停/播放結束後不再每 33ms 重繪整張畫布
- 靜音段短柱走純色快路徑；頻段聚合零拷貝
- 頻譜小助手 CPU 佔用 <1%（i5 等級、44.1kHz 實測）

---

## 🧯 疑難排解

| 症狀 | 原因 | 處理 |
|---|---|---|
| 歌詞不顯示 | 權限未授予 / 無歌詞來源 | 重啟並授權「曲庫讀取」；確認內嵌歌詞或 `.lrc` |
| 頻譜不動 / 顯示「模擬律動」 | 無 .NET4 / 擷取被擋 | 更新系統（.NET4 自帶）；放行小助手或改「模擬律動」 |
| 工作列被推到螢幕中間 | 水平邊距不足 | 調大「水平邊距」保持工作列置中 |
| 與別的歌詞外掛衝突 | 多外掛爭用工作列 | 只啟用一個 |
| 逐字對不上 | 歌詞無逐字時間戳 | 換用帶逐字標籤的歌詞；或用普通逐行模式 |
| 副螢幕不顯示 | beta 限制 | 檢查副螢幕開關與播放器所在螢幕 |
| 切歌時歌詞卡一下才出現 | 舊版把換曲誤判成引擎擾動（1.2.44 已修） | 升級到 1.3.0；若仍有，點「複製診斷資訊」把時序發出來 |
| 封面只顯示中間一塊 | 舊版把記憶體上限當成裁切邊長（1.2.40 已修） | 升級到 1.3.0 |

---

## ❓ 常見問題

**Q：支援哪些系統？**
Windows 10 / 11 x64，需要 Salt Player for Windows 1.20.x。

**Q：即時音訊可視化首次要等幾秒？**
首次使用會用系統自帶 C# 編譯器產生小助手（一次性，約 1–3 秒），之後直接重用。

**Q：會收集資料嗎？**
不會。零網路請求、零上傳，詳見[安全與權限](#-安全與權限)。

---

## 🤝 貢獻指南

1. Fork → 建分支（`feat/xxx` 或 `fix/xxx`）→ 提 PR
2. PR 前請保證 `.\gradlew.bat test plugin` 全綠，並補充/更新測試
3. Bug 報告請附：Salt Player 版本、Windows 版本、重現步驟、期望行為
4. 新增配置項需：預設值、說明文案（四語）、配套測試

---

## 📄 授權

本專案採用 **MIT** 授權（見 [LICENSE](../../LICENSE)）。
第三方版權與聲明見 [THIRD-PARTY-NOTICES.md](../../THIRD-PARTY-NOTICES.md)；
更新記錄見 [CHANGELOG.md](../CHANGELOG.md)。

---

## 🙏 致謝

- 基於社群原作 [wen125dukhvuidh/spw-taskbar-lyrics](https://github.com/wen125dukhvuidh/spw-taskbar-lyrics)（MIT）修改，特此致謝原作者
- 工作列嵌入方案、設定體系與歌詞視覺參數參考/復刻自 [ANYNC/TaskbarLyrics](https://github.com/ANYNC/TaskbarLyrics)（MIT）
- 頻譜樣式、逐字動效與長音強調的設計思路參考 [GaBoron/SPW-island（靈動詞島）](https://github.com/GaBoron/SPW-island)（GPL-3.0）與 [AMLL / applemusic-like-lyrics](https://github.com/Steve-xmh/applemusic-like-lyrics)——僅作風格與演算法思路參考，程式碼均為獨立實現
- 頻譜條質感配方（峰值帽 / 漸層 / 可變柱數）參考 [karlstav/cava](https://github.com/karlstav/cava)（MIT）
- 莫奈取色思路參考 Material You 動態配色（Google）
- 感謝 [Salt Player](https://saltplayer.com) 與 [SPW Workshop API](https://github.com/Moriafly/spw-workshop-api)（Xuncorp / Moriafly）