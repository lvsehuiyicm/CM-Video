package com.github.tvbox.osc.util;

import android.net.Uri;
import android.text.TextUtils;

import com.github.tvbox.osc.base.App;
import com.github.tvbox.osc.bean.ProxyRule;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * 用户自己填的应用代理（http / socks5，可带账号密码）+ 旧壳子的代理播放模板。
 *
 * <p>存应用私有文件、不进 Hawk：备份打包的是 shared_prefs 和资产目录，
 * 这个文件不在里面，代理地址和密码不会进备份，也从不打日志。
 *
 * <p>生效方式：规则挂进 OkGoHelper 的共享 OkProxySelector。源请求、解析、
 * 弹幕、EXO 播放流本来就走这个选择器；选择器同时设为系统默认，
 * HttpURLConnection 路径（图片 Ktor 引擎、解析测试）也跟着走。
 * 接口配置自带的主机代理规则（蜜蜂那类）优先命中，没命中的才走应用代理，
 * 两边不冲突。IJK 内核单独喂 http_proxy 选项。
 */
public final class AppProxy {

    public static final String DEFAULT_PROXY_PLAY_TEMPLATE =
            "{host}/unified-proxy/proxy?form=base64&auth=drpys&url={url_b64}&headers={headers_b64}&type={type}";

    private static volatile boolean enabled;
    private static volatile String url = "";
    private static volatile boolean proxyPlayEnabled;
    private static volatile String proxyPlayTemplate = DEFAULT_PROXY_PLAY_TEMPLATE;
    private static volatile boolean loaded;

    private AppProxy() {
    }

    private static File storeFile() {
        return new File(App.getInstance().getFilesDir(), "cmvideo_app_proxy.json");
    }

    public static synchronized void load() {
        if (loaded) return;
        loaded = true;
        try {
            File file = storeFile();
            if (!file.exists()) return;
            byte[] bytes = new byte[(int) file.length()];
            try (FileInputStream in = new FileInputStream(file)) {
                int read = in.read(bytes);
                if (read <= 0) return;
            }
            JSONObject json = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            url = normalize(json.optString("url", ""));
            enabled = json.optBoolean("enabled", false) && !url.isEmpty();
            proxyPlayEnabled = json.optBoolean("proxyPlayEnabled", false);
            String template = json.optString("proxyPlayTemplate", "");
            proxyPlayTemplate = template.trim().isEmpty() ? DEFAULT_PROXY_PLAY_TEMPLATE : template.trim();
        } catch (Throwable ignored) {
            enabled = false;
            url = "";
        }
    }

    private static synchronized void save() {
        try {
            JSONObject json = new JSONObject();
            json.put("enabled", enabled);
            json.put("url", url);
            json.put("proxyPlayEnabled", proxyPlayEnabled);
            json.put("proxyPlayTemplate", proxyPlayTemplate);
            try (FileOutputStream out = new FileOutputStream(storeFile())) {
                out.write(json.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable ignored) {
        }
    }

    /** 校验并规范化：只认 http / socks / socks5，host 和端口必须有；不合格返回空串。 */
    public static String normalize(String raw) {
        if (raw == null) return "";
        String text = raw.trim();
        if (text.isEmpty()) return "";
        if (!text.contains("://")) text = "http://" + text;
        Uri uri = Uri.parse(text);
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        if (!scheme.equals("http") && !scheme.equals("socks") && !scheme.equals("socks5")) return "";
        if (TextUtils.isEmpty(uri.getHost()) || uri.getPort() <= 0 || uri.getPort() > 65535) return "";
        return text;
    }

    public static boolean isEnabled() {
        load();
        return enabled;
    }

    public static String url() {
        load();
        return url;
    }

    /** 当前生效的应用代理地址（开关关或没填返回空），IJK 选项用。 */
    public static String activeUrl() {
        return isEnabled() ? url : "";
    }

    public static synchronized void set(boolean on, String rawUrl) {
        load();
        url = normalize(rawUrl);
        enabled = on && !url.isEmpty();
        save();
        apply();
    }

    public static boolean isProxyPlayEnabled() {
        load();
        return proxyPlayEnabled;
    }

    public static String proxyPlayTemplate() {
        load();
        return proxyPlayTemplate;
    }

    public static synchronized void setProxyPlay(boolean on, String template) {
        load();
        proxyPlayEnabled = on;
        proxyPlayTemplate = template == null || template.trim().isEmpty()
                ? DEFAULT_PROXY_PLAY_TEMPLATE : template.trim();
        save();
    }

    /** 把当前设置挂进共享选择器；开关关就摘掉，立刻直连。 */
    public static void apply() {
        load();
        ProxyRule rule = enabled && !url.isEmpty() ? ProxyRule.global(url) : null;
        OkGoHelper.proxySelector().setAppProxy(rule);
        com.github.catvod.net.OkHttp.reset();
    }
}
