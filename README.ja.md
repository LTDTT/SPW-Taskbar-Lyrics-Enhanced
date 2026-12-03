<div align="center">

# タスクバー歌詞 · 拡張版

![タスクバー歌詞 拡張版](docs/banner-v1.1.0.png)

**Salt Player の歌詞を Windows のタスクバーに——ワード単位の歌詞、リアルタイム音声スペクトラム、Apple Music 風モーション。**

[![Release](https://img.shields.io/github/v/release/LTDTT/SPW-Taskbar-Lyrics-Enhanced?include_prereleases&label=Release)](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases)
[![CI](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/actions/workflows/build.yml/badge.svg)](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/actions/workflows/build.yml)
![JDK](https://img.shields.io/badge/JDK-25%2B-orange)
![Windows](https://img.shields.io/badge/Windows-10%2F11%20x64-blue)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

[概要](#-概要) · [機能](#-機能) · [インストール](#-インストール) · [設定](#-設定) · [アーキテクチャ](#-アーキテクチャ) · [開発](#-開発) · [トラブルシューティング](#-トラブルシューティング) · [FAQ](#-faq)

</div>

---

## 📌 概要

本モッドは [Salt Player for Windows](https://saltplayer.com) の**ワークショップモッド（Spmod）**で、
再生中楽曲の歌詞を Windows タスクバーの空き領域（スタートボタンとシステムトレイの間）に描画します。

設計方針：**見やすく、美しく、邪魔しない**——歌詞は文字単位で正確に、スペクトラムは実音に反応、
すべて設定可能、完全ローカル・ネットワーク通信ゼロ。

| 観点 | 内容 |
|---|---|
| 歌詞描画 | 単語タイムスタンプレンダリング、AMLL 風ロングノート強調、歌唱/未歌唱 2 色、2 行（翻訳/次行） |
| 音声可視化 | WASAPI ループバック取得 + 2048 点 FFT、1〜9 本、ピークキャップ / グロー / グラデ切替可 |
| カラー | モネ抽出（カバーモネ / グラデーションモネ）、アルバムカバーから派生 |
| マルチディスプレイ | 副画面タスクバー独立表示（ベータ）、ホットプラグ対応 |
| 多言語 | 簡体字 / 繁体字 / English / 日本語 / システム |
| プライバシー | 完全ローカル、ネットワーク通信ゼロ（[セキュリティと権限](#-セキュリティと権限)参照） |

---

## ✨ 機能

### 📖 ワード単位の歌詞
- **単語タイムスタンプレンダリング**：埋め込み単語タグ（Enhanced / YRC / LRC 拡張）を解析し、文字単位でハイライト（ズレなし）
- **ロングノート強調（AMLL 風）**：伸ばしの文字が拡大 + グロー + 明るさアップ。同高描画 + 厳密なクリッピングでゴーストなし
- **2 行表示**：翻訳や次行を同時表示、行間調整可（自動 / 1 行 / 2 行 / 非表示）
- **スキャンモーション**：歌唱済み歌詞がわずかに浮上、背景ピルが歌詞の長さに合わせて伸縮（約 120ms のスムーズ遷移）
- **3 段歌詞ソース**：埋め込みタグ（FLAC / MP3 / MP4）→ 同じフォルダの `.lrc` → プレーヤーの行コールバック（自動フォールバック）、GBK 対応

### 📊 リアルタイム音声スペクトラム
- **実スペクトラム解析**：WASAPI ループバック取得 + 2048 点 Hann 窓 FFT（Parseval 正規化）、40Hz–16kHz の 9 本の対数バンド
- **レベルマッピング**：非対称 AGC（立ち上がり 250ms / 立ち下がり 4s）+ ソフトショルダー圧縮（`1−e^(−rel^1.2)`）——瞬発力がありつつ張り付きすぎない
- **表示バリスティクス**：非対称指数平滑（上昇 28/s、下降 9/s、VU メーター風）；ピークキャップは重力で落下（0.45/s）
- **プロセスレベルのループバック**（Windows 11）：プレーヤーの音声のみ取得——通知音や動画再生でバーが乱れない
- **3 段フォールバック**：プロセスループバック → グローバルループバック → シミュレート動作、真っ黒にならない
- **可変バー数**：1〜9 本（9 対数バンドをスマート集約）、ピークキャップ / グロー / グラデは独立スイッチ

### 🎨 モネカラーとモーション
- **カバー抽出**：歌詞とスペクトラムの色をアルバムごとに派生（カバーモネ / グラデーションモネ）、曲切替でクロスフェード
- **5 つの配色**：テーマ（既定）/ 白→紫グラデ / カバー / モネ / カスタム
- **モーションシステム**：入場/退場/切替の 3 態アニメ、時間とイージング曲線を調整可能

### 🖥️ マルチディスプレイ（ベータ）
- 外部ディスプレイのタスクバーにも歌詞を表示。スイッチ・位置・微調整は独立して保存
- ホットプラグ自動認識、プレーヤーのあるディスプレイに追従

### 🧩 設定体系
- **7 グループ 68 項目以上**、すべて説明付き。スライダーの横に正確な数値を直接入力可能
- **設定検索ウィンドウ**：キーワードで即時絞り込み
- 即時反映：配色・レイアウト・モーションの変更に再起動は不要

---

## 📦 インストール

### 方法 1：Steam ワークショップ（推奨）
1. [タスクバー歌詞 · 拡張版](https://steamcommunity.com/sharedfiles/filedetails/?id=3816965315) を購読
2. Salt Player を起動 → **Workshop → Mod Manager** → 本モッドを有効化

### 方法 2：手動インポート
1. [Releases](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases) から
   `plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-x.y.z.spmod` をダウンロード
2. Salt Player → 設定 → Workshop → Mod Manager → **インポート** → `.spmod` を選択 → 有効化

> ⚠️ **初回有効化後は Salt Player の再起動が必要です。**再起動後に「ライブラリ読み取り」権限を要求します
> （先頭曲のカバーと埋め込み歌詞の読み取り用）。ローカルインポート版との同時有効化は不可です。

---

## 🚀 使い方

1. モッドを有効化して楽曲を再生すると、歌詞がタスクバーに表示されます
2. 設定入口：**設定 → Workshop → タスクバー歌詞 · 拡張版**（検索対応）
3. 曲切替 / 一時停止 / シークに即時反応、アルバムカバーは自動更新

---

## ⚙️ 設定

### 設定の全体像

| グループ | ファイル | 内容 |
|---|---|---|
| 一般（位置と動作） | `general.json` | 言語 / 表示位置 / 停止時に隠す / 歌詞なしの表示 / 微調整 |
| 表示（サイズ） | `display.json` | 幅の割合 / 固定幅 / 全体スケール / 2 行目 / **フレームレート** / **低性能モード** |
| 組版（フォント） | `typography.json` | フォント / サイズ / 太字 / ガンマ / 整列 / 単語スキャン / 歌詞オフセット / 適応タイミング |
| 外観（背景と色） | `appearance.json` | 配色 / 背景の表示・不透明度・色 / 背景サイズ・角丸・枠線 / 文字の影 / 背景の縮小 |
| カバー | `cover.json` | 表示 / サイズ / 間隔 / 角丸 / 位置 |
| 可視化（スペクトラム） | `viz.json` | 表示 / リアルタイム音声 / 本数 / ピークキャップ / グロー / 感度 / サイズ / 位置 / 配色 |
| サブディスプレイ | `secondary.json` | 表示 / 位置 / 微調整 |

### 主な設定

| キー | 意味 | 既定値 |
|---|---|---|
| `general.anchor` | 表示位置：`left` / `center` / `right` | center |
| `general.autoHideWhenNoPlayback` | 再生していないときは隠す | オン |
| `display.widthPercent` | タスクバーの空き領域に対する幅（%） | 100 |
| `display.secondLine` | 2 行目：`none` / `next` / `translation` / `auto` | auto |
| `display.frameRate` | アニメーションのフレームレート：`auto` / `30` / `60` / `120` | auto |
| `display.lowPerformance` | 低性能モード（30fps 上限・クロスフェードなし） | オフ |
| `typography.fontSize` | フォントサイズ（96 DPI 基準の論理ピクセル） | 14 |
| `typography.textGammaPercent` | ストロークのガンマ補正（100 = なし） | 130 |
| `typography.wordScanning` | 単語単位のスキャン演出 | オン |
| `appearance.foregroundMode` | 配色：`system` / `dark` / `light` / `custom` / `monet` / `monet-gradient` | system |
| `cover.size` | カバーのサイズ（ボックスの高さに対する %） | 80 |
| `viz.bars` | スペクトラムの本数（1–9） | 4 |

> 全 **50 項目**（75 個のコントロール）は「設定」画面にあります。**設定検索**でキーワードから直接たどれます。

---

## 🏗️ アーキテクチャ

### モジュール責務

| パッケージ | 責務 |
|---|---|
| `PluginRuntime` | ライフサイクル、ディスプレイごとの描画スレッド、進行/単語/モーション/スペクトラム状態機、IPC |
| `config` | 68 項目以上の設定の読み取り・検証・永続化 |
| `cover` | 画像ロード、サムネイル、カバーキャッシュ（3 態無効化） |
| `lyrics` | 再生状態機、行/単語解析、3 段歌詞ソース、歌詞ストア |
| `render` | レイアウト / 計測 / 描画 / フレーム推送、モーション、スペクトラム、モネ、Win32 |
| `secondary` | 副画面タスクバーのレイアウトと永続化（ベータ） |

### 描画パイプライン

```
PluginRuntime（ディスプレイごとに描画スレッド、更新率追従 60–120fps）
   │  行セレクタ + 遷移/単語/ロングノート/スペクトラム状態機
   │  テキスト計測（FontMetricsTextMeasurer、行キャッシュ + LRU 幅キャッシュ）
   ▼
TaskbarPainter（オフスクリーン合成：歌唱マスク / 背景ピル / スペクトラム / カバー）
   │  BufferedImage マスクキャッシュ（サイズ/状態変化時のみ再構築；静かな区間は単色）
   ▼
LayeredPaneLayer（D3D レイヤードウィンドウ零コピー推送、明度回避、
                  Win+P / ホットプラグ / 背景色変化で自動再構築）
```

### スペクトラム取得チェーンとプロトコル

```
spectrum-helper.exe（.NET Framework 4 ヘルパー、MIT、同梱・実行時コンパイル）
  ① プロセスループバック（Win11+）：プレーヤーの音声のみ
  ② グローバルループバック（全 Windows）：システムミックス
  ③ シミュレート動作（取得不可時）：内蔵サイン波
   │
   │  stdout プロトコル：
   │    "READY"                    準備完了
   │    "0.12,0.45,0.31,..."       2048 サンプルごとに 1 行、9 対数バンド電平（0..1）
   │    "0,0,0,0"                  無音 150ms 超でリセット
   ▼
RealSpectrumSource（9 スロットバッファ + VU バリスティクス平滑）
   ▼
VizLevels（9 バンドを対数スライス集約して N 本に）
   ▼
VizBars（グラデバー + ピークキャップ + 任意グロー）
```

### スレッドとライフサイクル
- **描画スレッド**：ディスプレイごとに 1 本（メインスレッドはプラグイン通信と設定イベントを担当）
- **取得プロセス**：`spectrum-helper.exe` はプラグインと同時に開始/停止、ホスト終了やパイプ切断で自動収束
- **状態機**：進行・単語・遷移・スペクトラムは独立して非ブロッキング；設定変更は単一キューで即時反映

---

## 🔧 開発

### 環境
| 依存 | バージョン |
|---|---|
| JDK | **25+**（Temurin） |
| Gradle | 9.8.0（Wrapper 同梱） |
| OS | Windows 10 / 11 x64 |

### ビルドとテスト

```powershell
# ビルド（ユニットテスト込み）
.\gradlew.bat test plugin

# テストのみ
.\gradlew.bat test

# 成果物
build\libs\plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-x.y.z.spmod
```

- **207 項目のテスト**：歌詞解析（LRC / YRC / 対訳ペアリング / BOM と寛容なデコード）、コンテナ解析（mp3·flac·m4a·ogg·opus·ape·wv·aiff·dsf·wav）、レイアウト計測、
  キャッシュ 3 態、トーンマッピング、スペクトラム集約、設定往復と**設定コントラクト**、副画面永続化、**レンダリング構造の不変条件**など
- GitHub Actions が push / PR のたびに自動ビルド・パッケージ

### リリースフローとバージョニング
1. コード変更 + テスト → `test plugin` 全緑
2. **バージョン番号を更新**（`build.gradle.kts` の `version`、パッケージごとに必ず更新）
3. `RELEASE-NOTES.md` を更新
4. プッシュ → GitHub Release（`.spmod` 添付）→ Steam ワークショップ同期

バージョン `x.y.z`：`y` が機能、`z` が修正。Salt Player の `1.19.x` 系に追従。

---

## 🔒 セキュリティと権限

- **権限サンドボックス**：`library-read` のみ（設定はホストが書き込む）
- **ネットワークなし**：通信権限を要求せず、通信ゼロ；`spectrum-helper.cs` はローカル音声とファイルのみ読み取り
- **プロセス境界**：スペクトラムヘルパーは独立プロセス、ホスト終了で自動終了、タスクマネージャから個別に終了可能
- **データ**：解析と描画はすべてローカル——収集もアップロードも一切なし

---

## 📊 パフォーマンス

- 描画はディスプレイ更新率追従（60–120fps）、D3D レイヤードウィンドウ零コピー推送
- テキスト計測の行キャッシュ、幅 LRU、マスクキャッシュ——サイズ/状態変化時のみ再構築
- 静かな区間の短いバーは単色ファストパス、バンド集約はゼロコピー
- スペクトラムヘルパーの CPU 使用率 <1%（i5 級・44.1kHz 実測）

---

## 🧯 トラブルシューティング

| 症状 | 原因 | 対処 |
|---|---|---|
| 歌詞が出ない | 権限未許可 / 歌詞ソースなし | 再起動して「ライブラリ読み取り」を許可；埋め込み歌詞か `.lrc` を確認 |
| スペクトラムが動かない /「シミュレート動作」表示 | .NET4 なし / 取得ブロック | システム更新（.NET4 同梱）；ヘルパーを許可 or シミュレート動作へ |
| タスクバーが中央に寄る | 水平マージン不足 | 「水平マージン」を広げて中央を維持 |
| 他の歌詞プラグインと競合 | タスクバーの奪い合い | 1 つだけ有効化 |
| 単語タイミングが合わない | 単語タイムスタンプなし | 単語タグ付き歌詞か、通常の行モードを使用 |
| 副画面に出ない | ベータ制限 | 副画面スイッチとプレーヤーの画面を確認 |

---

## ❓ FAQ

**Q：対応システムは？**
Windows 10 / 11 x64、Salt Player for Windows 1.19.x が必要です。

**Q：リアルタイム可視化の初回だけ数秒かかる？**
内蔵 C# コンパイラでヘルパーを一回だけ生成します（約 1〜3 秒）、以降は再利用。

**Q：データは収集されますか？**
されません。通信ゼロ・アップロードゼロ。[セキュリティと権限](#-セキュリティと権限)参照。

---

## 🤝 コントリビューション

1. Fork → ブランチ（`feat/xxx` または `fix/xxx`）→ PR
2. PR 前に `.\gradlew.bat test plugin` を全緑にし、テストを追加/更新
3. 報告には：Salt Player バージョン、Windows バージョン、再現手順、期待動作
4. 新設定項目には：既定値、説明文（4 言語）、テスト

---

## 📄 ライセンス

**MIT** ライセンス（[LICENSE](LICENSE)）。
サードパーティの版権と声明は [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)、
更新履歴は [RELEASE-NOTES.md](RELEASE-NOTES.md)。

---

## 🙏 クレジット

- コミュニティ原作 [wen125dukhvuidh/spw-taskbar-lyrics](https://github.com/wen125dukhvuidh/spw-taskbar-lyrics)（MIT）をベースに改修、原作者に感謝
- タスクバー埋め込み方式、設定体系、歌詞視覚パラメータは [ANYNC/TaskbarLyrics](https://github.com/ANYNC/TaskbarLyrics)（MIT）を参考/再現
- スペクトラム様式、単語モーション、ロングノート強調の設計参考：[GaBoron/SPW-island](https://github.com/GaBoron/SPW-island)（GPL-3.0）と [AMLL / applemusic-like-lyrics](https://github.com/Steve-xmh/applemusic-like-lyrics)——スタイルとアルゴリズムの参考のみ、コードは独立実装
- スペクトラムバーの質感レシピ（ピークキャップ / グラデ / 可変バー数）は [karlstav/cava](https://github.com/karlstav/cava)（MIT）を参考
- モネ抽出の発想は Material You ダイナミックカラー（Google）を参考
- [Salt Player](https://saltplayer.com) と [SPW Workshop API](https://github.com/Moriafly/spw-workshop-api)（Xuncorp / Moriafly）に感謝