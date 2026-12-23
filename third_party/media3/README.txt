移动端 Media3 定制内核
====================

此目录仅由 player 的 media3 flavor 引用。TV 的 legacy flavor 继续使用
ExoPlayer 2.19.1，不引用这些模块。移动端最低 Android 8.0 保持不变。

来源
----
官方源码基线：AndroidX Media3 1.11.1。
FongMi/media：3c2cbe8ac742c2fe15eff52f03eeb3b1b648848d。
对比参照 FongMi/TV：305dff233cde512e2c83f71529b7c3ecfd61fefc。
upstream-manifest.json 记录下载源码及二进制的 SHA-256。
tools/media3-import/adapted-sources.sha256.json 记录应用本地适配后的完整快照。

已接入
------
1. FFmpeg 音视频解码和 libplacebo GLES 输出，ARM32 / ARM64。
   视频：自动、系统、FFmpeg 软解；音频可以单独选择。
   自动模式优先系统解码；可捕获的视频 renderer 错误最多尝试一次 FFmpeg。
   系统/驱动导致的整机重启无法由 Java 错误监听器拦截。
2. Dolby Vision profile 识别、输出能力判断、兼容输出和软件映射路径。
   兼容输出不承诺保留完整增强层效果，也不承诺所有手机流畅软解 4K。
3. PGS 多对象、裁切、调色板复用和外部 SUP 时序。
   移动端保留完整 Cue（位图、样式、坐标），按视频视口布局；支持延时、
   大小、位置调整。切片立即清屏，普通相邻位图仍保留上游 100ms 防闪烁策略。
4. 上游增强的 ASS/SSA 解析及 Canvas 样式渲染用于 Media3 内挂字幕。
   外部文字字幕仍兼容原有字幕链路；此公开提交没有 libass 原生模块，
   本次不宣称达到 libass 的复杂排版和动画效果。
5. ISO/UDF、BDMV/MPLS、DVD IFO、SACD 源读取；提供可用的标题/播放列表、
   章节选择。通过 .iso 路径（包括查询参数）或 TVBox-Format: iso 识别。
   远程 ISO 需要服务端支持随机 Range 读取。加密光盘和 BD-J 菜单不在本次范围。
6. 播放信息显示实际解码器、编码/色彩、丢帧、最近错误和软件恢复状态。

本地适配
--------
保留官方 1.11.1 的修复，通过 1.11.0 共同祖先合并 FongMi 改动。
MediaCodecAudioRenderer 的唯一冲突保留官方 codec.useBuffer 保护，同时合入
上游音频时间偏移。没有为了兼容 fork 而整体降级官方基线。

移除定制 PlayerView 对上游 danmaku 模块的耦合，继续使用应用已有弹幕。
保留已有音轨记忆、暂停/进度、短剧预加载、音频焦点和协议请求头。
将音轨/字幕手选迁移为 TrackGroup override，避免随解码器 renderer 变化失效。
MergingMediaSource 暴露主源，ExoPlayerImpl 查找 ISO 导航能力时可穿过外挂字幕。
SubtitleView 增加 clearCues，专门处理媒体切换/停止时的立即清屏。
其余本地源码差异见 tools/media3-import/local-adaptations.patch。

原生依赖
--------
NDK 29.0.14206865，CMake 3.22.1；只使用配套版本，不混合旧 Jellyfin JNI。
preBuild 验证 FFmpeg 共享库、libplacebo 静态库以及全部 renderer SDK 头文件。
生产者的文本哈希采用 Windows CRLF；验证头文件时还原 CRLF 后校验。
二进制从不转换换行符。SDK 文本和存档都固定到同一来源提交。

原生库自报 GPL v3 or later。许可证、来源提交和构建配方已随 APK 放入
assets/licenses/mobile-media3。上游 libplacebo 的旧 NOTICE 提交号已根据
实际静态库版本与 native-dependencies.properties 更正。

重新导入 / 升级
---------------
日常构建不执行导入脚本，也不访问 GitHub。源码、头文件和原生库直接入库。
tools/vendor_mobile_media3.py 要求 --output 指向新的空目录，拒绝覆盖已有改动：

python tools/vendor_mobile_media3.py --output .local/media3-staging

脚本使用 tools/media3-import 中固定的比较输入、源码清单和适配补丁，先导入
官方源码包和上游差异，再应用本地补丁，逐文件核验最终快照，最后复制构建脚本。
从空 staging 目录重建的源码和当前快照逐文件哈希一致，冲突数为零。
升级时必须重新审查双方改动、原生 ABI/许可证、补丁和快照；不能只改版本字符串。
导入需要 Python 3、Git、网络和 Maven/Gradle 缓存。构建需要对应 SDK/NDK。

验证
----
新测试：MobileSubtitlePortTest、MobileIsoPortTest、MobilePlaybackPortTest。
生成夹具：tools/generate-mobile-playback-fixtures.py（pycdlib + FFmpeg），
使用原创色块字幕及 AAC 正弦波，没有下载商业影片。
ISO 测试包含 UDF、两个 MPLS、章节、真实 M2TS 数据源、拖动和标题切换。
PGS 测试检查 SUP 时序、多对象、裁切、调色板、屏幕像素、立即清屏及实际挂载。
解码模式测试检查切换后音轨/字幕手选、暂停和播放进度。
其余迁移、预加载和音频焦点测试继续保留。

本机为 x86_64 模拟器。ARM 原生加载和首帧测试在模拟器上明确跳过，必须在
真实 ARM 手机运行。测试通过不等于已证明用户那部高码率 HEVC/DV 影片不会
触发厂商驱动重启；需要故障手机和原片验证，必要时起播前手选 FFmpeg 软解。

本地构建产物和详细验证报告由本次任务输出提供。
