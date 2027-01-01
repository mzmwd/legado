# Legado 分支协作指南

## 项目与事实来源

本分支与 `LegadoTeam/legado` 的 `master` 同步。
同步社区更新时通过指向 `https://github.com/LegadoTeam/legado.git` 的 `upstream` 远端拉取。
操作前检查 `git status --short --branch` 和 `git remote -v`。

| 契约 | 事实来源 |
| --- | --- |
| 功能、使用方式、构建发布概览 | [README.md](README.md) |
| Web / MCP / Content Provider 接口 | [api.md](api.md) |
| 书源代理网页登录、Cookie 隔离与验证 | [PROXY_WEB_LOGIN.md](PROXY_WEB_LOGIN.md) |
| CI、签名注入、发布触发条件 | [.github/workflows/android.yml](.github/workflows/android.yml) |
| Release 门禁、APK 校验与产物命名 | [scripts/build-apk.sh](scripts/build-apk.sh) |
| 应用配置、依赖与 Wrapper | `app/build.gradle`、`gradle.properties`、`gradle/libs.versions.toml`、`gradle/wrapper/gradle-wrapper.properties` |

## 代码入口与约定

主应用位于 `app/src/main/java/io/legado/app`，下列 Kotlin 路径相对该目录：

| 范围 | 入口 |
| --- | --- |
| 存储根目录发现、递归扫描 | `model/localBook/DeviceBookScanner.kt` |
| 本地导入 TXT 目录规范化与内置统一规则 | `model/localBook/UnifiedTxtTocNormalizer.kt`、`model/localBook/TextFile.kt`；内置规则位于仓库 `app/src/main/assets/defaultData/txtTocRule.json` |
| 权限、重扫、选择与入库 | `ui/book/import/local`；导入复用 `model/localBook/LocalBook.kt` |
| 数据库与迁移 | `data/AppDatabase.kt`、`data` 下迁移实现、`app/schemas` |
| 书籍与脚本模块 | 仓库根目录 `modules/book`、`modules/rhino` |
| 内嵌 Web | `modules/web`；APK 资源为 `app/src/main/assets/web/vue` |
| 测试 | `app/src/test`（JVM）、`app/src/androidTest`（设备）及模块内测试 |

Kotlin 使用官方风格、四空格缩进，采用 Activity/ViewModel、协程与 ViewBinding 结构。
文件扫描在 IO 调度器执行，保留取消、路径去重与不可读目录容错。
用户文案放在资源文件，核对 `values`、`values-zh` 及受影响翻译。
数据库变化同步实体、迁移、导出 schema 与测试；依赖升级阅读版本目录的兼容性注释，
使用 AGP 9.5.3 内置 Kotlin 配置。

## 分支行为与兼容约束

- Release 包名 `com.legado.app.personal`，显示名「阅读·本地」，namespace 为 `io.legado.app`。
  不接入上游 Firebase 项目。
- 面向 Android 16，应用最低与目标 API 均为 36，仅 `arm64-v8a`。
- 授予所有文件访问权限后自动扫描共享存储与可发现 SD 卡；保留手选目录、重扫与拒绝后重试。
  跳过 `Android/data`、`Android/obb` 及不可读目录，不承诺读取其他应用私有数据。
- 「一键导入全部」复用现有识别、导入与已在书架判断；未配置保存目录时用应用默认路径 `files/books`（优先外部存储，回退应用内部目录）。
- 内置「统一 TXT 目录」规则（`serialNumber: -1000`），本地导入默认开启「导入时统一 TXT 目录」：未规范的新 TXT 另存规范化副本到书籍保存目录（不修改原文件），已带连续 `第0001章　` 标记的 TXT 直接引用原文件并绑定统一规则，异常或无章节时安全回退原样导入。
- 发布保持独立固定签名身份；密钥、凭据、APK 与工具缓存不进入 Git。

## 构建与验证

使用 JDK 21、项目 Wrapper 9.6.1、Android SDK 36、Build-Tools 36.0.0。
设置进程级 `JAVA_HOME`、`ANDROID_HOME`；`ANDROID_SDK_ROOT` 若存在则指向相同 SDK。
通过 `bash ./gradlew` 使用项目 Wrapper，保留分发包校验和。

- 定向回归示例：`bash ./gradlew :app:testAppReleaseUnitTest --tests 'io.legado.app.model.localBook.DeviceBookScannerTest' --no-daemon --max-workers=2`。
- 发布验证：设置 `LEGADO_SIGNING_KEY`、`LEGADO_SIGNING_STORE_PASSWORD`、`LEGADO_SIGNING_KEY_PASSWORD`、`APP_VERSION`（可选 `LEGADO_SIGNING_KEY_ALIAS`）后执行 `bash scripts/build-apk.sh`。
  它在一次 `--no-daemon --build-cache` Gradle 调用中执行 Release Lint、7 组选定 JVM 回归与 `assembleAppRelease`，
  默认以 `-XX:+UseG1GC -Xmx4g -Xms256m -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8`（可通过 `LEGADO_GRADLE_JVMARGS` 覆盖）、
  `--max-workers=2`（可通过 `LEGADO_GRADLE_MAX_WORKERS` 覆盖）与 Kotlin 进程内编译 `-Pkotlin.compiler.execution.strategy=in-process`（可通过 `LEGADO_KOTLIN_EXECUTION_STRATEGY` 覆盖）运行；
  随后检查签名、ABI 和 API，生成 `dist/legado-${APP_VERSION}.apk` 与 `dist/SHA256SUMS`。按改动补充过滤列表外的测试。
- Web 使用 Node.js 26.15.1、pnpm 9.15.9 及 `modules/web/package.json` 中的命令与锁文件。
  `pnpm build` 仅在存在 `GITHUB_ENV` 时同步 `app/src/main/assets/web/vue`；本地构建后需明确同步并检查产物差异。
- 仅文档修改核对事实、链接并运行 `git diff --check`，不必构建 APK。
  JVM、Lint、构建通过后，权限授权、SD 卡可见性、批量导入与阅读仍需 Android 16 真机验收。

## 上游、提交与发布

检查更新时确认 `upstream` 指向 `https://github.com/LegadoTeam/legado.git` 后再 fetch，比较 `HEAD...upstream/master` 的双向提交数与变更内容，
报告收益及改动交集。执行合入时保留社区提交与分支行为，普通同步使用 merge，
避免重写已发布提交。提交采用 Conventional Commits 类型与中文主题。

发布以 `.github/workflows/android.yml` 为准，运行于 GitHub Actions `ubuntu-latest`。
推送 `master` 会构建并发布 APK 与 `SHA256SUMS` 到 GitHub Releases；`workflow_dispatch` 在 `master` 发布、在其他分支仅验证；PR 用临时签名，只验证。
`push` 与 `pull_request` 忽略顶层 `*.md`、`docs/**`、`.github/codex/**` 与 `.github/pull_request_template.md`（应用内 `app/src/main/assets/**` 变更仍会触发构建）。
功能、配置、权限或发布行为变化时更新其事实来源文档；交付说明实际检查与设备验收范围。
