# 参与开发

这是一个 Salt Player for Windows 的插件，Kotlin + 少量 Java（Win32/JNA 那一层）。
下面是最少要知道的内容；渲染相关的细节在 [docs/TESTING.md](docs/TESTING.md)。

## 环境

- Windows 10 / 11
- JDK 25+（字节码目标是 25）
- Gradle 用仓库自带的 wrapper，不需要单独装

## 构建与测试

```powershell
.\gradlew.bat test     # 单元测试 + 渲染结构不变量 + 配置契约 + 文档一致性
.\gradlew.bat plugin   # 打包，产物在 build\libs\*.spmod
```

改渲染的话，本地还可以跑像素基线（依赖本机字体，CI 上会跳过）：

```powershell
.\gradlew.bat test --tests "*RenderGoldenTest*" -Pgolden.update=true
```

## 提交前

- `.\gradlew.bat test` 全绿。**不要**为了让测试过而改测试里的期望值，除非你确认是测试写错了。
- 只在发版时改 `build.gradle.kts` 的 `version`，并在 `docs/CHANGELOG.md` 顶部加一条。
- 新增配置项要同步三处：`preference_config.json`、`PluginSettings` 的读取与重置表、
  如果是数值就登记进 `NUMERIC_KEYS`（`PreferenceConfigContractTest` 会检查这些）。
- 改了行为就改文档；README 里提到的配置键、测试数量、支持的格式都由
  `DocsConsistencyTest` 自动核对。

## 发版

**日常改动不要打 tag。** 改版本号 + 写 CHANGELOG + 提交推送就结束了；
tag 只在**正式发布**时创建，这样仓库的 tag 列表就等于"已发布的版本"。

确认要发某一版时：

```powershell
# 1. 在要发布的那个提交上打 tag（版本号必须已经改成 vX.Y.Z 对应的值）
git tag -a v1.4.3 -m "v1.4.3"
git push origin v1.4.3

# 2. 打 tag 本身不触发任何流水线，手动跑 Release：
#    Actions → Release → Run workflow，填 v1.4.3
#    （或调用 workflow_dispatch 接口）
```

workflow 会跑测试 → 打包 → 校验 manifest（版本号、权限必须是 `library-read`）
→ 生成 Release 正文 → 上传 `.spmod` 与 SHA256。

如果 `docs/release/<版本>.md` 存在，Release 正文用它；否则从 CHANGELOG 截取对应段落。

## 代码风格

- 注释写**为什么**，不写"这里做了什么"。这几年代码里能留下的都是一句话说明白
  "当初踩了什么坑"的那种注释，比如 `CoverArt.decodeSource` 上面那段关于 512 的说明。
- 不要在渲染热路径里做分配或 IO；有疑问先看 `docs/TESTING.md` 里的三层验证。
- 新增第三方代码或参考实现，必须同步 `THIRD-PARTY-NOTICES.md`——许可证要能对上。
