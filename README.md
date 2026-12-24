# CM Video

为 Android 手机和平板设计的影视播放器。只做影视，不内置任何源，接口由用户自己添加。

- 应用名 CM Video，包名 `com.cmvideo.app`，独立签名，青蓝 C 图标，深链 `cmvideo://`。
- 全内置：界面、Media3/IJK 播放器、Java/QuickJS/Python/Node 运行环境全部打进一个包，
  装完直接用，不用再装插件。32/64 位一个包，安卓 8.0+。
- 底栏只留主页/频道/设置。
- 接口配置四类：在线接口、本地包接口、文件夹接口、单源接口；本地文件直接读原文件不复制，
  每类可加很多个，可编辑、刷新、删除（删只删记录，不删原文件）。
- 弹幕默认开、自动匹配；片头片尾记当前时间、长按清除；观看历史按接口；
  接口眼睛无痕（闭眼不记历史）；电视源支持本地 .m3u/.txt。
- 本地与 WebDAV 备份（`.cmbackup`），旧版 `.korebackup` 备份仍可恢复。

## 构建

GitHub Actions「Build APKs」手动触发，产物 `cm-video-<版本>-universal.apk`。
本地：JDK 21 + Android SDK 37 + NDK + CMake 3.22.1 + Python 3.10，
`./gradlew :app-mobile:assembleUniversalDebug -PpythonExe=python3`。

## 许可

AGPL-3.0，见 LICENSE 与 NOTICE。本应用基于 Koreplay（AGPL-3.0）修改，源码公开，
修改记录见 CM_VIDEO.md。
