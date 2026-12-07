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

## MiSans / MiSans VF（内置默认字体）

- 项目：https://hyperos.mi.com/font
- 版权：MiSans 字体由小米科技有限责任公司（Xiaomi）提供并保留所有权利。
- 用途：本插件**嵌入式使用** MiSans VF 作为默认显示字体
  （`src/main/resources/fonts/MiSansVF.ttf`，字体文件未做任何修改）。
- 许可：根据《MiSans 字体知识产权许可协议》与官方 FAQ，MiSans 可免费商用并允许
  **嵌入式使用**，需在软件中特别注明使用了 MiSans 字体；不得单独再分发或改编字体文件。
  本插件在此注明：**本软件使用了 MiSans 字体**。
- 说明：插件的排版参数按 MiSans VF 调校，自定义字体的观感不保证与默认字体一致。
- 官方 FAQ 原文：「是否可以用作嵌入式字体？可以。但您应在软件中特别注明使用了 MiSans 字体。」

## JNA

- 项目：https://github.com/java-native-access/jna
- 版本：5.15.0
- 用途：通过 JNA 调用 Windows `user32` / `gdi32` 等原生接口。
- 许可证：Apache License 2.0 或 LGPL 2.1+（双许可）。
- 发行包内的 `lib/jna-5.15.0-win.jar` 保留了 `META-INF/LICENSE`；完整许可文本见该文件或上述项目主页。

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
