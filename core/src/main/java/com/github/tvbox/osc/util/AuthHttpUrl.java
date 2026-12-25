package com.github.tvbox.osc.util;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.Credentials;
import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.Response;

/**
 * 在线接口地址处理：链接里带账号密码（https://账号:密码@主机/路径）时，
 * OkHttp 不会自动发 Basic Auth，必须自己抽出来加 Authorization 头；
 * 路径里的中文等非 ASCII 字符要百分号编码，服务器才认。
 * 账号本身可能是邮箱（含 @），所以以 authority 段里最后一个 @ 为界。
 */
public final class AuthHttpUrl {
    private AuthHttpUrl() {
    }

    public static final class Parsed {
        /** 去掉账号密码、路径已编码的地址，可直接给 OkHttp。 */
        public final String cleanUrl;
        public final String username;
        public final String password;

        public Parsed(String cleanUrl, String username, String password) {
            this.cleanUrl = cleanUrl;
            this.username = username;
            this.password = password;
        }

        public boolean hasAuth() {
            return username != null && !username.isEmpty();
        }

        public String authorizationHeader() {
            return hasAuth() ? Credentials.basic(username, password == null ? "" : password) : null;
        }

        /** 把账号密码按编码形式塞回地址，供配置里相对路径拼成完整地址时保留认证。 */
        public String withAuthUrl() {
            if (!hasAuth()) return cleanUrl;
            int schemeEnd = cleanUrl.indexOf("://");
            if (schemeEnd < 0) return cleanUrl;
            String userInfo = encodeUserInfo(username)
                    + (password == null ? "" : ":" + encodeUserInfo(password));
            return cleanUrl.substring(0, schemeEnd + 3) + userInfo + "@" + cleanUrl.substring(schemeEnd + 3);
        }

        public boolean isDirectory() {
            String path = cleanUrl;
            int q = path.indexOf('?');
            if (q >= 0) path = path.substring(0, q);
            int schemeEnd = path.indexOf("://");
            int slash = schemeEnd >= 0 ? path.indexOf('/', schemeEnd + 3) : -1;
            if (slash < 0) return true;
            return path.endsWith("/");
        }
    }

    /**
     * 全局拦截器：请求地址里带账号密码时转成 Authorization 头并把账号密码
     * 从地址里摘掉（日志里也不会出现）。源脚本、ext、jar、模块导入都走
     * OkHttp/OkGo，挂在默认 client 上一处覆盖全部。
     */
    public static Interceptor interceptor() {
        return chain -> {
            Request request = chain.request();
            okhttp3.HttpUrl url = request.url();
            String username = url.username();
            if (username == null || username.isEmpty()
                    || request.header("Authorization") != null) {
                return chain.proceed(request);
            }
            Request.Builder builder = request.newBuilder()
                    .url(url.newBuilder().username("").password("").build())
                    .header("Authorization", Credentials.basic(username, url.password()));
            return chain.proceed(builder.build());
        };
    }

    /** 日志脱敏：去掉地址里的账号密码。 */
    public static String redact(String raw) {
        if (raw == null) return "";
        Parsed parsed = parse(raw);
        return parsed.hasAuth() ? parsed.cleanUrl : raw;
    }

    public static Parsed parse(String raw) {
        if (raw == null) return new Parsed("", null, null);
        String url = raw.trim();
        int schemeEnd = url.indexOf("://");
        if (schemeEnd < 0) return new Parsed(url, null, null);
        String scheme = url.substring(0, schemeEnd).toLowerCase();
        if (!scheme.equals("http") && !scheme.equals("https")) {
            return new Parsed(url, null, null);
        }
        int authorityStart = schemeEnd + 3;
        int authorityEnd = url.length();
        for (int i = authorityStart; i < url.length(); i++) {
            char c = url.charAt(i);
            if (c == '/' || c == '?' || c == '#') {
                authorityEnd = i;
                break;
            }
        }
        String authority = url.substring(authorityStart, authorityEnd);
        int at = authority.lastIndexOf('@');
        String username = null;
        String password = null;
        String hostPart = authority;
        if (at >= 0) {
            String userInfo = authority.substring(0, at);
            hostPart = authority.substring(at + 1);
            int colon = userInfo.indexOf(':');
            if (colon >= 0) {
                username = percentDecode(userInfo.substring(0, colon));
                password = percentDecode(userInfo.substring(colon + 1));
            } else {
                username = percentDecode(userInfo);
                password = "";
            }
        }
        String rest = url.substring(authorityEnd);
        int hash = rest.indexOf('#');
        if (hash >= 0) rest = rest.substring(0, hash);
        String clean = scheme + "://" + hostPart + encodePathAndQuery(rest);
        return new Parsed(clean, username, password);
    }

    /** 中文、空格等编码成百分号形式；已经是 %XX 的不重复编码。 */
    static String encodePathAndQuery(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '%' && i + 2 < s.length() && isHex(s.charAt(i + 1)) && isHex(s.charAt(i + 2))) {
                out.append(s, i, i + 3);
                i += 2;
            } else if (c <= 0x20 || c > 0x7E || c == '"' || c == '<' || c == '>' || c == '\\'
                    || c == '^' || c == '`' || c == '{' || c == '|' || c == '}') {
                appendPercentEncoded(out, c);
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static String encodeUserInfo(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (isUnreserved(c) || c == '!' || c == '$' || c == '&' || c == '\'' || c == '('
                    || c == ')' || c == '*' || c == '+' || c == ',' || c == ';' || c == '=') {
                out.append(c);
            } else {
                appendPercentEncoded(out, c);
            }
        }
        return out.toString();
    }

    private static boolean isUnreserved(char c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                || c == '-' || c == '.' || c == '_' || c == '~';
    }

    private static boolean isHex(char c) {
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }

    private static void appendPercentEncoded(StringBuilder out, char c) {
        byte[] bytes = String.valueOf(c).getBytes(StandardCharsets.UTF_8);
        for (byte b : bytes) {
            out.append('%');
            out.append(Character.toUpperCase(Character.forDigit((b >> 4) & 0xF, 16)));
            out.append(Character.toUpperCase(Character.forDigit(b & 0xF, 16)));
        }
    }

    /** 只解 %XX，+ 保持原样（账号密码里的 + 不是空格）。 */
    static String percentDecode(String s) {
        if (s == null || s.indexOf('%') < 0) return s;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '%' && i + 2 < s.length() && isHex(s.charAt(i + 1)) && isHex(s.charAt(i + 2))) {
                bytes.write(Integer.parseInt(s.substring(i + 1, i + 3), 16));
                i += 2;
            } else {
                byte[] b = String.valueOf(c).getBytes(StandardCharsets.UTF_8);
                bytes.write(b, 0, b.length);
            }
        }
        return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }

    private static final Pattern HREF_PATTERN =
            Pattern.compile("<[^>]*:?href[^>]*>([^<]+)</[^>]*:?href\\s*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_HREF_PATTERN =
            Pattern.compile("href\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);

    /** 从 WebDAV PROPFIND 的 XML 里抽 href；抽不到再按 HTML 目录列表抽。 */
    public static List<String> extractHrefs(String body) {
        List<String> hrefs = new ArrayList<>();
        if (body == null) return hrefs;
        Matcher m = HREF_PATTERN.matcher(body);
        while (m.find()) hrefs.add(xmlUnescape(m.group(1).trim()));
        if (hrefs.isEmpty()) {
            Matcher h = HTML_HREF_PATTERN.matcher(body);
            while (h.find()) hrefs.add(xmlUnescape(h.group(1).trim()));
        }
        return hrefs;
    }

    private static String xmlUnescape(String s) {
        return s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&apos;", "'");
    }

    /**
     * 在目录列表里挑配置 json：优先和目录同名的（Satan 目录 → satan.json），
     * 其次 config/api/index/main.json，直播类名字靠后，其余取名字最短的。
     * 返回可直接请求的完整地址（已编码、不带账号密码），找不到返回 null。
     */
    public static String pickConfigJson(String directoryCleanUrl, List<String> hrefs) {
        String dirName = "";
        String path = directoryCleanUrl;
        int q = path.indexOf('?');
        if (q >= 0) path = path.substring(0, q);
        String trimmed = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        int slash = trimmed.lastIndexOf('/');
        if (slash >= 0) dirName = percentDecode(trimmed.substring(slash + 1));

        String best = null;
        int bestScore = Integer.MIN_VALUE;
        for (String href : hrefs) {
            if (href == null || href.isEmpty()) continue;
            String resolved = resolveHref(directoryCleanUrl, href);
            if (resolved == null) continue;
            String name = fileNameOf(resolved);
            if (name == null || !name.toLowerCase().endsWith(".json")) continue;
            int score = 0;
            String lower = name.toLowerCase();
            if (!dirName.isEmpty() && lower.equals(dirName.toLowerCase() + ".json")) score += 100;
            if (lower.equals("config.json") || lower.equals("api.json")
                    || lower.equals("index.json") || lower.equals("main.json")) score += 80;
            if (lower.contains("live") || name.contains("直播")) score -= 50;
            score -= name.length();
            if (score > bestScore) {
                bestScore = score;
                best = resolved;
            }
        }
        return best;
    }

    private static String fileNameOf(String url) {
        String path = url;
        int q = path.indexOf('?');
        if (q >= 0) path = path.substring(0, q);
        if (path.endsWith("/")) return null;
        int slash = path.lastIndexOf('/');
        String name = slash >= 0 ? path.substring(slash + 1) : path;
        return percentDecode(name);
    }

    /** href 可能是绝对路径、完整地址或相对文件名，统一拼成完整地址并编码。 */
    public static String resolveHref(String baseCleanUrl, String href) {
        String h = href.trim();
        if (h.isEmpty() || h.equals(".") || h.equals("..") || h.startsWith("#")
                || h.toLowerCase().startsWith("javascript:")) {
            return null;
        }
        if (h.toLowerCase().startsWith("http://") || h.toLowerCase().startsWith("https://")) {
            return parse(h).cleanUrl;
        }
        int schemeEnd = baseCleanUrl.indexOf("://");
        if (schemeEnd < 0) return null;
        int authorityEnd = baseCleanUrl.indexOf('/', schemeEnd + 3);
        String origin = authorityEnd >= 0 ? baseCleanUrl.substring(0, authorityEnd) : baseCleanUrl;
        if (h.startsWith("/")) {
            return origin + encodePathAndQuery(h);
        }
        String base = baseCleanUrl;
        int q = base.indexOf('?');
        if (q >= 0) base = base.substring(0, q);
        if (!base.endsWith("/")) {
            int s = base.lastIndexOf('/');
            base = s >= 0 ? base.substring(0, s + 1) : base + "/";
        }
        return base + encodePathAndQuery(h);
    }
}
