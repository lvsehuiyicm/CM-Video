package com.github.tvbox.osc.event;

/**
 * 广播 action 常量。核心层只负责发出广播，接收方由各客户端模块自行注册。
 */
public class Actions {
    public static final String SEARCH = "android.content.movie.search.Action";
    public static final String PUSH = "android.content.movie.push.Action";
    public static final String CUSTOM_WEB = "android.content.movie.custom.web.Action";
}
