**[简体中文](README.md)** | **繁體中文** | [English](README.en.md) | [日本語](README.ja.md)

<div align="center">

# 工作列歌詞 · 增強版

**在 Windows 工作列上顯示歌詞的 Salt Player for Windows 外掛**

逐字歌詞支援 · 內嵌歌詞與封面 · 流暢切換動畫 · 副螢幕支援(beta) · 完全免費開源

基於社群原作 [wen125dukhvuidh/spw-taskbar-lyrics](https://github.com/wen125dukhvuidh/spw-taskbar-lyrics)（MIT）修改

在此感謝原作者 [wen125dukhvuidh](https://github.com/wen125dukhvuidh)

[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
[![Salt Player](https://img.shields.io/badge/Salt%20Player-1.19.x-brightgreen.svg)](https://saltplayer.com)
[![Release](https://img.shields.io/badge/release-v1.1.0-orange.svg)](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases)
[![Tests](https://img.shields.io/badge/tests-108%20passed-success.svg)](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced)

[下載安裝](#安裝) · [設定說明](#設定說明) · [建置](#建置) · [常見問題](#常見問題)

<img src="docs/banner-v1.1.0.png" width="100%" alt="工作列歌詞 · 增強版">

</div>

---

歌詞直接繪製進工作列的空白區域：逐像素透明分層視窗、自動避開圖示與系統匣、顯示/隱藏淡入淡出——**全部在播放器行程內完成，不依賴任何外部程式**。本專案在社群原作基礎上持續增強，修復多個實際問題並優化效能與資源佔用。

## 功能特性

**歌詞與動畫**
- 逐字歌詞支援：修復了原版逐字歌詞會把時間戳一起顯示的 bug，支援真正的逐字渲染——歌詞自帶字級時間直接渲染；沒有字級資料時依字數與字權重合成，90ms 平滑追趕
- 切換動畫更加流暢：歌詞換行捲動、顯示/隱藏淡入淡出、封面換圖交叉淡化，動畫曲線逐項對齊原版
- **長音強調**（AMLL 風格）：長音字呼吸式**微放大 + 輝光 + 上浮**；**已唱 / 未唱對比度加強**，掃到哪一目了然
- **Apple Music 式動效**：已唱歌詞輕微上浮；背景膠囊**隨歌詞長度收縮**
- **莫奈取色**：歌詞與頻譜可跟隨封面派生色（封面莫奈 / 漸層莫奈）

**歌詞與封面來源**
- 內嵌標籤歌詞（FLAC / MP3 / MP4）→ 同目錄 `.lrc` → 播放器逐行回呼累加，三級兜底
- GBK 編碼歌詞相容（宿主 JVM 缺少 GBK 字元集，外掛自帶對應表）
- 內嵌封面擷取：多級降採樣 + 輕銳化、圓角處理、非同步解碼不卡換歌

**個人化**
- 七組設定：通用（位置與行為）/ 顯示（尺寸）/ 排版（字體）/ 外觀（背景與顏色）/ 封面 / 視覺化 / 副螢幕，共 **68 項**，逐項帶說明（滑桿均配有精確數值輸入框）
- 每個數值滑桿旁可直接輸入精確數值；一鍵重設所有設定
- 文字顏色跟隨系統明暗主題，或自訂；字型、粗體、筆畫補償可調

**副螢幕與多顯示器(beta)**
- 副螢幕工作列顯示開關；顯示位置可跟隨主螢幕或獨立設定（左/中/右）
- 副螢幕獨立水平/垂直微調，多螢幕各得其所

**語言**
- 简体中文 / 繁體中文 / English / 跟隨系統，提示、狀態與「無歌詞」提示全部跟隨

**音訊視覺化小工具**
- **即時音訊頻譜**：WASAPI 迴環真實擷取（自研 .NET 小助手），4 根迷你頻譜條嵌入工作列歌詞視窗（樣式與幾何完全參考靈動詞島），可放置在**封面與歌詞中間 / 最左端 / 最右端**
- 靈敏度與大小可調，配色支援跟隨主題 / 漸層 / **封面取色** / 自訂，柱子自帶輝光

**修復與優化**
- 修復顯示器更新率偵測失效（動畫幀率真正跟隨螢幕更新率）
- 修復固定寬度被工作列空白區鉗制（現在最多可鋪滿整條工作列）
- 修復歌詞時間戳殘留；多窗格快取共用、逐幀零結構體配置，佔用更低

## 安裝

**方式一 · Steam 創意工坊（推薦）**
在 [Steam 創意工坊](https://steamcommunity.com/sharedfiles/filedetails/?id=3847201260) 訂閱此外掛 → 播放器 **創意工坊 → 模組管理**（创意工坊 → 模组管理）啟用。

**方式二 · 本機匯入**
從 [Releases](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases) 下載 `.spmod` → 播放器 **設定 → 創意工坊 → 模組管理 → 匯入模組**（设置 → 创意工坊 → 模组管理 → 导入模组）→ 啟用。

> 首次啟用需**重新啟動播放器**，並依提示授予 `library-read`（曲庫讀取）權限，用於首曲封面與內嵌歌詞。
>
> ⚠️ 同一外掛不要同時「本機匯入 + Steam 訂閱」：播放器會判定來源衝突並停用兩者。

## 設定說明

| 群組 | 主要選項 |
| --- | --- |
| 一般 | **語言**、顯示位置、無播放時隱藏、無歌詞提示、水平/垂直微調 |
| 副螢幕 | 副螢幕工作列顯示開關、顯示位置（跟隨主螢幕或自訂）、獨立微調 |
| 視覺化 | 頻譜條開關、放置位置（封面與歌詞中間/最左端/最右端）、靈敏度、大小、配色（含封面取色） |
| 顯示 | 寬度佔比、固定寬度、整體縮放、第二行（翻譯/下一句/自動） |
| 排版 | 字型、字級、粗體、筆畫粗細補償、文字對齊、逐字掃描、歌詞偏移 |
| 外觀 | 文字顏色（跟隨系統/淺/深/自訂）、背景、邊框、陰影、圓角 |
| 封面 | 顯示開關、大小、間距、圓角、位置 |

- 所有滑桿均可**直接輸入精確數值**，自動進位取整並限制在有效範圍內
- 「重設所有設定」一鍵寫回全部預設值（立即生效、不可復原）
- 修改立即生效；設定頁顯示的舊值關閉重開即可刷新（宿主限制）

## 語言支援

外掛介面文字支援 **简体中文 / 繁體中文 / English**，可在「一般 → 語言」切換或跟隨系統（zh-TW/HK/MO 自動為繁體）。

> 注：設定介面本身的條目文字由播放器渲染（宿主 schema 無本地化欄位），不隨此設定切換。

## 建置

```powershell
# 需要 JDK 25 或更新版本
$env:JAVA_HOME = "你的JDK路徑"
.\gradlew.bat plugin    # 產出 build/libs/plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-<版本>.spmod
.\gradlew.bat test      # 單元測試（108 個用例）
```

封裝由官方 `com.xuncorp.spw.workshop` Gradle 外掛完成；首次建置走騰訊雲/阿里雲鏡像。

```
src/             外掛原始碼（kotlin/java）與單元測試
docs/DESIGN.md   設計方案與實測資料（渲染規範、標定記錄）
```

歡迎提 [Issue / PR](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/issues)。

## 常見問題

**改了設定沒生效？** 效果在 250ms 內生效；設定頁顯示舊值是宿主不自動刷新，關閉重開即可。

**工作列上看不見歌詞？** 檢查：模組已啟用、權限已授予、曲目有歌詞、工作列空白區 ≥140px。點「顯示當前狀態」可看診斷資訊。

**純音樂顯示「無歌詞」？** 正常行為，可在「一般」關閉提示。

## 已知限制

- 只處理**螢幕底部**的工作列（頂部/側邊未支援）；副螢幕工作列已支援
- 逐字高亮在無字級時間時為合成效果，快節奏段落略有偏差
- 拖動進度條修改時會顯示浮點數，這是宿主程式限制，退出設定頁再重新進入即正常顯示保留一位小數的值
- 頻譜為**真實擷取**（WASAPI 迴環，首次使用自動編譯 .NET 小助手），需要 .NET Framework 4（Win10/11 自帶）；不可用時自動回落模擬律動

## 授權與致謝

本專案採用 **MIT** 授權（見 [LICENSE](LICENSE)），第三方版權說明見 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。更新記錄見 [RELEASE-NOTES.md](RELEASE-NOTES.md)。

- 基於社群原作 [wen125dukhvuidh/spw-taskbar-lyrics](https://github.com/wen125dukhvuidh/spw-taskbar-lyrics)（MIT）修改，特此致謝原作者
- 工作列嵌入方案、設定體系與歌詞視覺參數參考/復刻自 [ANYNC/TaskbarLyrics](https://github.com/ANYNC/TaskbarLyrics)（MIT）
- 頻譜樣式、逐字動效與長音強調的設計思路參考 [GaBoron/SPW-island（靈動詞島）](https://github.com/GaBoron/SPW-island)（GPL-3.0）與 [AMLL / applemusic-like-lyrics](https://github.com/Steve-xmh/applemusic-like-lyrics)——僅作風格與演算法思路參考，程式碼均為獨立實現
- 莫奈取色思路參考 Material You 動態配色（Google）
- 感謝 [Salt Player](https://saltplayer.com) 與 [SPW Workshop API](https://github.com/Moriafly/spw-workshop-api)（Xuncorp / Moriafly）

使用本專案時請保留上述版權聲明與授權文本。