package xyz.doikki.videoplayer.exo;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.HttpUtil;
import androidx.media3.datasource.TransferListener;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.CacheSpan;
import androidx.media3.datasource.cache.ContentMetadata;
import androidx.media3.datasource.cache.NoOpCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.exoplayer.source.WrappingMediaSource;

import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import okhttp3.HttpUrl;

/** Playback-through MP4 cache shared by all IMDb previews and VOD sessions in this process. */
public final class ImdbTrailerMediaCache {
    public static final String DIRECTORY = "cmvideo_cache/imdb_trailer_media";
    public static final String OFFLINE_MP4_FORMAT = "video/mp4; imdb-cache-only";
    private static final String OFFLINE_FRAGMENT = "imdb-trailer-cache";
    private static ImdbTrailerMediaCache shared;
    private final File directory;
    private SimpleCache cache;
    private final Map<String, Integer> users = new HashMap<>();
    private final Set<String> pendingRemoval = new HashSet<>();

    ImdbTrailerMediaCache(File directory) {
        this.directory = directory;
    }

    static synchronized ImdbTrailerMediaCache get(Context context) {
        if (shared == null) shared = new ImdbTrailerMediaCache(new File(context.getNoBackupFilesDir(), DIRECTORY));
        return shared;
    }

    /** Stable, persistable representation of an IMDb MP4. The original signed URL stays in memory. */
    @Nullable
    public static String keyFor(String url, @Nullable String mimeType) {
        HttpUrl parsed = HttpUrl.parse(url);
        if (parsed == null || !parsed.isHttps() || parsed.port() != 443
                || !parsed.host().endsWith(".media-imdb.com") || parsed.encodedPath().equals("/")
                || !parsed.encodedUsername().isEmpty() || !parsed.encodedPassword().isEmpty()) return null;
        boolean mp4 = parsed.encodedPath().toLowerCase(Locale.ROOT).endsWith(".mp4");
        if (mimeType != null && !mimeType.trim().isEmpty()) {
            String type = mimeType.split(";", 2)[0].trim();
            mp4 = type.equalsIgnoreCase("video/mp4") || type.equalsIgnoreCase("mp4");
        }
        if (!mp4 && !OFFLINE_FRAGMENT.equals(parsed.fragment())) return null;
        return parsed.newBuilder().query(null).fragment(null).build().toString();
    }

    private synchronized SimpleCache store() {
        if (cache == null) {
            // Keep the index beside the spans so the host can account for and remove this cache
            // even after the optional Media3 plugin is uninstalled.
            cache = new SimpleCache(directory,
                    new NoOpCacheEvictor(), null, null, false, true);
        }
        return cache;
    }

    @Nullable
    private SimpleCache existing() {
        return cache != null || directory.isDirectory() ? store() : null;
    }

    /** Call on an IO thread, with a signed URL or the stored key. A hit is strictly cache-only. */
    @Nullable
    public static String completePlaybackUrl(Context context, String urlOrKey) {
        return get(context).completePlaybackUrl(urlOrKey);
    }

    @Nullable
    synchronized String completePlaybackUrl(String urlOrKey) {
        String key = keyFor(urlOrKey, "video/mp4");
        if (key == null || pendingRemoval.contains(key)) return null;
        return completeLength(key) > 0 ? key + "#" + OFFLINE_FRAGMENT : null;
    }

    /** All complete renditions of this video, largest first. Run on an IO thread. */
    public static List<String> completeSources(Context context, String videoId) {
        return get(context).completeSources(videoId);
    }

    synchronized List<String> completeSources(String videoId) {
        if (!videoId.matches("vi[0-9]+")) return Collections.emptyList();
        SimpleCache existing = existing();
        if (existing == null) return Collections.emptyList();
        Map<String, Long> sizes = new HashMap<>();
        for (String key : existing.getKeys()) {
            HttpUrl url = HttpUrl.parse(key);
            if (url == null || !videoId.equals(url.pathSegments().get(0)) || pendingRemoval.contains(key)) continue;
            long length = completeLength(key);
            if (length > 0) sizes.put(key, length);
        }
        List<String> keys = new ArrayList<>(sizes.keySet());
        Collections.sort(keys, (a, b) -> {
            int order = Long.compare(sizes.get(b), sizes.get(a));
            return order != 0 ? order : a.compareTo(b);
        });
        List<String> urls = new ArrayList<>(keys.size());
        for (String key : keys) urls.add(key + "#" + OFFLINE_FRAGMENT);
        return urls;
    }

    private synchronized long completeLength(String key) {
        SimpleCache existing = existing();
        if (existing == null) return 0;
        synchronized (existing) {
            long length = ContentMetadata.getContentLength(existing.getContentMetadata(key));
            if (length <= 0 || !existing.isCached(key, 0, length)) return 0;
            for (CacheSpan span : existing.getCachedSpans(key)) {
                if (span.file == null || span.file.length() != span.length) return 0;
            }
            return length;
        }
    }

    public static final class Usage {
        public final long bytes;
        public final int items;

        private Usage(long bytes, int items) {
            this.bytes = bytes;
            this.items = items;
        }
    }

    public static Usage usage(Context context) {
        return get(context).usage();
    }

    synchronized Usage usage() {
        SimpleCache existing = existing();
        if (existing == null) return new Usage(0, 0);
        int items = 0;
        for (String key : existing.getKeys()) {
            if (!existing.getCachedSpans(key).isEmpty()) items++;
        }
        return new Usage(existing.getCacheSpace(), items);
    }

    /** Returns bytes actually freed now. An active entry is removed after its last reader/writer. */
    public static long clear(Context context) {
        return get(context).clear();
    }

    synchronized long clear() {
        pendingRemoval.addAll(users.keySet());
        SimpleCache existing = existing();
        if (existing == null) return 0;
        synchronized (existing) {
            long before = existing.getCacheSpace();
            for (String key : existing.getKeys()) {
                if (!users.containsKey(key)) existing.removeResource(key);
            }
            long freed = before - existing.getCacheSpace();
            discardEmptyStore();
            return freed;
        }
    }

    // Only explicit cleanup removes the index. Idle factories acquire a fresh store on open().
    private void discardEmptyStore() {
        if (users.isEmpty() && cache != null && cache.getCacheSpace() == 0) {
            cache.release();
            cache = null;
            SimpleCache.delete(directory, null);
        }
    }

    private synchronized void retain(String key) {
        Integer count = users.get(key);
        users.put(key, count == null ? 1 : count + 1);
    }

    private synchronized void release(String key) {
        int count = users.get(key);
        if (count > 1) {
            users.put(key, count - 1);
        } else {
            users.remove(key);
            if (pendingRemoval.remove(key) && cache != null) {
                cache.removeResource(key);
                discardEmptyStore();
            }
        }
    }

    MediaSource mediaSource(String key, Uri requestUri, DataSource.Factory http, boolean offline) {
        DataSource.Factory factory = playbackFactory(key, requestUri, http, offline);
        MediaSource child = new ProgressiveMediaSource.Factory(factory).createMediaSource(MediaItem.fromUri(key));
        // Hold the entry across pauses, seeks and range reopens, including when entirely offline.
        return new WrappingMediaSource(child) {
            private boolean retained;

            @Override protected void prepareSourceInternal() {
                retain(key);
                retained = true;
                super.prepareSourceInternal();
            }

            @Override protected void releaseSourceInternal() {
                try {
                    super.releaseSourceInternal();
                } finally {
                    if (retained) release(key);
                    retained = false;
                }
            }
        };
    }

    static boolean cacheOnly(Uri uri, @Nullable String format) {
        return OFFLINE_FRAGMENT.equals(uri.getFragment()) || OFFLINE_MP4_FORMAT.equals(format);
    }

    DataSource.Factory playbackFactory(String key, Uri requestUri, DataSource.Factory http, boolean offline) {
        Uri canonical = Uri.parse(key);
        DataSource.Factory upstream = offline ? null : () -> new DataSource() {
            private final DataSource transport = http.createDataSource();
            private long remaining;

            @Override public long open(DataSpec spec) throws IOException {
                DataSpec signed = spec.withUri(requestUri).withAdditionalHeaders(
                        Collections.singletonMap("Cache-Control", "no-store"));
                remaining = transport.open(signed);
                for (Map.Entry<String, List<String>> header : transport.getResponseHeaders().entrySet()) {
                    if (!"Content-Range".equalsIgnoreCase(header.getKey()) || header.getValue().isEmpty()) continue;
                    // A 206 response may contain only a prefix of the requested range. Media3
                    // must never mistake the size of that response for the size of the MP4.
                    long total = HttpUtil.getDocumentSize(header.getValue().get(0));
                    if (total < spec.position) throw new IOException("Unknown IMDb MP4 range size");
                    remaining = total - spec.position;
                    if (spec.length != C.LENGTH_UNSET) remaining = Math.min(remaining, spec.length);
                    break;
                }
                return remaining;
            }

            @Override public int read(byte[] buffer, int offset, int length) throws IOException {
                int count = transport.read(buffer, offset, length);
                if (count == C.RESULT_END_OF_INPUT && remaining > 0) {
                    throw new EOFException("Incomplete IMDb MP4 range");
                }
                if (count > 0 && remaining != C.LENGTH_UNSET) remaining -= count;
                return count;
            }

            // CacheDataSource persists the final URI reported by the transport on redirects.
            @Override public Uri getUri() { return canonical; }
            @Override public void close() throws IOException { transport.close(); }
            @Override public void addTransferListener(TransferListener listener) { transport.addTransferListener(listener); }
            @Override public Map<String, List<String>> getResponseHeaders() { return transport.getResponseHeaders(); }
        };
        return () -> new CacheReader(key, offline, upstream);
    }

    // Media3 cancels loaders asynchronously. Keep the entry until the final close has committed
    // its span, even if the MediaSource has already released its own reference.
    private final class CacheReader implements DataSource {
        private final String key;
        private final boolean offline;
        @Nullable private final DataSource.Factory upstream;
        private final List<TransferListener> listeners = new ArrayList<>();
        @Nullable private CacheDataSource delegate;
        private boolean retained;

        CacheReader(String key, boolean offline, @Nullable DataSource.Factory upstream) {
            this.key = key;
            this.offline = offline;
            this.upstream = upstream;
        }

        @Override public long open(DataSpec spec) throws IOException {
            retain(key);
            retained = true;
            if (offline && completeLength(key) <= 0) throw new IOException("Incomplete IMDb trailer cache entry");
            delegate = new CacheDataSource.Factory()
                    .setCache(store())
                    .setCacheKeyFactory(unused -> key)
                    .setFlags(CacheDataSource.FLAG_BLOCK_ON_CACHE)
                    .setUpstreamDataSourceFactory(upstream)
                    .createDataSource();
            for (TransferListener listener : listeners) delegate.addTransferListener(listener);
            int flags = (spec.flags | DataSpec.FLAG_ALLOW_CACHE_FRAGMENTATION) & ~DataSpec.FLAG_DONT_CACHE_IF_LENGTH_UNKNOWN;
            return delegate.open(spec.buildUpon().setUri(key).setFlags(flags).build());
        }

        @Override public void close() throws IOException {
            try {
                if (delegate != null) delegate.close();
            } finally {
                delegate = null;
                if (retained) release(key);
                retained = false;
            }
        }

        @Override public void addTransferListener(TransferListener listener) {
            listeners.add(listener);
            if (delegate != null) delegate.addTransferListener(listener);
        }

        @Override public int read(byte[] data, int offset, int length) throws IOException {
            if (delegate == null) throw new IOException("IMDb trailer source is closed");
            return delegate.read(data, offset, length);
        }

        @Nullable @Override public Uri getUri() { return delegate == null ? null : delegate.getUri(); }
        @Override public Map<String, List<String>> getResponseHeaders() {
            return delegate == null ? Collections.emptyMap() : delegate.getResponseHeaders();
        }
    }
}
