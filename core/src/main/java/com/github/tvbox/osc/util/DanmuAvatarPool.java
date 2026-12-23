package com.github.tvbox.osc.util;

import android.graphics.Bitmap;
import android.text.TextUtils;
import android.util.LruCache;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 徽章弹幕用的演员头像。详情页拿到演员表就交过来，播放器切入前把头像抓进内存，
 * 弹幕绘制线程直接取位图，不在绘制路径上等网络。
 */
public final class DanmuAvatarPool {

    public static final class Actor {
        public final String name;
        public final String url;

        public Actor(String name, String url) {
            this.name = name == null ? "" : name;
            this.url = url == null ? "" : url;
        }
    }

    private static final LruCache<String, Bitmap> BITMAPS = new LruCache<>(24);
    private static volatile List<Actor> sCast = Collections.emptyList();

    private DanmuAvatarPool() {
    }

    public static void setCast(List<Actor> cast) {
        sCast = cast == null || cast.isEmpty()
                ? Collections.<Actor>emptyList()
                : Collections.unmodifiableList(new ArrayList<>(cast));
    }

    public static List<Actor> cast() {
        return sCast;
    }

    public static void putBitmap(String url, Bitmap bitmap) {
        if (TextUtils.isEmpty(url) || bitmap == null || bitmap.isRecycled()) return;
        BITMAPS.put(url, bitmap);
    }

    public static boolean hasBitmap(String url) {
        if (TextUtils.isEmpty(url)) return false;
        Bitmap bitmap = BITMAPS.get(url);
        return bitmap != null && !bitmap.isRecycled();
    }

    /** 按弹幕序号稳定地挑演员：同一集里同一条弹幕的头像不会跳变 */
    public static Actor actorFor(int danmakuIndex) {
        List<Actor> cast = sCast;
        if (cast.isEmpty()) return null;
        int index = danmakuIndex < 0 ? -danmakuIndex : danmakuIndex;
        return cast.get(index % cast.size());
    }

    public static Bitmap bitmapFor(int danmakuIndex) {
        Actor actor = actorFor(danmakuIndex);
        if (actor == null || TextUtils.isEmpty(actor.url)) return null;
        Bitmap bitmap = BITMAPS.get(actor.url);
        return bitmap == null || bitmap.isRecycled() ? null : bitmap;
    }

    /**
     * 弹幕缓存的身份：徽章里印着演员名字，换演员就得换一张缓存位图。
     * 返回 Actor 本体，同一集里同一个演员始终是同一个实例。
     */
    public static Object identityFor(int danmakuIndex) {
        Actor actor = actorFor(danmakuIndex);
        return actor == null ? NO_ACTOR : actor;
    }

    private static final Object NO_ACTOR = new Object();

    /** 头像没到位时画在徽章里的字 */
    public static String initialFor(int danmakuIndex) {
        Actor actor = actorFor(danmakuIndex);
        String name = actor == null ? "" : actor.name.trim();
        return name.isEmpty() ? "星" : name.substring(0, 1);
    }
}
