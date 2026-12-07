# 第三方声明 / Third-Party Notices

本插件在设计与实现上参考了以下项目。其版权与许可声明随本项目一同分发。

## wen125dukhvuidh/spw-taskbar-lyrics（本项目的原始基础）

- 项目：https://github.com/wen125dukhvuidh/spw-taskbar-lyrics
- 用途：本项目是该项目的修改版（fork / derivative），在其代码基础上增改。
- 许可证：MIT

```
MIT License

Copyright (c) 2025 wen125dukhvuidh

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```
## TaskbarLyrics

- 项目：https://github.com/ANYNC/TaskbarLyrics
- 用途：任务栏嵌入方案、设置体系、歌词版式与视觉参数（透明度、动画时长、曲线等）参考/复刻自该项目。
- 许可证：MIT

```
MIT License

Copyright (c) 2026 anync

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## JNA

- 项目：https://github.com/java-native-access/jna
- 版本：5.15.0
- 用途：通过 JNA 调用 Windows `user32` / `gdi32` 等原生接口。
- 许可证：Apache License 2.0 或 LGPL 2.1+（双许可）。
- 发行包内的 `lib/jna-5.15.0-win.jar` 保留了 `META-INF/LICENSE`；完整许可文本见该文件或上述项目主页。

## JMdict（内置日语读音表）

- 项目：https://www.edrdg.org/jmdict/j_jmdict.html
- 用途：`src/main/resources/romaji/readings.tsv.gz` 由 `tools/build_readings.py`
  从 JMdict 生成，仅保留「含汉字的词条 → 假名读音」，用于歌词的罗马音注音。
- 许可证：**CC BY-SA 4.0**（https://creativecommons.org/licenses/by-sa/4.0/）
- 署名：JMdict 由 Electronic Dictionary Research and Development Group（EDRDG）维护，
  数据来自 JMdict 项目及其贡献者。
- 说明：该读音表是 JMdict 的衍生数据，按 CC BY-SA 4.0 单独分发；
  本项目其余代码仍为 MIT。修改或再分发该数据文件时请保留本声明与同协议。

## Salt Player for Windows Workshop API

- 项目：https://github.com/Moriafly/spw-workshop-api
- 用途：插件宿主 API（`com.xuncorp.spw.workshop.api`），由播放器在运行时提供，不随插件分发。
- 许可证：以宿主项目声明为准。

## 设计参考致谢（不含代码复制）

以下项目仅作为**风格、动效与算法思路**的参考，本项目的相关代码均为独立实现，
未复制其源码；在此一并致谢：

- **GaBoron/SPW-island（灵动词岛）**（GPL-3.0）— 频谱条样式与几何、封面取色策略、
  外部采集进程架构的思路参考。<https://github.com/GaBoron/SPW-island>
- **AMLL / applemusic-like-lyrics**（AGPL-3.0，Steve-xmh 等贡献者）— Apple Music 式
  逐字动效（上浮、长音强调）的曲线设计参考。<https://github.com/Steve-xmh/applemusic-like-lyrics>
- **Material You 动态配色**（Google）— 封面「莫奈取色」的色相派生思路参考。

上述项目的许可证（GPL-3.0 / AGPL-3.0）适用于其自身代码；本项目整体仍以 MIT 许可证发布。
