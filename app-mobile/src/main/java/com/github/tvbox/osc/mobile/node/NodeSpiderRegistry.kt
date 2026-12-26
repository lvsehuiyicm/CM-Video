package com.github.tvbox.osc.mobile.node

import com.github.tvbox.osc.bean.SourceBean
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking

/**
 * NodeSpider 的注册表：core 的 getCSP 需要同步 Spider 对象，这里缓存每个站点的 NodeSpider 实例，首次调用时各自触发 node 服务的 /init。
 */
object NodeSpiderRegistry {

    /** 当前激活的 NodeJS 接口 URL（index.js.md5 地址），接口页切换时写入 */
    val activeConfigUrl = MutableStateFlow("")

    private val spiders = java.util.concurrent.ConcurrentHashMap<String, NodeSpider>()

    fun spiderFor(sourceBean: SourceBean): NodeSpider {
        val owner = NodeJsApiStore.activeUrl()
        val ext = sourceBean.ext.orEmpty()
        val key = "$owner|${sourceBean.key}|${sourceBean.api}|${sourceBean.type}|$ext"
        return spiders.getOrPut(key) {
            NodeSpider(sourceBean.key, sourceBean.api, sourceBean.type, owner, ext)
        }
    }

    /** 切换时丢弃 UI 的 Spider 引用；站点初始化状态仍由各常驻 Worker 保存。 */
    fun clearSpiders() {
        spiders.clear()
    }

    /** 阻塞等待 Node 服务就绪（NodeSpider 的数据调用线程里用） */
    fun awaitServiceReady(context: android.content.Context) {
        if (NodeJsSpiderService.isReady()) return
        val url = activeConfigUrl.value.ifEmpty { NodeJsApiStore.activeUrl() }
        if (url.isEmpty()) {
            throw NodeJsSpiderService.NodeSpiderException("未配置 NodeJS 接口")
        }
        if (activeConfigUrl.value.isEmpty()) activeConfigUrl.value = url
        runBlocking { NodeJsSpiderService.init(context, url) }
    }
}

/**
 * Java 侧的阻塞调用入口（runBlocking lambda 是 Kotlin 语法，Java 里调不了）。
 * NodeSpider 在自己的 EXECUTOR 线程里同步等结果。
 */
object NodeSpiderBridge {
    @JvmStatic
    @JvmOverloads
    fun callBlocking(
        siteKey: String,
        nodeApi: String,
        nodeType: Int,
        method: String,
        args: Map<String, Any?> = emptyMap(),
        expectedUrl: String? = null,
    ): String? = runBlocking {
        try {
            val result = NodeJsSpiderService.callSpider(siteKey, nodeType, method, args, nodeApi, expectedUrl)
            result.toString()
        } catch (th: Throwable) {
            android.util.Log.i("NodeSpider", "call $method failed: ${th.message}")
            null
        }
    }
}

/** 壳层 UI 事件总线：node 推来的 openInternalWebview / danmuPush 由界面订阅消费 */
object NodeUiEvents {
    val webviewRequests = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val danmuPushes = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** node 站点合并进 ApiConfig 完成（首页收到后刷新源列表并切到 node 源） */
    val sitesMerged = MutableSharedFlow<Int>(extraBufferCapacity = 4)

    fun emitWebview(url: String) {
        webviewRequests.tryEmit(url)
    }

    fun emitDanmu(url: String) {
        danmuPushes.tryEmit(url)
    }

    fun emitSitesMerged(count: Int) {
        sitesMerged.tryEmit(count)
    }
}
