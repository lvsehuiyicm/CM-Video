<p align="center">
  <a href="kiju.png"><img src="kiju.png" width="156" height="156" alt="Koreplay 官方吉祥物可啾，一只头顶红黄天线、正挥着翅膀的蓝色小企鹅"></a>
</p>

<h1 align="center">Koreplay</h1>

<p align="center">
  <strong>为 Android 手机和平板设计的媒体播放器，兼容 TVBox 配置。</strong><br>
  按需安装播放器和扩展，自定义首页，在多台设备间同步追剧进度。
</p>

<p align="center">
  <a href="#快速开始"><img src="https://img.shields.io/badge/Android-8.0%2B-238636" alt="Android 8.0 及以上"></a>
  <a href="#开发指南"><img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-2F45FF" alt="Kotlin 与 Jetpack Compose"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-AGPL--3.0-6842C2" alt="AGPL-3.0"></a>
</p>

<p align="center">
  <a href="https://ingriddaleusag-dotcom.github.io/Koreplay-site/"><strong>官方网站</strong></a> ·
  <a href="https://github.com/ingriddaleusag-dotcom/Koreplay-site/releases/latest"><strong>下载安装包</strong></a> ·
  <a href="#快速开始">快速开始</a> ·
  <a href="#功能概览">功能概览</a> ·
  <a href="#常见问题">常见问题</a> ·
  <a href="#开发指南">开发指南</a> ·
  <a href="https://github.com/ingriddaleusag-dotcom/Koreplay-site/issues">反馈问题</a>
</p>

<p align="center">
  <em>这是 Koreplay 的官方吉祥物 <a href="kiju.png"><strong>可啾（Kiju）</strong></a>，一只头顶红黄小天线、爱陪你追剧的钴蓝色小企鹅。</em>
</p>

## 快速开始

准备一台 **Android 8.0 及以上的 ARM 手机或平板**，以及你有权使用的媒体接口。Koreplay 不内置媒体源，也不托管或分发影视及直播内容。

1. **安装本体。** 从 [GitHub Releases](https://github.com/ingriddaleusag-dotcom/Koreplay-site/releases) 下载并安装文件名含 `mobile-universal` 的 `.apk`。同一个 APK 兼容 ARM32 和 ARM64。
2. **连接插件市场。** 首次打开应用，点「文件管理」旁的「插件管理」→「浏览插件市场」→「添加 JSON 市场源」。粘贴以下地址，点「保存并连接」。

   ```text
   https://ingriddaleusag-dotcom.github.io/Koreplay-site/market/catalog.json
   ```

3. **安装界面和播放器。** 首次使用建议装 **Koreplay 界面 + Media3 / Exo 播放器**。如果接口依赖脚本，再按[插件选择表](#插件选择)安装对应的运行环境。按提示重新打开应用，看到主界面即表示界面插件已加载。
4. **接入内容。** 在「设置 → 接口配置 → 添加接口」填写自己的配置地址。点选接口，回到首页选择站源，打开详情页选集播放。直播订阅在「设置 → 直播配置」中添加。

> [!TIP]
> 第 2 步的市场地址只用于下载和更新组件。第 4 步需要单独的媒体配置地址。自己维护接口时，可以从 [JSON 示例](#接口配置)开始。

### 插件选择

| 想做什么 | 需要安装的插件 |
| --- | --- |
| 进入首页、搜索、浏览详情和选集 | 界面（`ui`） |
| 播放视频 | Media3（ExoPlayer）或 IJK，短剧需要 Media3 |
| 读取普通 JSON / XML 列表 | 无需额外的脚本运行环境 |
| 运行 JAR、JavaScript 或 Python 脚本 | 分别安装 Java、QuickJS 或 Python |
| 加载路径以 `index.js.md5` 结尾的接口 | Node.js，支持查询参数和片段 |
| 查看追更周历、推荐和剧评 | [追剧扩展](#追更与-trakt) |
| 导入本地项目、安装 npm 依赖、管理进程和日志 | Node.js 运行时及 [Node.js 项目管理器](docs/移动端Node项目管理器.md) |

**手动安装**　在「插件管理」的「插件中心」查看当前应用进程的架构（ABI）。ARM64 对应 `arm64-v8a`，ARM32 对应 `armeabi-v7a`。用「本地导入」多选匹配的 `.koreplugin` 文件，或使用「直链安装」。应用会核验签名、完整性、架构与接口兼容性，插件变更在重新打开应用后生效。

**检查更新**　进入「设置 → 其他 → 插件管理」查看可更新的组件。本体和插件独立发版，单次 Release 可能只包含变更的文件。缺少某个插件时，到市场按架构查找。手动下载可对照[官网版本目录](https://ingriddaleusag-dotcom.github.io/Koreplay-site/)或对应 Release 的 `SHA256SUMS` 校验文件。

## 功能概览

- **点播与直播**　按分类筛选或搜索内容，在详情页查看剧照和选集。直播页支持频道分组和节目单，能否回看取决于订阅提供的服务。
- **播放与投屏**　从详情页切换线路和剧集，竖屏查看选集，横屏切换全屏控件。支持倍速、定时关闭、画中画、后台播放和 DLNA 投屏。
- **片头片尾**　手动设置的跳过时长按剧名保存，同一部剧各集共用。启用 TMDB 集成后可选「智能匹配片头片尾」，将影视编号、季集和时长发送给第三方。匹配到回顾、片头、片尾或预告后，倒计时 5 秒跳过，点 × 可取消。
- **首页与导航**　在「设置 → 个性化」里调整启动页、导航顺序、图标和宽屏侧栏。用[首页 DIY](#首页主题开发)为不同分类、横竖屏或深浅色模式指定独立布局。
- **弹幕与外观**　搜索并匹配弹幕，调整渐变、描边和字体，支持导入 TTF / OTF。界面可选经典或现代风格，播放控件可选经典或影院样式。
- **备份与恢复**　在「设置 → 服务与存储 → 备份与同步」把接口、收藏、历史和设置导出到本机文件，或配置 WebDAV 定时备份。恢复会覆盖本机对应数据。

<details>
<summary><strong>查看应用截图</strong> · 主题与外观、底部导航栏、播放设置、弹幕外观</summary>

<p align="center">
  <a href="website/assets/screens/appearance.webp"><img src="website/assets/screens/appearance.webp" width="23%" alt="主题与外观设置"></a>
  <a href="website/assets/screens/navigation.webp"><img src="website/assets/screens/navigation.webp" width="23%" alt="底部导航栏设置"></a>
  <a href="website/assets/screens/player-settings.webp"><img src="website/assets/screens/player-settings.webp" width="23%" alt="播放设置"></a>
  <a href="website/assets/screens/danmaku.webp"><img src="website/assets/screens/danmaku.webp" width="23%" alt="弹幕外观设置"></a>
</p>

</details>

### 追更与 Trakt

安装追剧扩展后，在剧集详情页点「追更」，就能把剧集加入本机周历。**本机已有追更记录或已连接 Trakt** 时，导航栏才会显示「周历」。你可以按日期查看更新，点集号标记看过，或长按标记到这一集为止。

周历按设备所在时区显示排期。播放已追更的剧集时，如果能匹配到季号和集号，且视频时长至少 60 秒，看到 **85%** 就会自动标记为看过。

要在多台设备间同步待看列表和已看集数，进入「设置 → 服务与存储 → 追更与剧评」连接自己的 [Trakt](https://trakt.tv) 账号。离线操作会进入队列，联网后再同步。断开连接会清除本机授权令牌并保留本机追更记录。

[体验周历](https://ingriddaleusag-dotcom.github.io/Koreplay-site/?trakt=week) · [体验追更卡](https://ingriddaleusag-dotcom.github.io/Koreplay-site/?trakt=card) · [Trakt 接入说明](https://ingriddaleusag-dotcom.github.io/Koreplay-site/trakt/) · [隐私政策](https://ingriddaleusag-dotcom.github.io/Koreplay-site/privacy/)

Koreplay uses Trakt but is not endorsed or certified by Trakt.

## 常见问题

<details>
<summary><strong>为什么打开应用只有文件管理？装完插件仍没有变化怎么办？</strong></summary>

只有本体时，应用会进入文件管理。点标题旁的「插件管理」，确认已安装界面插件并重新打开应用。如果「插件中心」显示加载异常，先检查架构和依赖版本，再运行「环境自检」。Debug 包直接加载源码中的功能，官方发行插件须在兼容的正式版中安装。

</details>

<details>
<summary><strong>能看到首页，但列表为空或播放失败，先查哪里？</strong></summary>

1. 在「接口配置」确认已选中正确的接口。检查配置地址能否访问，以及接口所需的运行环境是否已安装。单凭 `.js` 后缀无法区分 QuickJS 和 Node.js。Node.js 接口的 `index.js.md5` 与 `index.js` 应位于同一目录。
2. 如果能选集但无法播放，检查播放地址和设备解码能力。安装了两种内核时，可在播放设置里切换内核。
3. 如果提示解析超时，检查解析服务、请求头和相关运行环境。使用接口解析列表时可切换「解析线路」，直连或仅网页嗅探时不会显示该选项。

</details>

<details>
<summary><strong>找不到推荐、周历、短剧或 TMDB 资料？</strong></summary>

- 推荐和周历依赖追剧扩展。在「设置 → 个性化 → 追剧推荐」启用推荐，周历的显示条件见[追更与 Trakt](#追更与-trakt)。
- 短剧需要当前接口包含短剧源。检查「设置 → 个性化 → 底部导航栏」中是否隐藏了入口，或将它收进了「更多」。
- TMDB 元数据需要在「设置 → TMDB 配置」填写自己申请的 API Read Access Token，打开「启用 TMDB 集成」并保存。

</details>

<details>
<summary><strong>找不到「Node.js 项目」或提示项目执行接口不可用？</strong></summary>

在「设置 → 服务与存储」查找「Node.js 项目」。安装界面、Node.js 运行时和项目管理器扩展后，重新打开应用。运行本地项目需要本体和 Node.js 运行时都支持项目执行 API v1。详见[安装与兼容性说明](docs/移动端Node项目管理器.md)。

</details>

<details>
<summary><strong>Trakt 授权后没有跳回应用，或同步遇到限制？</strong></summary>

在回调页点「返回 Koreplay」，或复制浏览器地址栏中的完整链接，回到「追更与剧评」点「粘贴授权链接」。也可选择设备码连接。请勿公开授权链接。

遇到账号上限时，先在 Trakt 整理待看列表再重试。提示「Trakt 未收录」时，核对剧名及年份，暂时无法匹配的条目可能无法同步。

</details>

## 开发指南

[构建与发布](#构建与发布) · [项目结构](#项目结构) · [插件开发](#插件开发) · [首页主题开发](#首页主题开发) · [接口配置](#接口配置) · [反馈与贡献](#反馈与贡献) · [来源与许可](#来源与许可)

### 构建与发布

在 Android Studio 中打开仓库根目录，配置 Android SDK Platform 37、NDK 和 CMake 3.22.1。建议使用 JDK 21。Python 模块使用 Python 3.10，默认调用 `python3`，可通过 `-PpythonExe=解释器路径` 指定。

```powershell
# Windows PowerShell
.\gradlew.bat :app-mobile:assembleUniversalDebug
```

```sh
# macOS / Linux
sh ./gradlew :app-mobile:assembleUniversalDebug
```

Debug 包使用独立包名，内置界面、运行环境、播放器和源码中的扩展，可与正式版共存。正式版按组件签名和打包。具体工具链版本、测试命令和发布流程见[开发、构建与发布](docs/开发构建与发布.md)。

> [!IMPORTANT]
> Fork 或自行编译分发前，请[替换为自己的 Trakt 应用](#替换为自己的-trakt-应用)，配置自己的 Client ID、包名、回调域名和签名，并遵守[分发要求](#来源与许可)。

### 项目结构

Koreplay 的移动端使用 Kotlin 和 Jetpack Compose 实现，通过共享模块兼容 [TVBoxOS](https://github.com/q215613905/TVBoxOS) 配置。正式版由本体负责启动和插件校验，插件通过版本化 API 协作。

```mermaid
flowchart TD
    Host["app-mobile · 本体"] --> Core["core · 配置与数据模型"]
    Host --> UI["界面 · 浏览与播放页面"]
    Host --> Runtime["运行环境 · Java / QuickJS / Python / Node.js"]
    Host --> Player["播放内核 · Media3 / IJK"]
    Host --> Extension["扩展 · 追剧 / Node.js 项目管理器"]
    Extension -->|注册入口| UI
    Extension -->|按需调用| Runtime
```

| 开发任务 | 从这里开始 |
| --- | --- |
| 修改导航、设置或插件管理 | [移动端源码](app-mobile/src/main/java/com/github/tvbox/osc/mobile) |
| 适配配置、脚本或运行环境 | [core](core) · [quickjs](quickjs) · [pyramid](pyramid) · [Node.js](app-mobile/src/main/java/com/github/tvbox/osc/mobile/node) |
| 排查播放、解码与字幕 | [播放封装](player) · [Media3 源码](third_party/media3) · [播放插件发布说明](docs/player-plugin-release.md) |
| 修改插件 API 或资源 ID | [插件架构](docs/插件开发思路与架构.md) · [API 维护规则](tools/plugin-api/维护说明.txt) · [发布工具](tools) |

### 插件开发

**独立开发**可以从 [Koreplay Plugin SDK](https://github.com/ingriddaleusag-dotcom/koreplay-plugin-sdk) 的计算器或网页示例开始。在 `plugins/<id>/` 实现扩展，通过 `dev-host` 调试。使用 `MobileExtension` 和 `ExtensionRegistry` 注册导航、设置入口、独立页面或详情页签。

[开发与调试](https://github.com/ingriddaleusag-dotcom/koreplay-plugin-sdk/blob/main/docs/development.md) · [扩展接口](https://github.com/ingriddaleusag-dotcom/koreplay-plugin-sdk/blob/main/docs/extension-api.md) · [打包与送审](https://github.com/ingriddaleusag-dotcom/koreplay-plugin-sdk/blob/main/docs/distribution.md)

**在主项目内开发**可参照 [demo](app-mobile/src/main/java/com/github/tvbox/osc/mobile/ext/demo)，在 `ext/<id>/` 提供 `PluginEntry.kt` 和 `plugin.properties`，用 Debug 包调试。修改宿主 API、运行时和播放内核也走主项目流程。项目管理器另有 [Node.js 项目管理器 SDK](tools/nodeprojects-sdk/README.md)。

正式版只加载通过审核签发、架构和接口兼容的插件。公开扩展向 SDK 仓库提交 PR。个人自用扩展通过 `:plugins:<id>:preparePlugin` 生成 `.unsigned.zip`，私下交给维护者签发。待签发包无法直接安装。

### 首页主题开发

在「设置 → 个性化 → 首页DIY」新建或导入 `.rfwtxt` 主题。主题通过 `data.home` 读取分类、筛选、列表和 TMDB 素材，使用事件触发搜索、切换和跳转。编辑器支持实时预览和语法检查，也可扫描 `/sdcard/Koreplay/home_themes/` 下的文件。

[首页 DIY 主题开发文档](docs/首页DIY主题开发文档.md)包含完整示例、组件参数、生效规则与 PeekPro 兼容说明。新增内置主题时，在 `RfwThemeStore.BUILTIN_ORDER` 登记并运行 `RfwThemeKitTest`。

### 接口配置

下面是一份 TVBox 格式的最小配置。将 `api` 替换为实际服务地址，把 JSON 文件放在设备可访问的位置，再将该文件的地址填入「接口配置」。

```json
{
  "sites": [
    {
      "key": "example",
      "name": "示例",
      "type": 1,
      "api": "https://example.com/api.php/provide/vod/"
    }
  ]
}
```

| 字段 | 说明 |
| --- | --- |
| `sites[].type` | `0` 为 XML，`1` 为 JSON，`3` 为爬虫，`4` 为 HTTP 接口 |
| `sites[].ext`、`sites[].jar` | 站源扩展参数及 JAR 地址 |
| `spider` | 配置级 JAR 爬虫 |
| `parses`、`flags` | 解析服务及线路标识 |
| `lives` | 直播配置。无直播源时应省略该字段，不应设置为空数组 |
| `rules`、`doh` | 媒体嗅探规则及 DoH 服务 |

配置字段由 [ApiConfig.java](core/src/main/java/com/github/tvbox/osc/api/ApiConfig.java) 读取，播放结果由 [MobilePlayResolver.kt](app-mobile/src/main/java/com/github/tvbox/osc/mobile/data/push/MobilePlayResolver.kt) 处理。

- `parse=1` 支持 HTTP / HTTPS 网页嗅探。
- `parses[].type` 支持网页（`0`）、JSON（`1`）、插件（`2`、`3`）和聚合（`4`）解析器。插件解析还需要对应的运行环境。
- 当 `jx=1` 或配置中的 VIP 线路标识触发解析列表时，可在「解析线路」面板选择默认解析、指定解析器或直连。

### 移动端扩展协议

以下字段由 Koreplay 移动端定义，跨客户端使用时请核对兼容性。

| 协议 | 用途 |
| --- | --- |
| [选集增强字段](docs/source-protocol/选集增强字段.md) | 选集副标题、剧照及线路关联详情 |
| [图文视频详情](docs/source-protocol/图文视频详情.md) | 图文与视频组合的详情页 |
| [短剧源协议](docs/source-protocol/短剧源协议.md) | 短剧剧场、分类、详情与播放 |
| [短剧详情扩展与互动](docs/source-protocol/短剧详情扩展与互动.md) | 评论、弹幕、剧评及影人数据 |
| [短剧 HTTP 接口协议](docs/source-protocol/短剧HTTP接口协议.md) | `type=4` 短剧源的请求与响应格式 |

### 替换为自己的 Trakt 应用

内置的 `TraktConfig.DEFAULT_CLIENT_ID` 属于 Koreplay 官方应用，回调与官方签名绑定。仅在本机调试且不向他人分发时可以暂用内置值。Fork 或自行编译分发时，必须注册独立应用，以免共用 API 额度或发生回调冲突。

<details>
<summary><strong>展开注册、配置和验证清单</strong></summary>

#### 1. 在 Trakt 注册应用

1. 登录 Trakt，打开 <https://trakt.tv/oauth/applications>，新建应用（New Application）。
2. 名称与描述填写你自己的项目信息。**Redirect URI** 填写你将托管回调页的 HTTPS 地址，例如 `https://<用户名>.github.io/<站点仓库>/trakt/callback/`，每行一个；设备码登录不需要回调地址。
3. 保存后复制 **Client ID**。Koreplay 只使用授权码 + PKCE 与设备码两种流程，不需要、也不应在代码或安装包中放置 Client Secret。
4. 准备公开分发前，按 Trakt 的要求提交应用审核，并在应用的「关于」页面与网站上注明 `<你的应用名> uses Trakt but is not endorsed or certified by Trakt.`；对外介绍时不要把 Trakt 功能与获取影视内容放在一起宣传。

#### 2. 修改源码与网站

下表列出需要替换的官方应用信息。源码路径中的 `…` 代表 `app-mobile/src/main/java/com/github/tvbox/osc/mobile`。

| 位置 | 需要修改的内容 |
| --- | --- |
| `…/ext/zhuiju/trakt/TraktConfig.kt` | `DEFAULT_CLIENT_ID` 改为你的 Client ID；`REDIRECT_URI` 改为你的回调地址（须与 Trakt 后台填写的完全一致，包括末尾的 `/`）；`USER_AGENT` 改为你的应用名 |
| `…/security/OAuthCallbackLinks.kt` | `HOST`、`PATH` 改为回调地址的域名与路径，否则回调会被安全校验拒绝 |
| `app-mobile/src/main/AndroidManifest.xml` | `OAuthCallbackActivity` 中 `autoVerify` App Link 的 `android:host` 与 `android:path` |
| `app-mobile/build.gradle` | `applicationId` 与 `manifestPlaceholders.deepLinkScheme`（正式版 `koreplay`、Debug 版 `koreplay-debug`），避免与官方版同时安装时争抢回调 |
| `website/trakt/callback/index.html` | 跳回应用使用的 scheme 与包名（`koreplay`、`koreplay-debug`、`com.koreplay.mobile`、`com.koreplay.mobile.debug`） |
| `website-domain/.well-known/assetlinks.json` | `package_name` 与你的签名证书 SHA-256 指纹；该文件必须位于回调域名根路径的 `/.well-known/` 下 |
| [部署官网](.github/workflows/deploy-site.yml)、[正式发布](.github/workflows/release.yml)、[同步市场](.github/workflows/sync-public-market.yml) | 将工作流中的 `PUBLIC_SITE_REPOSITORY` 和 App Links 发布目标改为自己的仓库，或使用自己的托管方式 |
| [OAuthCallbackLinksTest.kt](app-mobile/src/test/java/com/github/tvbox/osc/mobile/security/OAuthCallbackLinksTest.kt) | 测试中的回调地址 |

使用自己控制的 HTTPS 回调页接收 `code` 与 `state` 并转交给应用。发布网站时，同步替换 Trakt 接入说明、隐私政策与支持链接。

#### 3. 验证

- 构建 `:app-mobile:assembleUniversalDebug`，在「设置 → 服务与存储 → 追更与剧评」中分别走通浏览器授权、粘贴授权链接和设备码三种连接方式；
- 运行单元测试，确认 `OAuthCallbackLinksTest` 通过；
- 安装正式签名包后，执行 `adb shell pm get-app-links <你的包名>` 确认 App Link 已验证。未验证时授权会经由静态回调页跳回，仍可完成登录。

</details>

## 反馈与贡献

**报告问题**　先在[公开 Issues](https://github.com/ingriddaleusag-dotcom/Koreplay-site/issues) 搜索相似问题。新建问题时，请附上复现步骤、预期和实际结果、本体与插件版本、Android 版本及 ABI。可在「设置 → 服务与存储 → 日志与诊断」获取日志，分享前请移除账号、Cookie、令牌、授权链接和私有接口地址。

**参与开发**　较大改动请先在[源码仓库](https://github.com/ingriddaleusag-dotcom/Koreplay/issues)讨论范围。[提交 PR](https://github.com/ingriddaleusag-dotcom/Koreplay/pulls) 时说明动机、改动和验证方法。

- 界面调整请附目标设备截图。播放、音轨、字幕和投屏改动请在真机验证。
- 修改插件接口或资源 ID 前，先阅读 [API 维护规则](tools/plugin-api/维护说明.txt)，并运行 `:app-mobile:testIndependentPluginBoundary` 检查兼容性。
- 项目不接受绕过 DRM、付费墙或其他访问控制的改动。

## 来源与许可

Koreplay 的移动端界面和交互设计源自作者的 Flutter 项目 PeekPro，使用 Kotlin 重新实现。共享模块来自 [TVBoxOS](https://github.com/q215613905/TVBoxOS)。Media3 内核基于 [AndroidX Media3](https://github.com/androidx/media) 和 [FongMi/media](https://github.com/FongMi/media)，FFmpeg 与 libplacebo 预编译库来自 [FongMi/mpv-android](https://github.com/FongMi/mpv-android)。

[代码与资源来源](docs/代码与资源来源.md)记录了上游版本、文件清单、许可证、历史比对结果和本项目的改动。感谢上游项目和所有贡献者。

This product uses the TMDB API but is not endorsed or certified by TMDB.

本项目采用 [GNU Affero General Public License v3.0](LICENSE) 授权，来源与版权声明见 [NOTICE](NOTICE)。分发编译后的 APK、更名版本或其他衍生作品，或以网络服务形式向他人提供上述作品时，应当：

- 保留 LICENSE、NOTICE 及源码中的版权与来源声明，包括上游 TVBoxOS 与 FongMi/media 的相关声明；
- 提供与所分发版本对应的完整源码（含全部修改），并明确标注改动内容；
- 遵守 AndroidX Media3、FongMi/media、FFmpeg、libplacebo、dav1d、IjkPlayer、doikki、QuickJS、Chaquopy、Node.js 等第三方组件各自的许可条款；分发 FFmpeg 与 libplacebo 二进制时，须按其许可证提供对应源码与构建材料。

修改版本不得使用 Koreplay 名称、图标或官方发布渠道，以免造成其为官方版本的误解。官方版本以本仓库关联的发布渠道为准。上述内容仅为提示，不能替代对许可证原文的审阅。

### 免责声明

请只接入你有权访问的服务，不得利用本项目绕过 DRM、付费墙或其他访问控制。Koreplay 仅提供客户端软件、协议适配及播放功能。媒体内容、播放地址及第三方接口均由用户自行配置。第三方接口及其 JAR、JavaScript、Python、Node.js 扩展与返回内容，由相应提供者承担责任；用户应自行评估其可信度，并妥善保护账号、Cookie 等隐私信息。本项目按“现状”提供，不对第三方服务的持续可用性及所有设备与媒体格式的兼容性作任何保证。
