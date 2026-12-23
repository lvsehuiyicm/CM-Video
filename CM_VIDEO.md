# CM Video

影视应用，基于 Koreplay（AGPL-3.0）修改，源码公开。不要音乐、不要书籍，只做影视。
不内置任何源，接口由用户自己添加。

## 0.0.1 最小可用版（2026-12-23）

- 底子：Koreplay 原生 Kotlin/Compose，手机平板，32/64 位一个包，安卓 8.0+。
- 全内置：界面、Media3/IJK 播放器、Java/QuickJS/Python/Node 运行环境、追更扩展
  全部打进一个包，装完直接用，不装插件（走上游 Debug 全内置形态改成正式身份）。
- 独立身份：应用名 CM Video，包名 `com.cmvideo.app`，独立签名 `app-mobile/cmvideo.p12`
  （alias/密码 `cmvideo`，CN=CM Video），青蓝 C 图标，深链 `cmvideo://`。
- 已有（羊壳自带）：点播/直播/短剧、投屏、画中画、后台播放、倍速、定时关闭、
  片头片尾、弹幕自动匹配、首页 DIY、WebDAV 备份、追更周历、TMDB。
- Trakt：已去掉上游官方 Client ID（不能共用），默认空；要用追更同步，
  在「Trakt 账号 → 高级」填自己注册的应用 Client ID，或等 CM Video 自己的应用注册好再内置。
  回调改为 `cmvideo://trakt/callback`，设备码登录不受影响。
- demo 计算器扩展不加载。

## 待合并的 Pro 影视好功能（下一批，按序）

1. 文件夹导入 py/js 源直接读原文件夹不复制、本地单源。
2. 网盘登录通用弹窗（10 个盘扫码/Cookie）。
3. 解析并行竞速挑最清、嗅探兜底（羊壳已有解析列表，补竞速）。
4. MPV 内核（羊壳已有 Media3/IJK，MPV 后加）。
5. 无痕眼睛按接口、观看历史按接口。
6. 片头片尾记当前时间、长按清除（羊壳已有手动时长，补记当前）。
7. 首页一接口一切换、设置精简、横图两列不裁、搜索只重试失败源。

## 构建

GitHub Actions「Build APKs」手动触发，产物 `cm-video-0.0.1-universal.apk`。
本地：JDK 21 + Android SDK 37 + NDK + CMake 3.22.1 + Python 3.10，
`./gradlew :app-mobile:assembleUniversalDebug -PpythonExe=python3`。

## 许可

AGPL-3.0，见 LICENSE 与 NOTICE。保留上游署名，修改标注在此文件。

## 0.0.2（2026-12-23）

- 图标内缩安全边距，桌面显示完整不裁。
- 插件需要的内置 9 个：界面/Java/Node/Python/QuickJS/Exo/IJK/追剧/网页，插件页显示已内置运行中；
  Node 项目管理器、SSH、计算器 demo 不内置且代码已删（SSH 本不在源码）。
  网页为 CM Video 自写内置扩展（原版网页插件上游签名装不进本包）：浏览、嗅探媒体、推送播放。
  MPV 本版未做：无可信现成库、真接入需单独一版，插件页不假报 10 个。
- 底栏只留主页/频道/设置（羊壳样式）；短剧、网页入口在设置内容源。
- 接口配置按 Pro：四类说明、眼睛无痕按接口（闭眼不记历史）、文件夹接口选文件夹导全部
  py/js 直接读原文件夹不复制、刷新一起扫；不内置源。
- 弹幕默认开、默认接口播种 Pro 同款；片头片尾记当前/清除；历史本就按接口；
  电视源本就支持本地 .m3u/.txt。
- 未做：MPV、网盘登录弹窗、解析竞速、搜索只重试失败源、源改名删除两选项细化。

## 0.0.3（2026-12-23）

- 去掉首次打开的开源信封弹窗和求星引导（启动弹窗、插件市场横幅、更新提醒求星条），
  删 OpenSourceEnvelopeDialog/OpenSourceStarComponents/OpenSourceStarRepository。
- 免责声明改 CM Video；全扫用户可见旧名 Koreplay 改 CM Video（文案/标题/投屏名/
  备份日志文件名/UA/外部目录等 57 处），关于页 AGPL 上游署名保留，内部标识不改。
- 外部目录改 CMVideo/（主题旧目录只读兼容）；WebDAV 备份名改 CMVideo.korebackup，
  云端旧备份需重新上传或改名；本地旧备份可正常恢复。

## 0.0.4（2026-12-23）

- 接口配置按 Pro：顶部 4 个圆形彩色图标（在线接口/本地包接口/文件夹接口/单源接口），
  点对应图标添加相应源；单源补齐选单个 py/js/json 直接读原文件。
- 文件夹接口显示文件夹名字（根因：聚合线名写死「自定义站源」，改动态显示文件夹名原样）。
- 接口配置和直播配置去掉「导入副本」，直接读原文件不复制；已有已保存配置数据不删。
- 设置删减：短剧/短剧源归类、TMDB、网页、追更与剧评（追剧扩展+Trakt）、插件管理、
  更新日志、设置里免责声明行、关于整页全部去掉；日志与诊断保留，首启免责同意保留，
  关于只留版本号+AGPL 署名小字。插件内置变 7 个：界面/Java/Node/Python/QuickJS/Exo/IJK。
- 删除后核对：Media3/IJK、Java/Python/Node/QuickJS 运行、权限未连带删坏。
