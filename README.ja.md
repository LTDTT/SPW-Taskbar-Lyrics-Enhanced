**[简体中文](README.md)** | [繁體中文](README.zh-TW.md) | [English](README.en.md) | **日本語**

<div align="center">

# タスクバー歌詞 · 拡張版

**Windows のタスクバーに歌詞を表示する Salt Player for Windows プラグイン**

ワード単位の歌詞 · 埋め込み歌詞とカバー · 滑らかな切替アニメーション · 副画面対応（ベータ）· 完全無料・オープンソース

コミュニティ製の [wen125dukhvuidh/spw-taskbar-lyrics](https://github.com/wen125dukhvuidh/spw-taskbar-lyrics)（MIT）をベースに改良

原作者 [wen125dukhvuidh](https://github.com/wen125dukhvuidh) に感謝します

[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
[![Salt Player](https://img.shields.io/badge/Salt%20Player-1.19.x-brightgreen.svg)](https://saltplayer.com)
[![Release](https://img.shields.io/badge/release-v1.0.0-orange.svg)](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases)
[![Tests](https://img.shields.io/badge/tests-108%20passed-success.svg)](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced)

[インストール](#インストール) · [設定](#設定) · [ビルド](#ビルド) · [FAQ](#faq)

<img src="docs/banner.png" width="100%" alt="タスクバー歌詞 拡張版">

</div>

---

歌詞はタスクバーの空きスペースに直接描画されます：ピクセル単位の透過レイヤーウィンドウ、アイコンとトレイの自動回避、表示/非表示のフェード——**すべてプレーヤープロセス内で完結し、外部プログラムは不要です**。コミュニティ製の原作をベースに、実用上のバグ修正とパフォーマンス改善を継続しています。

## 機能

**歌詞とアニメーション**
- ワード単位の歌詞表示：原作でタイムスタンプまで表示されてしまうバグを修正し、真のワード単位レンダリングに対応——歌詞に単位時間があればそのまま描画、なければ文字数と文字種から推定し、90ms で滑らかに追従
- より滑らかな切替アニメーション：行スクロール、フェードイン/アウト、カバーのクロスフェード。イージング曲線は原作に項目ごとに準拠

**歌詞とカバーの取得元**
- 埋め込みタグ歌詞（FLAC / MP3 / MP4）→ 同一ディレクトリの `.lrc` → プレーヤーの行コールバック累積、3 段フォールバック
- GBK コードページの歌詞に対応（ホスト JVM に GBK 文字セットが無いため、プラグインが自前で対応表を同梱）
- 埋め込みカバー抽出：多段ダウンサンプリング + 軽いシャープニング、角丸ベイク、非同期デコードで曲切替もブロックしない

**カスタマイズ**
- 6 つの設定グループ：一般 / 副画面 / 表示 / タイポグラフィ / 外観 / カバー、計 **56 項目**（17 個のスライダーすべてに正確な数値入力欄付き）
- すべてのスライダーで正確な数値を直接入力可能。全設定をワンクリックでリセット
- 文字色はシステムのライト/ダークに追従またはカスタム。フォント、太字、ストローク補償を調整可能

**副画面・マルチモニター（ベータ）**
- 副画面タスクバーへの表示オン/オフ、位置はメイン画面に追従または独立設定（左/中央/右）
- 副画面ごとの水平/垂直微調整

**言語**
- 簡体字中国語 / 繁体字中国語 / 英語 / システムに追従。トースト、ステータス、「歌詞なし」ヒントすべて対応

**修正と最適化**
- ディスプレイのリフレッシュレート検出の不具合を修正（アニメーションのフレームレートが実際に画面の更新率に追従）
- 固定幅がタスクバーの空きスペースに制限される問題を修正（最大でタスクバー全体に展開可能）
- 歌詞タイムスタンプの残留を修正。ペイン間キャッシュ共有、毎フレームの構造体確保ゼロでメモリ/CPU 使用を削減

## インストール

**方法 1 · Steam Workshop（推奨）**
[Steam Workshop](https://steamcommunity.com/sharedfiles/filedetails/?id=3847201260) で購読し、プレーヤーの **Workshop → Mod Manager**（创意工坊 → 模组管理）で有効化。

**方法 2 · ローカルインポート**
[Releases](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/releases) から `.spmod` をダウンロード → プレーヤーの **設定 → Workshop → Mod Manager → モジュールのインポート**（设置 → 创意工坊 → 模组管理 → 导入模组）→ 有効化。

> 初回の有効化時は**プレーヤーの再起動**が必要です。案内に従って `library-read`（ライブラリ読み取り）権限を付与してください（先頭曲のカバーと埋め込み歌詞に使用）。
>
> ⚠️ 「ローカルインポート」と「Steam 購読」を同時に使用しないでください：ソース競合と判定され、両方が無効化されます。

## 設定

| グループ | 主なオプション |
| --- | --- |
| 一般 | **言語**、表示位置、再生なしで非表示、歌詞なしヒント、水平/垂直微調整 |
| 副画面 | 副画面タスクバー表示、位置（メインに追従/カスタム）、独立微調整 |
| 表示 | 幅の割合、固定幅、全体スケール、2 行目（翻訳/次/自動） |
| タイポグラフィ | フォント、サイズ、太字、ストローク補償、テキスト配置、単語スキャン、歌詞オフセット |
| 外観 | 文字色（システム/明/暗/カスタム）、背景、枠線、影、角丸 |
| カバー | 表示、サイズ、間隔、角丸、位置 |

- すべてのスライダーで**正確な数値を直接入力**でき、自動で丸めて有効範囲に制限
- 「全設定をリセット」で全項目を既定値に戻す（即時反映、元に戻せません）
- 変更は即時反映。設定ページの表示値は閉じて開き直すまで古いままです（ホスト側の制限）

## 言語サポート

プラグイン自体の UI テキストは **簡体字中国語 / 繁体字中国語 / 英語** に対応。「一般 → 言語」で切替、またはシステムに追従（zh-TW/HK/MO は自動的に繁体字）。

> 注：設定ページ自体の項目名はプレーヤーが描画します（ホストのスキーマにローカライズ項目が無いため）。この設定では切り替わりません。

## ビルド

```powershell
# JDK 25 以降が必要
$env:JAVA_HOME = "JDK のパス"
.\gradlew.bat plugin    # build/libs/plugin-io.github.hiki.spw-taskbar-lyrics-enhanced-<version>.spmod を生成
.\gradlew.bat test      # ユニットテスト（108 件）
```

パッケージングは公式の `com.xuncorp.spw.workshop` Gradle プラグインが実行。初回ビルドは Tencent / Aliyun ミラーから依存関係を取得します。

```
src/             プラグインのソース（kotlin/java）とユニットテスト
docs/DESIGN.md   設計資料と実測データ
```

Issue / PR を歓迎します：[Issue / PR](https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced/issues)。

## よくある質問

**設定が反映されない？** 効果は 250ms 以内に反映されます。設定ページが古い値を表示するのはホストが自動更新しないためで、閉じて開き直せば更新されます。

**タスクバーに歌詞が出ない？** 確認事項：モジュールが有効、権限が付与済み、トラックに歌詞がある、タスクバーの空き幅が 140px 以上。「現在の状態を表示」で診断情報が見られます。

**インストゥルメントに「歌詞なし」と表示される？** 正常な動作です。「一般」でヒントを無効化できます。

## 既知の制限

- **画面下部**のタスクバーのみ対応（上部/左右は未対応）。副画面タスクバーは対応済み
- 単位時間の無い歌詞のワードハイライトは推定値のため、速いテンポではずれることがあります
- スライダーをドラッグすると浮動小数点が表示されますが、これはホスト側の制限です。設定ページを閉じて開き直すと小数 1 桁で表示されます

## ライセンスとクレジット

本プロジェクトは **MIT** ライセンスです（[LICENSE](LICENSE)）。サードパーティの権利表記は [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)、変更履歴は [RELEASE-NOTES.md](RELEASE-NOTES.md) を参照してください。

- コミュニティ製の [wen125dukhvuidh/spw-taskbar-lyrics](https://github.com/wen125dukhvuidh/spw-taskbar-lyrics)（MIT）をベースに改良。原作者に感謝
- タスクバー埋め込み方式、設定体系、歌詞の視覚パラメータは [ANYNC/TaskbarLyrics](https://github.com/ANYNC/TaskbarLyrics)（MIT）を参考 / 再現
- [Salt Player](https://saltplayer.com) と [SPW Workshop API](https://github.com/Moriafly/spw-workshop-api)（Xuncorp / Moriafly）に感謝

本プロジェクトを利用する際は、上記の著作権表記とライセンス文を保持してください。