import com.xuncorp.spw.workshop.gradle.PluginPermission
import org.gradle.api.tasks.bundling.AbstractArchiveTask
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("java-library")
    alias(libs.plugins.jetbrains.kotlin.jvm)
    alias(libs.plugins.jetbrains.kotlin.kapt)
    // 官方 Workshop 打包插件：生成 Manifest（含 Plugin-Permissions）并注册 plugin 任务。
    // settings.gradle.kts 里的 useModule 映射把它指向 JitPack 上的实现。
    id("com.xuncorp.spw.workshop") version "0.1.0-dev25"
}

group = "io.github.hiki"
version = "1.17.1"

val jnaVersion = "5.15.0"

// 构建目标：官方 dev22 / JDK 25（SPW 1.19.x API）。
// 宿主运行时是 Java 25；插件使用 1.19 的 onLyricsLinesUpdated / getCurrentMediaItem，
// 并声明 LIBRARY_READ。1.18.x 宿主不再保证可用（dev22 API 是 Java 25 字节码）。
java {
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_25
    }
}

tasks.test {
    // 字体家族注册是 JVM 全局状态：StartupBoldOrderTest 需要全新 JVM 才能复现
    // 「只注册了粗体面」的历史 bug，否则别的测试先注册常规面会掩盖它。
    forkEvery = 1
    // 像素基线更新入口：`.\gradlew.bat test --tests "*RenderGoldenTest*" -Pgolden.update=true`
    // （基线依赖本机字体，默认只在显式开关下运行，见 RenderGoldenTest 的说明）
    systemProperty(
        "golden.update",
        providers.gradleProperty("golden.update").getOrElse("false")
    )
}

tasks.processResources {
    // MIT 许可证与第三方声明随包分发：最终 .spmod 的 classes/META-INF/ 下都会出现。
    from("LICENSE") { into("META-INF") }
    from("THIRD-PARTY-NOTICES.md") {
        into("META-INF")
        rename { "THIRD-PARTY-NOTICES.txt" }
    }
}

// ── 可复现打包 ────────────────────────────────────────────────────────
// 目的：同一个 commit、同一套依赖，本地和 CI 打出来的 .spmod **逐字节相同**。
// 默认的归档任务会把"文件修改时间"写进 zip 条目，还把文件顺序交给文件系统，
// 于是本地构建和 CI 构建的 SHA256 永远对不上——用户没法用哈希核对
// "我在创意工坊下的包"和"GitHub Release 上的包"是不是同一份。
// spmod-archive-cleanup: 打包前删掉 build/libs 里的旧版产物，只留本次的
tasks.matching { it.name == "plugin" }.configureEach {
    doFirst {
        layout.buildDirectory.dir("libs").get().asFile
            .listFiles { f -> f.isFile && f.name.endsWith(".spmod") }
            ?.forEach { it.delete() }
    }
}

tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false   // 条目时间固定，不随构建时刻变
    isReproducibleFileOrder = true     // 条目顺序固定，不随目录遍历顺序变
}

dependencies {
    // Kotlin 标准库与 SPW API 都由宿主提供，用 compileOnly 避免重复打进插件包
    compileOnly(kotlin("stdlib"))
    compileOnly(libs.spw.workshop.api)
    kapt(libs.spw.workshop.api)

    // JNA：插件自己调 Win32 把歌词画到任务栏上。
    // 官方 Workshop 打包任务会把 runtimeClasspath 的 jar 原样放进 lib/。
    implementation("net.java.dev.jna:jna:$jnaVersion")

    // 纯逻辑单测；只在本机构建时用，不进插件包。
    testImplementation(kotlin("test-junit"))
    testImplementation(libs.spw.workshop.api)
}

// 官方 Workshop Gradle 插件读取这个块，生成 Manifest（含 Plugin-Permissions）
// 并注册 plugin 任务，产物：build/libs/plugin-<id>-<version>.spmod。
spmod {
    PluginClass = "io.github.hiki.spwtaskbarlyricsenhanced.TaskbarLyricsPlugin"

    // ── Fork 身份：正式发布前建议改成你自己的 ──────────────────────
    // · PluginId 是插件的唯一标识，也决定设置目录 workshop\data\<PluginId>\。
    //   换 ID 后与原版完全隔离、可以共存（但建议只启用一个，避免画面打架）。
    // · PluginOpenSourceUrl 已指向本仓库。
    PluginId = "io.github.hiki.spw-taskbar-lyrics-enhanced"
    PluginVersion = version.toString()
    PluginProvider = "Hiki"
    PluginName = "任务栏歌词 · 增强版"
    PluginDescription = "任务栏歌词增强版：把歌词显示到 Windows 任务栏"
    PluginHasConfig = true
    PluginOpenSourceUrl = "https://github.com/LTDTT/SPW-Taskbar-Lyrics-Enhanced"
    // 只申请曲库读取：用于 1.19 的 getCurrentMediaItem，补首曲的真实路径/封面。
    // LIBRARY_WRITE 不需要，不要申请。
    PluginPermissions = listOf(PluginPermission.LIBRARY_READ)
}
