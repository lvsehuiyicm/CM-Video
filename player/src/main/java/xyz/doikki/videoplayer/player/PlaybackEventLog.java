package xyz.doikki.videoplayer.player;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Deque;
import java.util.Locale;

/** 播放事件流水，环形缓冲最近 N 条，诊断报告用；只存格式与错误，不存 URL 和请求头 */
public final class PlaybackEventLog {

    private static final int MAX_EVENTS = 200;
    private static final Deque<String> EVENTS = new ArrayDeque<>(MAX_EVENTS + 8);
    private static final SimpleDateFormat TIME =
            new SimpleDateFormat("HH:mm:ss.SSS", Locale.CHINA);

    private PlaybackEventLog() {
    }

    public static synchronized void log(String event) {
        if (EVENTS.size() >= MAX_EVENTS) EVENTS.pollFirst();
        EVENTS.addLast(TIME.format(new Date()) + " " + event);
    }

    public static synchronized void clear() {
        EVENTS.clear();
    }

    public static synchronized String dump(String linePrefix) {
        StringBuilder builder = new StringBuilder();
        for (String event : EVENTS) {
            if (builder.length() > 0) builder.append('\n');
            builder.append(linePrefix).append(event);
        }
        return builder.toString();
    }
}
