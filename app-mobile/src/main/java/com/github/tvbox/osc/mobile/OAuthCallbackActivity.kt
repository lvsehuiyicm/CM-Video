package com.github.tvbox.osc.mobile

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.github.tvbox.osc.mobile.security.OAuthCallbackLinks

/**
 * 外部回调链接的落点：已验证的 HTTPS App Link，或开发用的 `cmvideo://<host>/...`
 * （debug 包 `cmvideo://`）。MainActivity 校验并转换 HTTPS 路由。
 *
 * 浏览器授权完成后跳回来时，系统会把这个透明页放进浏览器所在的任务；如果直接让 MainActivity 接，
 * 会在浏览器任务里另开一份 App，按返回键回到浏览器。这里只把链接转给已有的 MainActivity
 * （同一任务、复用实例，Custom Tab 一并被清掉），然后立刻关闭自己。
 */
class OAuthCallbackActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        forward(intent)
        finish()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        forward(intent)
        finish()
    }

    private fun forward(source: Intent?) {
        val data = source?.data ?: return
        // A verified release install can receive HTTPS redirects for a co-installed
        // debug build too. Keep the existing callback-page kd. routing behavior.
        if (!packageName.endsWith(".debug") && data.scheme.equals("https", ignoreCase = true)) {
            val debugRoute = OAuthCallbackLinks.route(data.toString(), "cmvideo")
            if (debugRoute != null && data.getQueryParameter("state")?.startsWith("kd.") == true && runCatching {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(debugRoute))
                        .setPackage("$packageName.debug")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                }.isSuccess
            ) return
        }
        val target = Intent(this, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData(data)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        startActivity(target)
        overridePendingTransition(0, 0)
    }
}
