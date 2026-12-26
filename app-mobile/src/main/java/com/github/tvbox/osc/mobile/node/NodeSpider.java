package com.github.tvbox.osc.mobile.node;

import com.github.catvod.crawler.Spider;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * TVBox Spider 抽象的 NodeJS 实现：把 core 的 homeContent/categoryContent/...
 * 调用翻译成 Node 本地服务的 POST {api}/{method}。
 *
 * T4Api 传给 node 的参数：分类 {id, tid, page, pg, filters, extend}，
 * 详情 {id}，播放 {flag, id}，搜索 {wd, page, quick}。
 */
public class NodeSpider extends Spider {

    /** node 服务的 api 路径，如 /spider/kunyu77/3；与 key 一起构成完整 URL */
    private final String nodeApi;
    private final int nodeType;
    private final String configUrl;
    /** 站点 ext，下发给 node 端 init 与每次调用 */
    private volatile String ext;

    /**
     * Node source calls must not share the single script lane. Search can fan out across many sources, and
     * a timed out request must not starve a subsequent home/category request. Keep a bounded elastic pool
     * so the embedded worker can serve concurrent HTTP calls without creating an unbounded number of Java
     * threads.
     */
    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(20, runnable -> {
        Thread thread = new Thread(runnable, "node-spider");
        thread.setDaemon(true);
        return thread;
    });

    public NodeSpider(String siteKey, String nodeApi, int nodeType, String configUrl) {
        this(siteKey, nodeApi, nodeType, configUrl, "");
    }

    public NodeSpider(String siteKey, String nodeApi, int nodeType, String configUrl, String ext) {
        super();
        this.siteKey = siteKey;
        this.nodeApi = nodeApi == null || nodeApi.isEmpty()
                ? "/spider/drpyS/" + nodeType + "/" + siteKey
                : nodeApi;
        this.nodeType = nodeType;
        this.configUrl = configUrl;
        this.ext = ext == null ? "" : ext;
    }

    private String call(String method, Map<String, Object> args) {
        // ext 随每次调用下发，引擎层取它做 init 入参
        if (ext != null && !ext.isEmpty() && !args.containsKey("ext")) {
            args.put("ext", ext);
        }
        Future<String> future = null;
        try {
            future = EXECUTOR.submit(
                    () -> NodeSpiderBridge.callBlocking(siteKey, nodeApi, nodeType, method, args, configUrl));
            return future.get(120, TimeUnit.SECONDS);
        } catch (Throwable th) {
            android.util.Log.i("NodeSpider", "call " + method + " error: " + th.getMessage());
            return null;
        } finally {
            // SearchViewModel may cancel its await after 25s. Interrupt the
            // bridge task as well, otherwise a stale Node request occupies a
            // pool slot and blocks the next home/category request.
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
        }
    }

    @Override
    public void init(android.content.Context context, String extend) {
        // node 源的 init 在首次数据调用时由 callBlocking 统一触发；ext 先存下
        if (extend != null && !extend.isEmpty()) ext = extend;
    }

    @Override
    public String homeContent(boolean filter) {
        Map<String, Object> args = new HashMap<>();
        args.put("filter", filter);
        return call("home", args);
    }

    @Override
    public String homeVideoContent() {
        return call("homeVod", new HashMap<>());
    }

    @Override
    public String categoryContent(String tid, String pg, boolean filter, HashMap<String, String> extend) {
        Map<String, Object> args = new HashMap<>();
        args.put("id", tid);
        args.put("tid", tid);
        int page = parsePage(pg);
        args.put("page", page);
        args.put("pg", page);
        args.put("filter", filter);
        args.put("filters", extend == null ? new HashMap<String, String>() : extend);
        args.put("extend", extend == null ? "" : flattenExtend(extend));
        return call("category", args);
    }

    @Override
    public String detailContent(List<String> ids) {
        Map<String, Object> args = new HashMap<>();
        args.put("id", ids != null && !ids.isEmpty() ? ids.get(0) : "");
        return call("detail", args);
    }

    @Override
    public String searchContent(String key, boolean quick) {
        Map<String, Object> args = new HashMap<>();
        args.put("wd", key);
        args.put("page", 1);
        args.put("quick", quick);
        return call("search", args);
    }

    @Override
    public String searchContent(String key, boolean quick, String pg) {
        Map<String, Object> args = new HashMap<>();
        args.put("wd", key);
        args.put("page", parsePage(pg));
        args.put("quick", quick);
        return call("search", args);
    }

    @Override
    public String playerContent(String flag, String id, List<String> vipFlags) {
        Map<String, Object> args = new HashMap<>();
        args.put("flag", flag);
        args.put("id", id);
        args.put("vipFlags", vipFlags == null ? java.util.Collections.emptyList() : vipFlags);
        return call("play", args);
    }

    @Override
    public String action(String action) {
        Map<String, Object> args = new HashMap<>();
        args.put("action", action);
        args.put("id", action);
        return call("action", args);
    }

    private static int parsePage(String pg) {
        if (pg == null || pg.isEmpty()) return 1;
        try {
            int v = Integer.parseInt(pg.trim());
            return v > 0 ? v : 1;
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    /** TVBox 的 extend 是 kv 对；node 端 extend 期望 "k=v&k2=v2" 形式（T4Api 直接传对象，这里拍平） */
    private static String flattenExtend(HashMap<String, String> extend) {
        if (extend == null || extend.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : extend.entrySet()) {
            if (sb.length() > 0) sb.append('&');
            sb.append(entry.getKey()).append('=').append(entry.getValue() == null ? "" : entry.getValue());
        }
        return sb.toString();
    }
}
