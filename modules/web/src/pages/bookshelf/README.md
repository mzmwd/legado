# Web 书架与阅读

在 App 中开启 Web 服务，通过通知中的地址访问 `/` 导航页或直接打开 `/vue/index.html#/`（书架）与 `/vue/index.html#/chapter`（章节阅读）；本地 `pnpm dev` 开发模式下对应路由为 `/#/` 和 `/#/chapter`。
阅读页提供阅读主题（含夜间模式）、字体与自定义字体、字号、间距、页面宽度、翻页速度和无限加载设置。

路由定义在 [bookRouter.ts](../../router/bookRouter.ts)。开发和资源同步见 [Web 端说明](../../../README.md)。
