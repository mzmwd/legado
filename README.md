[![icon_android](https://github.com/gedoor/gedoor.github.io/blob/master/static/img/legado/icon_android.png)](https://play.google.com/store/apps/details?id=io.legado.play.release)
<a href="https://jb.gg/OpenSourceSupport" target="_blank">
<img width="24" height="24" src="https://resources.jetbrains.com/storage/products/company/brand/logos/jb_beam.svg?_gl=1*135yekd*_ga*OTY4Mjg4NDYzLjE2Mzk0NTE3MzQ.*_ga_9J976DJZ68*MTY2OTE2MzM5Ny4xMy4wLjE2NjkxNjMzOTcuNjAuMC4w&_ga=2.257292110.451256242.1669085120-968288463.1639451734" alt="idea"/>
</a>

<div align="center">
  
Legado 是一款免费的 Android 平台开源小说阅读器。
</div>

## 阅读·本地

本仓库基于 [LegadoTeam/legado](https://github.com/LegadoTeam/legado) 的 `master` 维护，
同步社区更新时通过 `upstream` 远端拉取。

开发协作约定见 [AGENTS.md](AGENTS.md)。

Web、WebSocket、MCP 和 Content Provider 的端口、认证及调用方式见 [接口说明](api.md)。内嵌网页的开发、构建和资源同步见 [阅读 Web 端](modules/web/README.md)。
书源通过代理登录时，独立窗口负责会话隔离和 Cookie 回传。详见[书源代理网页登录](PROXY_WEB_LOGIN.md)。

进入「本地导入」后，首次授予文件访问权限，即自动递归扫描手机共享存储和可发现的 SD 卡，
无需预先选择书籍保存目录或扫描文件夹。支持 TXT、EPUB、UMD、PDF、MOBI、AZW、AZW3，
以及 ZIP、RAR、7Z 书籍压缩包。扫描完成后点击「一键导入全部」；已在书架中的文件
由书架去重逻辑跳过，也可以手动勾选。「扫描手机存储」用于重新扫描，文件夹按钮仍可手动指定范围（含应用默认路径）。
未配置书籍保存目录时默认使用应用默认路径 `files/books`（优先应用外部存储 `Android/data/com.legado.app.personal/files/books`，不可写时回退应用内部 `files/books`）；本地导入（含自动扫描后的一键导入与压缩包解压）默认开启「导入时统一 TXT 目录」：未规范的新 TXT 会按「统一 TXT 目录」规则（UTF-8 带 BOM、LF 换行、连续 `第0001章　原章节标题` 标记）生成副本保存到书籍保存目录并绑定内置的「统一 TXT 目录」规则，不修改手机里的原文件；已带合法连续统一标记的 TXT 会直接跳过重写并引用原文件，无法可靠解码或未识别到章节时回退原样导入。该行为可在本地导入右上角菜单中按需关闭。

自动识别允许章号与章名之间用中文句号分隔。例如，`第1章。 宛城之殇` 会生成
`第0001章　第1章 宛城之殇`。识别器会跳过正文式长句和多句叙述，如
`第一章开始了。他走出了门。`。已有统一标记但编号不连续时，保留原文件。

首次使用需要系统授予「所有文件访问权限」，拒绝后可点击提示重试。
扫描跳过系统限制的 `Android/data`、`Android/obb` 和其他无法读取的目录；不能读取其他应用的私有数据。

`.github/workflows/android.yml` 使用 GitHub Actions 的 `ubuntu-latest` Runner 构建。
推送 `master` 或在 `master` 手动运行时，执行扫描器与本地导入等 7 组回归测试、Release 构建和 Android Lint，
再发布一个仅 ARM64 的签名 APK 及 `SHA256SUMS` 到 [GitHub Releases](https://github.com/mzmwd/legado/releases)。
PR 与非 `master` 分支手动运行只验证不发布（PR 使用临时签名）；`push` 与 `pull_request` 忽略顶层 `*.md`、`docs/**`、`.github/codex/**` 与 `.github/pull_request_template.md`。
工具链为 JDK 21、Gradle Wrapper 9.6.1、AGP 9.5.3、Android SDK 36、Build-Tools 36.0.0。
CI 设置 `GRADLE_OPTS=-Xmx512m -Dorg.gradle.daemon=false -Dorg.gradle.caching=true`，默认通过 `LEGADO_GRADLE_JVMARGS` 与 Kotlin 进程内编译（`in-process`）控制构建内存占用。
Gradle 分发包、依赖和任务输出通过 Actions Cache 复用；签名密钥与 APK 不纳入缓存。Lint 错误在失败日志中列出。
回归测试与打包复用同一个 Release 变体，在一次 Gradle 调用中完成，避免额外编译 Debug。

Release 包名 `com.legado.app.personal`，显示名称「阅读·本地」，可与社区版共存。
本分支面向 Android 16 构建，最低与目标 API 均为 36，仅包含 `arm64-v8a`，
不提供低于 Android 16 或其他 CPU 架构的兼容包。不接入上游 Firebase 项目。
仓库 Secrets 保管正式签名配置（`LEGADO_SIGNING_KEY_BASE64`、`LEGADO_SIGNING_STORE_PASSWORD`、`LEGADO_SIGNING_KEY_PASSWORD`，可选 `LEGADO_SIGNING_KEY_ALIAS`，默认 `legado-personal`），需妥善备份密钥以保持覆盖升级兼容；密钥不进入 Git 或缓存。
CI 使用上海时间生成版本名 `3.<yyMMddHH>-personal.<运行序号>`，Release 标签为 `v<版本名>`。

本地构建需 JDK 21 与 Android SDK，并设置 `ANDROID_HOME`、`LEGADO_SIGNING_KEY`、`LEGADO_SIGNING_STORE_PASSWORD`、`LEGADO_SIGNING_KEY_PASSWORD`、`APP_VERSION`（可选 `LEGADO_SIGNING_KEY_ALIAS`、`LEGADO_GRADLE_JVMARGS`、`LEGADO_GRADLE_MAX_WORKERS`、`LEGADO_KOTLIN_EXECUTION_STRATEGY`），
再执行 `bash scripts/build-apk.sh`；产物位于 `dist/`。构建和 JVM 测试不能替代 Android 设备上的权限授权、SD 卡可见性、批量导入和阅读验收。

# AI 使用规范

欢迎使用 AI 辅助开发和写作。采用 AI 提出的具体方案或生成的内容时，请在 PR 或 Issue 正文中简要说明用途。没有关联 PR 的直接提交，请在提交信息中说明。

请在发布前亲自检查每项改动，如实说明验证结果，并用自己的话参与讨论。禁止让 AI 自行发布贡献或代写评审回复。

哪些情况可以免于说明、如何验证改动，请参阅[贡献者 AI 使用规范](AI_POLICY.md)。

# Sponsor

> 感谢 [PiPio 中转站](https://pipio.io/offer/miaogongzi) 对项目的赞助支持。

# Grateful-感谢 [![](https://img.shields.io/badge/-Grateful-F5F5F5.svg)](#grateful-感谢-)
> * org.jsoup:jsoup
> * cn.wanghaomiao:JsoupXpath
> * com.jayway.jsonpath:json-path
> * com.github.gedoor:rhino-android
> * com.squareup.okhttp3:okhttp
> * com.github.bumptech.glide:glide
> * org.nanohttpd:nanohttpd
> * org.nanohttpd:nanohttpd-websocket
> * cn.bingoogolapple:bga-qrcode-zxing
> * com.jaredrummler:colorpicker
> * org.apache.commons:commons-text
> * io.noties.markwon:core
> * io.noties.markwon:image-glide
> * com.hankcs:hanlp
> * com.positiondev.epublib:epublib-core
> * com.github.Moriafly:LyricViewX
> * io.github.rosemoe:editor
