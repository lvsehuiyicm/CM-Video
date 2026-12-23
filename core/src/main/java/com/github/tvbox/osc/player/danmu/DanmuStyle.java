package com.github.tvbox.osc.player.danmu;

import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextUtils;

import com.github.tvbox.osc.util.DanmuHelper;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * 弹幕外观快照：配色模式、随机色池、渐变色池、字体、描边样式。
 * 颜色在绘制时才决定（{@link StyledCacheStuffer}），所以切换开关后已经在屏幕上的弹幕也会即时换色，
 * 不需要重新解析弹幕。每条弹幕按 index + 文本取稳定的种子，重绘时颜色不跳变。
 */
public final class DanmuStyle {
    public static final int COLOR_ORIGINAL = 0;
    public static final int COLOR_RANDOM = 1;
    public static final int COLOR_GRADIENT = 2;

    public static final int GRADIENT_HORIZONTAL = 0;
    public static final int GRADIENT_VERTICAL = 1;

    public static final int STROKE_OUTLINE = 0;
    public static final int STROKE_SHADOW = 1;

    public static final String FONT_DEFAULT = "";
    public static final String FONT_SYSTEM_PREFIX = "system:";
    public static final String FONT_FILE_PREFIX = "file:";

    /** 默认随机色池：浅而不刺眼的马卡龙色，配黑色描边在亮暗画面上都清楚 */
    public static final int[] DEFAULT_COLORS = {
            0xFFFFFFFF, 0xFFFFB3C1, 0xFFFF9E80, 0xFFFFCC80, 0xFFFFF59D,
            0xFFC5E1A5, 0xFF80E8C8, 0xFF80DEEA, 0xFF90CAF9, 0xFFB39DDB,
    };

    /** 默认渐变色池：两端都保持中高亮度，渐变走到哪一段都看得清 */
    public static final int[][] DEFAULT_GRADIENTS = {
            {0xFFFFD3A5, 0xFFFD6585},
            {0xFFA8FF78, 0xFF78FFD6},
            {0xFF89F7FE, 0xFF66A6FF},
            {0xFFE0C3FC, 0xFF8EC5FC},
            {0xFFFAD961, 0xFFF76B1C},
            {0xFFFF9A9E, 0xFFFECFEF},
            {0xFFD4FC79, 0xFF96E6A1},
            {0xFFFF6B6B, 0xFFFFD93D, 0xFF6BCB77, 0xFF4D96FF},
    };

    private static final Object LOCK = new Object();
    private static final Map<String, Typeface> FONT_CACHE = new HashMap<>();
    private static volatile DanmuStyle sCurrent;
    private static int sVersion;

    public final int version;
    public final int colorMode;
    /** 只给默认白色弹幕换色，保留发送者自己挑的颜色 */
    public final boolean keepCustomColor;
    public final int[] colors;
    private final Integer[] boxedColors;
    public final int[][] gradients;
    public final int gradientDirection;
    public final String font;
    public final boolean bold;
    public final int strokeStyle;
    /** 特效弹幕开关与各皮肤开关，和配色一起快照，设置页改动时 DanmuHelper 会 invalidate */
    public final boolean effectEnabled;
    public final int effectStep;
    public final boolean effectHeart;
    public final boolean effectBlossom;
    public final boolean effectBadge;
    public final boolean effectAurora;
    public final boolean effectCandy;
    public final boolean effectSword;
    private Typeface typeface;
    private boolean typefaceLoaded;

    private DanmuStyle(int version) {
        this.version = version;
        this.colorMode = DanmuHelper.useGradientColor() ? COLOR_GRADIENT
                : DanmuHelper.useRandomColor() ? COLOR_RANDOM : COLOR_ORIGINAL;
        this.keepCustomColor = DanmuHelper.keepCustomColor();
        this.colors = DanmuHelper.getColorPool();
        this.boxedColors = new Integer[colors.length];
        for (int i = 0; i < colors.length; i++) boxedColors[i] = colors[i];
        this.gradients = DanmuHelper.getGradientPool();
        this.gradientDirection = DanmuHelper.getGradientDirection();
        this.font = DanmuHelper.getFont();
        this.bold = DanmuHelper.isBold();
        this.strokeStyle = DanmuHelper.getStrokeStyle();
        this.effectEnabled = DanmuHelper.isEffectEnabled();
        this.effectStep = DanmuHelper.getEffectStep();
        this.effectHeart = DanmuHelper.effectHeart();
        this.effectBlossom = DanmuHelper.effectBlossom();
        this.effectBadge = DanmuHelper.effectBadge();
        this.effectAurora = DanmuHelper.effectAurora();
        this.effectCandy = DanmuHelper.effectCandy();
        this.effectSword = DanmuHelper.effectSword();
    }

    public static DanmuStyle current() {
        DanmuStyle style = sCurrent;
        if (style != null) return style;
        synchronized (LOCK) {
            if (sCurrent == null) sCurrent = new DanmuStyle(++sVersion);
            return sCurrent;
        }
    }

    /** DanmuHelper 的样式 setter 写完 Hawk 后调用，下一次 current() 重建快照 */
    public static void invalidate() {
        synchronized (LOCK) {
            sCurrent = null;
        }
    }

    /** 这条弹幕（按原色）是否要被换色 */
    public boolean recolors(int originalColor) {
        if (colorMode == COLOR_RANDOM && colors.length == 0) return false;
        if (colorMode == COLOR_GRADIENT && gradients.length == 0) return false;
        if (colorMode == COLOR_ORIGINAL) return false;
        return !keepCustomColor || (originalColor & 0x00FFFFFF) == 0x00FFFFFF;
    }

    /**
     * 色池颜色预先装箱：StyledCacheStuffer 把它存进 danmaku.tag，引擎复用缓存时用 == 比较 tag，
     * 同一个颜色必须是同一个对象。
     */
    public Integer boxedColor(int seed) {
        return boxedColors[seed % boxedColors.length];
    }

    public int[] pickGradient(int seed) {
        return gradients[seed % gradients.length];
    }

    /** 这条弹幕要用的颜色（Integer）或渐变（int[]）；保持原色返回 null */
    public Object pick(int originalColor, int index, CharSequence text) {
        if (!recolors(originalColor)) return null;
        int seed = seedOf(index, text);
        return colorMode == COLOR_GRADIENT ? pickGradient(seed) : boxedColor(seed);
    }

    /** 文字包围盒内的线性渐变；只有一个颜色时退化成纯色 */
    public Shader gradientShader(int[] stops, float left, float top, float right, float bottom) {
        int[] safe = stops.length >= 2 ? stops : new int[]{stops[0], stops[0]};
        if (gradientDirection == GRADIENT_VERTICAL) {
            return new LinearGradient(left, top, left, bottom, safe, null, Shader.TileMode.CLAMP);
        }
        return new LinearGradient(left, top, Math.max(right, left + 1f), top, safe, null, Shader.TileMode.CLAMP);
    }

    /** 当前字体（含粗体）；默认字体且不加粗时返回 null，交给引擎用系统默认 */
    public synchronized Typeface typeface() {
        if (!typefaceLoaded) {
            typeface = loadTypeface(font, bold);
            typefaceLoaded = true;
        }
        return typeface;
    }

    public static Typeface loadTypeface(String key, boolean bold) {
        Typeface base = loadBase(key == null ? FONT_DEFAULT : key);
        if (bold) return Typeface.create(base, Typeface.BOLD);
        return base;
    }

    private static Typeface loadBase(String key) {
        if (TextUtils.isEmpty(key)) return null;
        synchronized (FONT_CACHE) {
            if (FONT_CACHE.containsKey(key)) return FONT_CACHE.get(key);
        }
        Typeface loaded = null;
        try {
            if (key.startsWith(FONT_SYSTEM_PREFIX)) {
                loaded = Typeface.create(key.substring(FONT_SYSTEM_PREFIX.length()), Typeface.NORMAL);
            } else if (key.startsWith(FONT_FILE_PREFIX)) {
                File file = new File(key.substring(FONT_FILE_PREFIX.length()));
                if (file.isFile()) loaded = Typeface.createFromFile(file);
            }
        } catch (Throwable ignored) {
            loaded = null;
        }
        synchronized (FONT_CACHE) {
            FONT_CACHE.put(key, loaded);
        }
        return loaded;
    }

    /** 删除字体文件后清掉缓存，避免继续引用已删除的文件 */
    public static void forgetFont(String key) {
        synchronized (FONT_CACHE) {
            FONT_CACHE.remove(key);
        }
    }

    /** 每条弹幕的稳定种子：index 和文本混合后打散，相邻弹幕不会扎堆同一个颜色 */
    public static int seedOf(int index, CharSequence text) {
        int h = index * 0x9E3779B1 ^ (text == null ? 0 : text.toString().hashCode());
        h ^= h >>> 16;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        h *= 0xC2B2AE35;
        h ^= h >>> 16;
        return h & 0x7fffffff;
    }

    public static boolean isLight(int color) {
        double r = Color.red(color) / 255.0;
        double g = Color.green(color) / 255.0;
        double b = Color.blue(color) / 255.0;
        return 0.2126 * r + 0.7152 * g + 0.0722 * b > 0.6;
    }
}
