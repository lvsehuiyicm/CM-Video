package com.github.catvod.crawler.js;

import com.github.tvbox.osc.util.LOG;

/** JS 源报错出口：统一打 logcat，需要收集的地方挂 sink。 */
public class JsSpiderDiag {

    public interface Sink {
        void onError(String api, String stage, String message);
    }

    public static volatile Sink sink;

    private static final ThreadLocal<String> CURRENT_API = new ThreadLocal<>();

    /** 标记当前线程正在跑哪个源，网络报错才能挂到源上 */
    public static void enter(String api) {
        CURRENT_API.set(api);
    }

    public static void leave() {
        CURRENT_API.remove();
    }

    public static void http(String url, String message) {
        report(CURRENT_API.get() == null ? "" : CURRENT_API.get(), "http", url + " " + message);
    }

    /** 只给收集端，不写 logcat */
    public static void quiet(String stage, String message) {
        Sink current = sink;
        if (current == null) return;
        try {
            current.onError(CURRENT_API.get() == null ? "" : CURRENT_API.get(), stage, message);
        } catch (Throwable ignored) {
        }
    }

    /** 每个响应都留一条调用记录，源出问题时能看出请求走到了哪一步 */
    public static void response(String url, int code, byte[] body) {
        int length = body == null ? 0 : body.length;
        String preview = length == 0 ? "" : new String(body, 0, Math.min(length, 240), java.nio.charset.StandardCharsets.UTF_8);
        quiet("resp", "HTTP " + code + " len=" + length + " " + url + " :: " + preview.replaceAll("\\s+", " "));
    }

    public static void report(String api, String stage, Throwable error) {
        report(api, stage, describe(error));
    }

    public static void report(String api, String stage, String message) {
        LOG.longE("echo-js-error " + stage + " " + api + " ", message == null ? "null" : message);
        Sink current = sink;
        if (current == null) return;
        try {
            current.onError(api, stage, message == null ? "null" : message);
        } catch (Throwable ignored) {
        }
    }

    public static String describe(Throwable error) {
        Throwable cause = error;
        while (cause instanceof java.util.concurrent.ExecutionException || cause instanceof java.lang.reflect.InvocationTargetException) {
            if (cause.getCause() == null) break;
            cause = cause.getCause();
        }
        StringBuilder sb = new StringBuilder();
        sb.append(cause.getClass().getSimpleName());
        if (cause.getMessage() != null) sb.append(": ").append(cause.getMessage());
        StackTraceElement[] stack = cause.getStackTrace();
        int limit = Math.min(stack.length, 12);
        for (int i = 0; i < limit; i++) sb.append("\n  at ").append(stack[i]);
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
            sb.append("\ncaused by ").append(cause.getClass().getSimpleName());
            if (cause.getMessage() != null) sb.append(": ").append(cause.getMessage());
        }
        return sb.toString();
    }
}
