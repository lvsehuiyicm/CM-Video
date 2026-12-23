# 播放器插件的独立发布与历史取证

Media3（Exo）和 IJK 的发布版本按插件、ABI 独立维护。宿主或 UI 改动使整包 R8 输出变化时，只要播放器输入未变、已发布包仍满足新宿主及其他插件的要求，就继续使用原来的已发布版本。播放器实现、依赖或实际兼容要求变化时，正常构建并按内容变化更新版本。

本文记录 2026 年 11 月 26 日的历史取证和发布规则。日期采用香港时间（UTC+8）。远端构建的验证记录在文末单独维护，不能用本地测试结果替代。

## 历史发布证据

GitHub Release 的 `mobile-release-state.json` 记录两个 ABI 的版本与基线；下列包内容对比检查的是 `arm64-v8a`。六个历史包均已核对下载大小及 SHA-256，与 GitHub Asset 元数据一致；重新读取校验后包内的 manifest，与取证记录一致。

| Release | 发布时间 | Media3 版本 | IJK 版本 |
| --- | --- | --- | --- |
| `v1.6.0` | 2026-11-20 16:04 | `1.0.0` | `1.0.0` |
| `v1.6.0-build.1` | 2026-11-21 23:05 | `1.0.0` | `1.0.0` |
| `v1.6.0-build.2` | 2026-11-23 09:36 | `1.0.0` | `1.0.0` |
| `v1.6.0-build.3` | 2026-11-25 18:03 | `1.0.1` | `1.0.0` |
| `v1.6.0-build.5` | 2026-11-26 10:38 | `1.0.2` | `1.0.0` |
| `v1.6.0-build.6` | 2026-11-26 18:58 | `1.0.3` | `1.0.1` |

旧发布逻辑使用 `content-v1`，计算方式为：

```python
fingerprint = sha256(canonical_json({
    "content": plugin["contentSha256"],
    "compatibility": plugin["compatibility"],
}))
```

其中 canonical JSON 使用 UTF-8、键排序、无额外空白，`ensure_ascii=False`。它不包含版本号、构建批次、加密 IV 或随机密文。`contentSha256` 已归一化 DEX 布局、合成类名称和 jumbo 字符串指令，但没有消除整包优化对实际方法内容和访问修饰符的影响。

以下摘要取前 12 个十六进制字符，完整值可由对应发布包和状态文件复算：

| 插件版本 | `contentSha256` 前缀 | 发布 `fingerprint` 前缀 |
| --- | --- | --- |
| IJK `1.0.0` | `a2f735252bc1` | `7c5683d9bf41` |
| IJK `1.0.1` | `2e9bf584c654` | `e02438068566` |
| Media3 `1.0.0` | `7469880c6a59` | `c6c6299743dc` |
| Media3 `1.0.1` | `7409c81235c1` | `a8ffc6b5b151` |
| Media3 `1.0.2` | `52c572b8a6c8` | `5af20d1e8aaa` |
| Media3 `1.0.3` | `2ff434ddbe74` | `a65dc784d447` |

这些包重新计算得到的 `fingerprint` 均与对应 Release 基线一致。逐项对比 `files`、解码 `compatibility` 后可确认：

- Media3 `1.0.0 → 1.0.1 → 1.0.2` 每次只有 `classes.dex` 变化，所有 native 库相同，整个 `compatibility` 对象相同。
- Media3 `1.0.2 → 1.0.3` 仍只有 DEX 变化；导出符号从 30,626 增至 30,657，出现访问修饰符变化和此前未保留的成员，增加 `AudioTrackMemory.exoLoad` 导入。
- IJK `1.0.0 → 1.0.1` 只有 DEX 变化，三个 native 库相同。导出方法 `IjkMediaPlayer.buildDisplayName` 的 flags 从 `2` 变为 `17`；导入字段 `AbstractPlayer.mPlayerEventListener` 的 flags 从 `1` 变为 `4`。
- 上述版本的资源合同均为空，没有资源映射变化。

`build.5` 的源码提交为 `047070ab0bc7a029646e7c245d639ba98f5174d6`，`build.6` 为 `808894202718e67bb66c242d5b4f9b77a5499780`。其间相关 IJK、Exo、AbstractPlayer、Ffmpeg 和 OkHttpDataSource Java 源文件未变，提交 `50ea48dcf11f09ee2fcdbe7749d458bd2db5c810` 新增了 Media3/Exo 的整类 `-keep` 规则。

已证明的是：升版来自真实的构建后 DEX/合同差异，发布比较没有把随机密文本身算进去。新增 keep 规则与 Media3 `1.0.3` 保留成员增加、访问修饰符变化吻合；IJK 在自身源码未变时也出现访问修饰符变化，说明不能把整包优化结果直接当作插件源码变更。仅凭 manifest 无法确定每条指令由哪次优化产生，因此不将所有 DEX 差异都断言为同一个优化 pass 的结果。

## 复用条件与更新规则

发布先恢复最近有效产品 Release 的状态，再跨历史 Release 找齐状态记录的精确插件版本。工具链 Release、草稿和没有状态的新条目不能把产品基线重置为首次发布。网络错误、缺失包、同版本内容冲突或校验失败应中止恢复，不能静默初始化所有组件。

复用针对 `media3/{abi}` 和 `ijk/{abi}` 分别判断：

1. 当前插件输入指纹与已发布基线一致；旧基线没有输入指纹时，从该发布实际源码提交重算，不能拿当前工作区充当历史输入。
2. 已发布包的签名、插件 ID、ABI、版本和内容指纹与基线吻合。
3. 已发布包满足新宿主的 API、密钥、导入/导出和资源合同。
4. 复用后的整组插件仍满足彼此的依赖合同；涉及变化的消费方或提供方回退到新构建，重新检查直至收敛。
5. 打包后的非 DEX 内容也必须相同，避免 native 库或其他资源变化被源码相同掩盖。
6. 插件绑定的 `guardSha256` 必须与新宿主相同；该库参与解密密钥派生。变化时正常重新封包并升版，即使旧的内容摘要没有变化，也不能复用不可解密的包。

条件满足时，保留旧包的版本与发布指纹，不将本次未发布的重编译内容写入基线。兼容条件不满足时正常使用新构建；实际合同或解密库变化允许正常升版。新构建本身缺依赖、合同不兼容或签名无效才属于发布错误。其他插件继续按内容指纹判断变化，同时对真正保留的旧包执行同样的依赖、解密库检查。

`mobile-release-state.json` 的 `sourceFingerprintScheme`、`sourceCommit` 和每个播放器的 `sourceFingerprint` 记录输入依据；已有 `fingerprint` 始终描述用户实际能下载的包。计划和发布阶段会重新核对输入及复用选择，避免计划后文件变化导致状态失真。

## 输入边界

输入由 `tools/ci/plugin-inputs.py` 定义，当前方案名为 `player-inputs-v1`。播放器归属与封装任务的类归属对应。源码闭包从播放器自身的 Java/Kotlin 源码出发，继续跟踪 import、完整限定类型名、同包类型和传递引用。引用文件按完整内容计入，因此共享实现、继承实现和可内联常量变化也能触发重新比较。

还计入相关模块的构建及 consumer 规则、根构建和 Gradle 版本选择、已入库 JAR/AAR、Media3 native 源码与头文件、依赖来源记录，以及当前 ABI 的播放器 `.so`。ABI 专属 native 输入不会使另一个 ABI 自动失效。文本换行统一后比较，避免 Windows 与 Linux 的检出换行差异。

无引用关系的 UI/扩展实现、应用版本、更新日志、发布脚本和整包 R8 输出不属于播放器输入。应用层 keep 规则调整也不单凭文件变化强制升版；其结果由新宿主与旧插件的实际合同检查决定。

这个闭包是保守的源码分析，并非完整 Java/Kotlin 编译器。新增源码布局、动态反射依赖、代码生成来源或播放器归属时，必须检查 `--include-inputs` 输出并补充规则及测试。Maven 同坐标替换不能只靠 Git 识别；非 DEX 对比覆盖 native/资源替换，Java 依赖仍应使用不可变版本并在更新时改变依赖声明。不要为了稳定版本号忽略已知的真实依赖变化。

## 本地验证与复查

在仓库根目录运行以下回归测试，分别覆盖版本计划、输入隔离、兼容复用、发布基线恢复和包验证：

```text
python tools/ci/test-mobile-release.py
python tools/ci/test-plugin-inputs.py
python tools/ci/test-plugin-reuse.py
python tools/ci/test-release-baseline.py
python tools/ci/test-protection.py
```

比较当前工作区与实际发布提交的输入时，输出文件放在忽略的 `build/` 下：

```text
python tools/ci/plugin-inputs.py --ref 808894202718e67bb66c242d5b4f9b77a5499780 --include-inputs --output build/player-inputs-published.json
python tools/ci/plugin-inputs.py --include-inputs --output build/player-inputs-current.json
```

应验证无关 UI、扩展和版本元数据变化保持播放器输入不变；修改播放器、传递共享常量、依赖声明或某 ABI 的 native 输入时，仅相应输入变化。兼容测试还应覆盖新宿主/插件新增实际要求时正常更新，以及依赖组合变化的连续回退。

复查历史包时，先按 GitHub Asset 的 `size` 和 `digest` 校验下载文件，再读取 ZIP 内的 `plugin.json`。重试必须重新写入临时文件，不能把失败响应片段与重试结果拼接；ZIP 能读出末尾目录不代表整个下载文件正确。复算内容指纹并与该 Release 的 `mobile-release-state.json` 对照，再比较 `files` 及解码后的合同：

```python
import base64
import gzip
import hashlib
import json

def fingerprint(plugin):
    value = {"content": plugin["contentSha256"],
             "compatibility": plugin["compatibility"]}
    raw = json.dumps(value, sort_keys=True, separators=(",", ":"),
                     ensure_ascii=False).encode("utf-8")
    return hashlib.sha256(raw).hexdigest()

def symbols(encoded):
    return set(gzip.decompress(base64.b64decode(encoded))
               .decode("utf-8").splitlines())
```

发布日志中的 `PLUGIN_DECISION`、计划的 `changedPlugins`/`reusedPlugins` 和发布后的状态应一致。确认复用时检查旧包及其 fingerprint 原样保留；确认更新时检查变化组件的新版本及实际上传资产。临时下载、日志和取证 JSON 保存在 `build/plugin-release-audit/`，不提交到仓库。

Actions 的诊断 artifact 上传属于辅助记录：存储配额或网络故障只产生警告，不能阻断已验证的 Release 和网站更新。它与构建、包校验、Release 上传等必须成功的步骤分开处理；正式发布的 `release.json` 和 `mobile-release-state.json` 仍保留组件决策及实际基线。

## 远端验收

修改发布流程后，应在远端完成构建、Release 上传及网站目录发布，并记录验证提交、GitHub Actions run、基线 Release、计划中的变化及复用组件、实际资产，以及新状态中保持或变化的版本和指纹。同提交再次构建用于确认已复用包的指纹没有被本次未发布的产物污染；本地测试不能替代这些验收结果。
