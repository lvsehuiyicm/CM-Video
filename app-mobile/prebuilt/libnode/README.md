# prebuilt/libnode

这里放备用 libnode，**不在** `src/main/jniLibs` 下，不会被 AGP 打进 APK。

| 文件 | 来源 | 体积 |
| --- | --- | --- |
| `arm64-v8a/libnode.so` | 原版预编译 Node v24.22.1（完整 ICU，含 Intl） | 90.4 MB |

本地和 CI 均使用 `app-mobile/src/main/jniLibs/arm64-v8a/libnode.so`。Gradle 的 `verifyArm64Node` 在构建前逐字节核对该文件与本目录的完整 ICU 版本。
`armeabi-v7a` / `x86_64` 仍是原版，没替换。

## 换回原版

```
cp app-mobile/prebuilt/libnode/arm64-v8a/libnode.so app-mobile/src/main/jniLibs/arm64-v8a/libnode.so
```

升级运行库时，请先在 ARM64 上验证 Intl 和 Unicode 属性正则，再同步更新两份文件。普通打包无需运行 `tools/build-libnode.sh`。
