package com.github.tvbox.osc.util;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.util.AtomicFile;

import com.orhanobut.hawk.Hawk;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Device-local SAF authorizations. Backups contain configuration contents, never URI grants. */
public final class LocalConfigSources {
    public static final String SCRIPT_DIRECTORY = "CMVideo/cmvideo_sources";
    public static final String SCRIPT_CATALOG_NAME = "sources.json";
    public static final String SCRIPT_CATALOG_URL = "clan://localhost/" + SCRIPT_DIRECTORY + "/" + SCRIPT_CATALOG_NAME;
    /** 0.0.10 改名前的托管目录与聚合地址，只用于迁移旧数据。 */
    public static final String LEGACY_SCRIPT_DIRECTORY = "CMVideo/peekpro_sources";
    public static final String LEGACY_SCRIPT_CATALOG_URL =
            "clan://localhost/" + LEGACY_SCRIPT_DIRECTORY + "/" + SCRIPT_CATALOG_NAME;

    /**
     * 0.0.10 身份改名迁移（启动时 Hawk 就绪后调用一次）：旧存储键、旧托管目录、
     * 旧聚合接口地址全部搬到 CM Video 名字下，旧数据不丢。失败不拦启动，
     * 各读取处仍有旧键兜底。
     */
    public static void migrateLegacyIdentity() {
        try {
            migrateKey("koreplay_local_script_sources", "cmvideo_local_script_sources", String.class);
            String scripts = Hawk.get("cmvideo_local_script_sources", "");
            if (scripts != null && scripts.contains("peekpro_sources")) {
                Hawk.put("cmvideo_local_script_sources", scripts
                        .replace("/CMVideo/peekpro_sources/", "/CMVideo/cmvideo_sources/")
                        .replace("/Koreplay/peekpro_sources/", "/CMVideo/cmvideo_sources/"));
            }
            migrateKey("kp_cache_image_mb", "cmvideo_cache_image_mb", Integer.class);
            migrateKey("kp_cache_home_instant", "cmvideo_cache_home_instant", Boolean.class);
            migrateKey("kp_cache_auto_maintain", "cmvideo_cache_auto_maintain", Boolean.class);
            migrateKey("kp_cache_last_maintain", "cmvideo_cache_last_maintain", Long.class);
            migrateKey("kp_cache_last_clean", "cmvideo_cache_last_clean", Long.class);
            migrateKey("kp_cache_last_clean_bytes", "cmvideo_cache_last_clean_bytes", Long.class);
            migrateKey("kp_cache_stats_v1", "cmvideo_cache_stats_v1", String.class);
            migrateKey("danmaku_shell_base", "cmvideo_danmaku_base", String.class);
            migrateKey("remote_tvbox_host", HawkConfig.REMOTE_CMVIDEO, String.class);
            String apiUrl = Hawk.get(HawkConfig.API_URL, "");
            if (LEGACY_SCRIPT_CATALOG_URL.equals(apiUrl)) Hawk.put(HawkConfig.API_URL, SCRIPT_CATALOG_URL);
            migrateLineList(HawkConfig.API_LINE_LIST);
            migrateLineList(HawkConfig.API_HISTORY);
            migrateScriptDirectory();
        } catch (Throwable ignored) {
        }
    }

    private static <T> void migrateKey(String legacy, String current, Class<T> type) {
        if (!Hawk.contains(legacy)) return;
        T value = Hawk.get(legacy, null);
        Object existing = Hawk.contains(current) ? Hawk.get(current, null) : null;
        boolean empty = existing == null || (existing instanceof String
                && (((String) existing).trim().isEmpty() || "[]".equals(((String) existing).trim())));
        if (value != null && type.isInstance(value) && empty) Hawk.put(current, value);
        Hawk.delete(legacy);
    }

    private static void migrateLineList(String key) {
        ArrayList<String> lines = Hawk.get(key, new ArrayList<String>());
        if (lines == null || lines.isEmpty()) return;
        boolean changed = false;
        ArrayList<String> migrated = new ArrayList<>(lines.size());
        for (String line : lines) {
            String next = line == null ? null : line.replace(LEGACY_SCRIPT_CATALOG_URL, SCRIPT_CATALOG_URL);
            if (next != null && !next.equals(line)) changed = true;
            migrated.add(next);
        }
        if (changed) Hawk.put(key, migrated);
    }

    private static void migrateScriptDirectory() {
        File external = Environment.getExternalStorageDirectory();
        File current = new File(external, SCRIPT_DIRECTORY);
        for (String legacyPath : new String[]{LEGACY_SCRIPT_DIRECTORY, "Koreplay/peekpro_sources"}) {
            File legacy = new File(external, legacyPath);
            if (!legacy.isDirectory()) continue;
            if (!current.exists()) {
                if (current.getParentFile() != null) current.getParentFile().mkdirs();
                if (legacy.renameTo(current)) continue;
            }
            File[] files = legacy.listFiles();
            if (files == null) continue;
            if (!current.isDirectory() && !current.mkdirs()) continue;
            for (File file : files) {
                File target = new File(current, file.getName());
                if (file.isFile() && !target.exists()) file.renameTo(target);
            }
        }
    }

    public static final Object IO_LOCK = new Object();

    public static final class Source {
        public final File root;
        public final Uri uri;
        public final boolean tree;
        public final String entryName;
        public final boolean readThrough;

        private Source(File root, Uri uri, boolean tree, String entryName, boolean readThrough) {
            this.root = root;
            this.uri = uri;
            this.tree = tree;
            this.entryName = entryName;
            this.readThrough = readThrough;
        }
    }

    private LocalConfigSources() {}

    public static void register(Context context, File root, Uri uri, boolean tree, String entryName,
                                boolean readThrough) throws IOException {
        synchronized (IO_LOCK) {
            File metadata = metadata(context, root);
            if (!metadata.getParentFile().isDirectory() && !metadata.getParentFile().mkdirs()) {
                throw new IOException("无法保存本地配置的文件授权");
            }
            if (!"content".equals(uri.getScheme()) && !"file".equals(uri.getScheme())) {
                throw new IOException("不支持的本地配置地址");
            }
            AtomicFile atomic = new AtomicFile(metadata);
            FileOutputStream output = null;
            try {
                JSONObject value = new JSONObject().put("uri", uri.toString()).put("tree", tree)
                        .put("entry", entryName).put("readThrough", readThrough);
                output = atomic.startWrite();
                output.write(value.toString().getBytes(StandardCharsets.UTF_8));
                atomic.finishWrite(output);
            } catch (Exception error) {
                if (output != null) atomic.failWrite(output);
                throw new IOException("无法保存本地配置的文件授权", error);
            }
        }
    }

    public static void unregister(Context context, File root) throws IOException {
        synchronized (IO_LOCK) { new AtomicFile(metadata(context, root)).delete(); }
        // Other saved entries or features can share this URI grant. Never revoke it on draft cancellation.
    }

    public static List<Source> list(Context context) throws IOException {
        List<Source> result = new ArrayList<>();
        File[] files = new File(context.getNoBackupFilesDir(), "local_config_sources").listFiles();
        if (files == null) return result;
        File external = context.getExternalFilesDir(null);
        if (external == null) throw new IOException("应用存储不可用");
        for (File file : files) {
            if (!file.getName().endsWith(".json")) continue;
            String id = file.getName().substring(0, file.getName().length() - 5);
            if (!validId(id)) continue;
            File root = new File(new File(external, "local_configs"), id);
            if (root.isDirectory()) {
                Source source = read(context, root);
                if (source != null) result.add(source);
            }
        }
        return result;
    }

    public static Source find(Context context, String api) throws IOException {
        File file = fileForAddress(api);
        return file == null ? null : findFile(context, file);
    }

    /**
     * 本地脚本目录文件（自定义站源聚合、每个文件夹、每个单源各自一份）：
     * 改名/删除/同步都会在同一地址重写内容，绝不能读旧配置缓存，
     * 否则切走再切回，源名字等又变回旧样子。
     */
    public static boolean isScriptCatalog(String api) {
        if (api == null) return false;
        String url = api.trim();
        if (SCRIPT_CATALOG_URL.equals(url) || LEGACY_SCRIPT_CATALOG_URL.equals(url)) return true;
        for (String dir : new String[]{SCRIPT_DIRECTORY, LEGACY_SCRIPT_DIRECTORY}) {
            String prefix = "clan://localhost/" + dir + "/";
            if (url.startsWith(prefix)) {
                String name = url.substring(prefix.length());
                return (name.startsWith("folder-") || name.startsWith("single-"))
                        && name.endsWith(".json") && !name.contains("/");
            }
        }
        return false;
    }

    public static boolean isManaged(Context context, String api) {
        try { return find(context, api) != null; }
        catch (IOException error) { return true; } // Invalid metadata must not silently enable a stale cache.
    }

    public static boolean isLinked(Context context, String api) {
        try {
            Source source = find(context, api);
            return source != null && source.readThrough;
        } catch (IOException error) { return true; }
    }

    /** Null means an ordinary file/copy. A linked source that is inaccessible throws instead of using old bytes. */
    public static InputStream open(Context context, File requested) throws IOException {
        Source source = findFile(context, requested);
        if (source == null || !source.readThrough) return null;
        String relative = source.root.toPath().relativize(requested.getCanonicalFile().toPath()).toString()
                .replace(File.separatorChar, '/');
        try {
            Uri document;
            if (source.tree) {
                document = resolve(context, source.uri, relative);
            } else {
                if (!relative.equals(source.entryName)) throw new IOException("此文件未获授权，请重新选择完整配置文件夹");
                document = source.uri;
            }
            InputStream input = context.getContentResolver().openInputStream(document);
            if (input == null) throw new IOException("文件提供方无法打开原文件");
            return input;
        } catch (Exception error) {
            throw new IOException("无法读取关联的原文件，请检查文件是否被移动或重新选择授权：" + error.getMessage(), error);
        }
    }

    private static Uri resolve(Context context, Uri tree, String relative) throws IOException {
        Uri current = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
        for (String segment : relative.split("/", -1)) {
            if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) throw new IOException("配置资源路径无效");
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(current, DocumentsContract.getDocumentId(current));
            String found = null;
            try (Cursor cursor = context.getContentResolver().query(children, new String[] {
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME
            }, null, null, null)) {
                if (cursor == null) throw new IOException("无法读取配置文件夹");
                int idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID);
                int nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME);
                while (cursor.moveToNext()) {
                    if (segment.equals(cursor.getString(nameColumn))) {
                        if (found != null) throw new IOException("文件夹中存在重名资源");
                        found = cursor.getString(idColumn);
                    }
                }
            }
            if (found == null) throw new IOException("原文件夹内找不到资源：" + segment);
            current = DocumentsContract.buildDocumentUriUsingTree(tree, found);
        }
        return current;
    }

    private static Source findFile(Context context, File file) throws IOException {
        File external = context.getExternalFilesDir(null);
        if (external == null) return null;
        File directory = new File(external, "local_configs").getCanonicalFile();
        File canonical = file.getCanonicalFile();
        if (!canonical.toPath().startsWith(directory.toPath()) || canonical.equals(directory)) return null;
        String id = directory.toPath().relativize(canonical.toPath()).getName(0).toString();
        if (!validId(id)) return null;
        return read(context, new File(directory, id));
    }

    private static Source read(Context context, File root) throws IOException {
        synchronized (IO_LOCK) {
            AtomicFile file = new AtomicFile(metadata(context, root));
            if (!file.getBaseFile().exists()) return null;
            try {
                JSONObject value = new JSONObject(new String(file.readFully(), StandardCharsets.UTF_8));
                return new Source(root.getCanonicalFile(), Uri.parse(value.getString("uri")),
                        value.getBoolean("tree"), value.getString("entry"), value.getBoolean("readThrough"));
            } catch (Exception error) { throw new IOException("本地配置的授权记录损坏，请重新选择原文件", error); }
        }
    }

    private static File metadata(Context context, File root) throws IOException {
        File external = context.getExternalFilesDir(null);
        if (external == null || !validId(root.getName()) || Files.isSymbolicLink(root.toPath()) ||
                !root.getCanonicalFile().getParentFile().equals(new File(external, "local_configs").getCanonicalFile())) {
            throw new IOException("本地配置包路径无效");
        }
        return new File(new File(context.getNoBackupFilesDir(), "local_config_sources"), root.getName() + ".json");
    }

    private static boolean validId(String value) {
        try { return UUID.fromString(value).toString().equals(value); }
        catch (IllegalArgumentException error) { return false; }
    }

    private static File fileForAddress(String address) {
        if (address == null) return null;
        Uri uri = Uri.parse(address.replaceFirst("^img\\+", "").split(";md5;|;pk;", 2)[0]);
        String path = uri.getPath();
        if (path == null) return null;
        if ("clan".equals(uri.getScheme()) && "localhost".equals(uri.getHost())) {
            return new File(Environment.getExternalStorageDirectory(), path.replaceFirst("^/+", ""));
        }
        if ("file".equals(uri.getScheme())) return new File(path);
        if (("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) &&
                ("127.0.0.1".equals(uri.getHost()) || "localhost".equals(uri.getHost())) && path.startsWith("/file/")) {
            return new File(Environment.getExternalStorageDirectory(), path.substring(6));
        }
        return null;
    }
}
