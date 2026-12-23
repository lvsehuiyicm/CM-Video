package com.github.catvod.crawler.js;

import androidx.annotation.Keep;

import com.github.tvbox.osc.base.App;
import com.whl.quickjs.wrapper.Function;
import com.whl.quickjs.wrapper.JSArray;
import com.whl.quickjs.wrapper.JSObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** JS 源里的本地文件对象：new JSFile('xx/xx.ts') */
public class JsFile {

    private static final Map<Integer, JsFile> live = new ConcurrentHashMap<>();
    private static final AtomicInteger ids = new AtomicInteger();

    private final int id = ids.incrementAndGet();
    private final File file;
    private OutputStream out;

    public JsFile(String path) {
        this.file = resolve(path);
        live.put(id, this);
        file.getParentFile().mkdirs();
    }

    public static JsFile find(int id) {
        return live.get(id);
    }

    public int getId() {
        return id;
    }

    /** 相对路径落在缓存目录下，绝对路径不在允许范围内时同样落缓存目录 */
    private static File resolve(String path) {
        String clean = path == null ? "" : path.replace('\\', '/');
        while (clean.startsWith("/")) clean = clean.substring(1);
        File root = new File(App.getInstance().getCacheDir(), "jsfile");
        File target = new File(root, clean);
        try {
            String rootPath = root.getCanonicalPath();
            if (!target.getCanonicalPath().startsWith(rootPath)) target = new File(root, new File(clean).getName());
        } catch (Exception e) {
            target = new File(root, new File(clean).getName());
        }
        return target;
    }

    @Keep
    @Function
    public String name() {
        return file.getName();
    }

    @Keep
    @Function
    public boolean exist() {
        return file.exists();
    }

    @Keep
    @Function
    public long size() {
        return file.exists() ? file.length() : 0;
    }

    @Keep
    @Function
    public boolean open(String mode) {
        try {
            close();
            boolean append = "a".equals(mode);
            out = new FileOutputStream(file, append);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @Keep
    @Function
    public boolean close() {
        try {
            if (out != null) out.close();
            out = null;
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @Keep
    @Function
    public boolean delete() {
        close();
        return file.delete();
    }

    @Keep
    @Function
    public boolean write(Object data) {
        try {
            byte[] bytes = toBytes(data);
            if (bytes == null) return false;
            if (out == null) open("a");
            if (out == null) return false;
            out.write(bytes);
            out.flush();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** 读文本，二进制源一般不用 */
    @Keep
    @Function
    public String read() {
        try {
            java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
            InputStream input = new java.io.FileInputStream(file);
            byte[] chunk = new byte[8192];
            int read;
            while ((read = input.read(chunk)) != -1) buffer.write(chunk, 0, read);
            input.close();
            return new String(buffer.toByteArray(), "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    @Keep
    @Function
    public boolean rename(String target) {
        try {
            close();
            return file.renameTo(resolve(target));
        } catch (Exception e) {
            return false;
        }
    }

    public void writeBytes(byte[] bytes) {
        try {
            if (out == null) open("a");
            if (out == null) return;
            out.write(bytes);
            out.flush();
        } catch (Exception ignored) {
        }
    }

    private static byte[] toBytes(Object data) {
        if (data == null) return null;
        if (data instanceof String) return ((String) data).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (data instanceof JSArray) {
            JSArray array = (JSArray) data;
            int length = array.length();
            byte[] bytes = new byte[length];
            for (int i = 0; i < length; i++) bytes[i] = (byte) ((Number) array.get(i)).intValue();
            return bytes;
        }
        if (data instanceof JSObject) {
            JSObject object = (JSObject) data;
            Object buffer = object.getProperty("buffer");
            if (buffer != null) return toBytes(buffer);
        }
        return String.valueOf(data).getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    public static void copy(InputStream input, int id) {
        JsFile handle = find(id);
        if (handle == null) return;
        try {
            handle.open("a");
            byte[] buffer = new byte[16384];
            int read;
            while ((read = input.read(buffer)) != -1) handle.writeBytes(java.util.Arrays.copyOf(buffer, read));
            handle.close();
        } catch (Exception ignored) {
        }
    }
}
