package com.github.catvod.crawler.js;

import android.text.TextUtils;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.annotations.SerializedName;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class Req {

    @SerializedName("buffer")
    private Integer buffer;
    @SerializedName("redirect")
    private Integer redirect;
    @SerializedName("timeout")
    private JsonElement timeout;
    @SerializedName("postType")
    private String postType;
    @SerializedName("method")
    private String method;
    @SerializedName("body")
    private String body;
    @SerializedName("bodyBase64")
    private String bodyBase64;
    @SerializedName("data")
    private JsonElement data;
    @SerializedName("headers")
    private JsonElement headers;
    @SerializedName("stream")
    private JsonElement stream;

    public static Req objectFrom(String json) {
        return new Gson().fromJson(json, Req.class);
    }

    public int getBuffer() {
        return buffer == null ? 0 : buffer;
    }

    public Integer getRedirect() {
        return redirect == null ? 1 : redirect;
    }

    public Integer getTimeout() {
        int[] values = timeouts();
        return values.length == 0 ? 10000 : values[values.length - 1];
    }

    /** 源里是否显式写了 timeout */
    public boolean hasTimeout() {
        return timeouts().length > 0;
    }

    /** timeout 支持数字或 [连接, 读取] 数组 */
    public int getConnectTimeout() {
        int[] values = timeouts();
        return values.length == 0 ? 10000 : values[0];
    }

    public int getReadTimeout() {
        return getTimeout();
    }

    private int[] timeouts() {
        try {
            if (timeout == null || timeout.isJsonNull()) return new int[0];
            if (timeout.isJsonArray()) {
                List<Integer> list = new java.util.ArrayList<>();
                for (JsonElement element : timeout.getAsJsonArray()) {
                    if (element != null && !element.isJsonNull()) list.add(element.getAsInt());
                }
                int[] values = new int[list.size()];
                for (int i = 0; i < list.size(); i++) values[i] = list.get(i);
                return values;
            }
            return new int[]{timeout.getAsInt()};
        } catch (Throwable th) {
            return new int[0];
        }
    }

    public String getPostType() {
        return TextUtils.isEmpty(postType) ? "json" : postType;
    }

    public String getMethod() {
        return TextUtils.isEmpty(method) ? "get" : method;
    }

    public String getBody() {
        return body;
    }

    public String getBodyBase64() {
        return bodyBase64;
    }

    public JsonElement getData() {
        return data;
    }

    /** buffer:3 时把响应体写进这个 JSFile */
    public int getStreamId() {
        try {
            if (stream == null || !stream.isJsonObject()) return 0;
            JsonElement id = stream.getAsJsonObject().get("id");
            return id == null || id.isJsonNull() ? 0 : id.getAsInt();
        } catch (Throwable th) {
            return 0;
        }
    }

    private JsonElement getHeaders() {
        return headers;
    }
    
    public boolean isRedirect() {
        return getRedirect() == 1;
    }

    public Map<String, String> getHeader() {
        return Json.toMap(getHeaders());
    }

    public String getCharset() {
        Map<String, String> header = getHeader();
        List<String> keys = Arrays.asList("Content-Type", "content-type");
        for (String key : keys) if (header.containsKey(key)) return getCharset(Objects.requireNonNull(header.get(key)));
        return "UTF-8";
    }

    private String getCharset(String value) {
        for (String text : value.split(";")) if (text.contains("charset=")) return text.split("=")[1];
        return "UTF-8";
    }
}