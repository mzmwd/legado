# 阅读 Web 端

Vue 3 应用提供书架、章节阅读、书源和订阅源编辑。

## 路由

在 App 中开启 Web 服务，通过通知中的地址打开网页。根路径 `/` 为导航页（`app/src/main/assets/web/index.html`，提供书架、书源、传书 `/uploadBook/index.html` 与订阅源入口）；内嵌 Vue 应用位于 `/vue/index.html`（或 `/vue/`），采用 hash 路由：

- `/vue/index.html#/` 书架
- `/vue/index.html#/chapter` 章节阅读
- `/vue/index.html#/bookSource` 书源编辑
- `/vue/index.html#/rssSource` 订阅源编辑

使用 `pnpm dev` 本地开发时（Vite 端口 `8080`，`base: '/'`），对应路由为 `/#/`、`/#/chapter`、`/#/bookSource`、`/#/rssSource`。

## 兼容性

| ![Edge](https://cdn.jsdelivr.net/npm/@browser-logos/edge/edge_32x32.png) | ![Firefox](https://cdn.jsdelivr.net/npm/@browser-logos/firefox/firefox_32x32.png) | ![Chrome](https://cdn.jsdelivr.net/npm/@browser-logos/chrome/chrome_32x32.png) | ![Safari](https://cdn.jsdelivr.net/npm/@browser-logos/safari/safari_32x32.png) |
| ---------------------------------------------------------------------- | --------------------------------------------------------------------------------- | ------------------------------------------------------------------------------ | ------------------------------------------------------------------------------ |
| Edge ≥ 85                                                              | Firefox ≥ 79                                                                      | Chrome ≥ 85                                                                    | Safari ≥ 14.1                                                                    |

## 开发

使用 Node.js 26.15.1 和 pnpm 9.15.9。仓库根目录的提交工具使用 npm 12.2.3。

Vite 开发服务器使用 8080 端口。HTTP 请求使用页面同源地址，WebSocket 使用 HTTP 端口加 1。
联调时通过 App 的 Web 服务地址访问内嵌资源，默认 HTTP 端口 1122、WebSocket 端口 1123。
认证和会话规则见[接口说明](../../api.md)。

```bash
pnpm install
pnpm dev
```

执行 `pnpm build` 会依次运行单元测试、Vite 打包、类型检查与 `scripts/sync.js`。`scripts/sync.js` 仅在检测到 `GITHUB_ENV` 时把 `dist/` 同步到 `../../app/src/main/assets/web/vue`；本地构建后如需更新 APK 内嵌资源，需手动同步 `dist/` 并核对资源变更。
