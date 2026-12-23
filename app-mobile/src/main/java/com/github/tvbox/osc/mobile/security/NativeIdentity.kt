package com.github.tvbox.osc.mobile.security

import android.content.Context

/**
 * 全部校验只走一个 JNI 入口：so 里没有可枚举的函数名，注册信息也不暴露用途。
 */
internal object NativeIdentity {
    private const val OP_SELF_CHECK = 0
    private const val OP_VERIFY = 1
    private const val OP_PLUGIN_KEY = 2
    private const val OP_KEY_ID = 3
    private const val OP_DECRYPT = 4
    private const val OP_UI_ENTRY = 6
    // native 按 op ^ 0x5a 分发：6 → 0x5c 是界面入口，7 → 0x5d 才是校验令牌
    private const val OP_TOKEN = 7

    init {
        System.loadLibrary("mobile_guard")
    }

    private external fun z(op: Int, a: Any?, b: Any?, c: Any?, d: Any?): Any?

    fun verify(context: Context): Boolean = z(OP_VERIFY, context, null, null, null) == true

    /** 只有通过内嵌发行公钥验签的清单才能解出插件密钥。 */
    fun pluginKey(
        context: Context,
        pluginId: String,
        abi: String,
        plainSha256: String,
        manifest: ByteArray,
        signature: ByteArray,
    ): ByteArray? = z(OP_PLUGIN_KEY, context, arrayOf(pluginId, abi, plainSha256), manifest, signature) as? ByteArray

    /** 当前密钥代次；插件清单里的 keyId 必须与之相同。 */
    fun keyId(context: Context): ByteArray? = z(OP_KEY_ID, context, null, null, null) as? ByteArray

    /** 插件载荷解密：密钥与 AES-GCM 都在 native，明文直接落到 native 指定的路径，不回传字节。 */
    fun decryptPayloadToFile(
        context: Context,
        pluginId: String,
        abi: String,
        plainSha256: String,
        iv: ByteArray,
        sealed: ByteArray,
        aad: String,
        targetPath: String,
        manifest: ByteArray,
        signature: ByteArray,
    ): String? = z(OP_DECRYPT, context, arrayOf(pluginId, abi, plainSha256, iv, sealed, aad, targetPath),
        manifest, signature) as? String

    /** 界面入口类名，取自 native 里的密文。 */
    fun uiEntry(context: Context): String? = z(OP_UI_ENTRY, context, null, null, null) as? String

    /** 校验令牌：清单未变时用它替代每轮 RSA 验签，伪造需要插件密钥。 */
    fun pluginToken(context: Context, pluginId: String, abi: String, manifestSha256: String): ByteArray? =
        z(OP_TOKEN, context, arrayOf(pluginId, abi, manifestSha256), null, null) as? ByteArray

    fun selfCheck(): Boolean = z(OP_SELF_CHECK, null, null, null, null) == true
}
