package com.github.tvbox.osc.mobile.node

/** Node 服务对外状态；冷启动和接口切换共用同一份进度和失败原因。 */
enum class NodePhase { Idle, Preparing, Starting, Ready, Error }

data class NodeServiceState(
    val phase: NodePhase = NodePhase.Idle,
    val step: String = "",
    val url: String = "",
    val port: Int = 0,
    val siteCount: Int = 0,
    val error: String? = null,
    /** 启动各阶段耗时（ms），排查“启动慢”用 */
    val perfMs: Map<String, Long> = emptyMap(),
    val updatedAt: Long = 0,
)
