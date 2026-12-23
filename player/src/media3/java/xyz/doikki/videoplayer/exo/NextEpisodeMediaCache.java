package xyz.doikki.videoplayer.exo;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PriorityTaskManager;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.CacheSpan;
import androidx.media3.datasource.cache.CacheWriter;
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.WrappingMediaSource;
import androidx.media3.exoplayer.source.preload.PreCacheHelper;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 追剧「下一集预缓存」专属磁盘缓存池（仅 Media3 能力安装后加载）。
 *
 * <p>核心特性：
 * <ul>
 *   <li>独立目录 {@code cacheDir/kp_next_preload} + 128 MB LRU 硬上限，与通用缓存/预告片缓存完全隔离</li>
 *   <li>写入端用 {@link PreCacheHelper}（支持 HLS/DASH 与 Progressive SeekMap + 跳过片头起始位），并叠加字节硬上限与 Progressive 无 SeekMap 回退</li>
 *   <li>读取端采用只读 {@link CacheDataSource}（{@code cacheWriteDataSinkFactory = null}），只消费已预缓片段，后续播放直连上游不刷爆磁盘</li>
 *   <li>与主播放器共享 {@link PriorityTaskManager}，前台加载时后台预缓存自动礼让带宽</li>
 *   <li>引用计数 {@code retain / release + pendingRemoval}，支持播完即焚与安全并发清理</li>
 * </ul>
 */
public final class NextEpisodeMediaCache {

    private static final String TAG = "NextEpCache";
    public static final String DIRECTORY = "kp_next_preload";
    /** 内部请求头：向 ExoMediaSourceHelper 传递稳定预缓存键，发往网络前会被剥离 */
    public static final String HEADER_CACHE_KEY = "X-CMVideo-Preload-Key";
    private static final long MAX_TOTAL_CACHE_BYTES = 128L * 1024 * 1024;

    private static final PriorityTaskManager PRIORITY_TASK_MANAGER = new PriorityTaskManager();
    private static NextEpisodeMediaCache shared;

    public interface PrecacheCallback {
        void onProgress(String episodeKey, long bytesCached);
        void onCompleted(String episodeKey, long bytesCached);
        void onFailed(String episodeKey, String reason);
    }

    public static final class Usage {
        public final long bytes;
        public final int items;

        private Usage(long bytes, int items) {
            this.bytes = bytes;
            this.items = items;
        }
    }

    private final Context appContext;
    private final File directory;
    private SimpleCache cache;
    /** 业务 episodeKey -> 对应写入 SimpleCache 的所有真实资源 key（Progressive 1 个，HLS/DASH 为清单+分片集合） */
    private final Map<String, Set<String>> episodeResourceKeys = new HashMap<>();
    /** 引用计数：正在被播放器或预缓存器持有的 episodeKey */
    private final Map<String, Integer> users = new HashMap<>();
    /** 等待最后持有者释放后立即删除的 episodeKey */
    private final Set<String> pendingRemoval = new HashSet<>();

    private HandlerThread preCacheThread;
    private Handler preCacheHandler;
    private final ExecutorService downloadExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "next-ep-precache-io");
        t.setDaemon(true);
        return t;
    });

    @Nullable private ActiveTask activeTask;

    private NextEpisodeMediaCache(Context context) {
        this.appContext = context.getApplicationContext();
        this.directory = new File(appContext.getCacheDir(), DIRECTORY);
    }

    public static PriorityTaskManager getPriorityTaskManager() {
        return PRIORITY_TASK_MANAGER;
    }

    public static synchronized NextEpisodeMediaCache get(Context context) {
        if (shared == null) {
            shared = new NextEpisodeMediaCache(context);
        }
        return shared;
    }

    public static Usage usage(Context context) {
        return get(context).usage();
    }

    public static long clear(Context context) {
        return get(context).clearAll();
    }

    private synchronized Looper ensurePreCacheLooper() {
        if (preCacheThread == null || !preCacheThread.isAlive()) {
            preCacheThread = new HandlerThread("NextEpisodePreCache");
            preCacheThread.start();
            preCacheHandler = new Handler(preCacheThread.getLooper());
        }
        return preCacheThread.getLooper();
    }

    private synchronized SimpleCache store() {
        if (cache == null) {
            // 与 ImdbTrailerMediaCache 一致：索引落在缓存目录内部，卸载 Media3 插件后主宿主也可一键删净。
            cache = new SimpleCache(
                    directory,
                    new LeastRecentlyUsedCacheEvictor(MAX_TOTAL_CACHE_BYTES),
                    null,
                    null,
                    false,
                    true);
        }
        return cache;
    }

    @Nullable
    private synchronized SimpleCache existing() {
        return (cache != null || directory.isDirectory()) ? store() : null;
    }

    /** 启动单任务后台预缓存（自动取消前一个在途任务，保持严格单并发）。 */
    public synchronized void startPrecache(
            String episodeKey,
            String url,
            @Nullable Map<String, String> headers,
            long startPositionMs,
            long durationMs,
            long maxBytes,
            @Nullable PrecacheCallback callback) {
        stopActiveTaskLocked();
        if (episodeKey == null || episodeKey.isEmpty() || url == null || url.isEmpty() || maxBytes <= 0) {
            if (callback != null) callback.onFailed(episodeKey, "invalid_params");
            return;
        }
        SimpleCache simpleCache = store();
        pendingRemoval.remove(episodeKey);
        Set<String> keysBefore = new HashSet<>(simpleCache.getKeys());

        ExoMediaSourceHelper helper = ExoMediaSourceHelper.getInstance(appContext);
        int contentType = helper.inferContentType(url, headers);
        if (contentType == ExoMediaSourceHelper.TYPE_ISO) {
            if (callback != null) callback.onFailed(episodeKey, "iso_skipped");
            return;
        }

        boolean isProgressive = contentType == C.TYPE_OTHER;
        if (isProgressive) {
            registerResourceKeyLocked(episodeKey, episodeKey);
        }

        MediaItem.Builder itemBuilder = new MediaItem.Builder().setUri(Uri.parse(url));
        if (contentType == C.TYPE_HLS) {
            itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8);
        } else if (contentType == C.TYPE_DASH) {
            itemBuilder.setMimeType(MimeTypes.APPLICATION_MPD);
        } else {
            itemBuilder.setCustomCacheKey(episodeKey);
        }
        MediaItem mediaItem = itemBuilder.build();

        DataSource.Factory httpFactory = helper.getHttpDataSourceFactory(headers);
        Looper looper = ensurePreCacheLooper();
        ActiveTask task = new ActiveTask(
                episodeKey, url, headers, isProgressive, startPositionMs, durationMs, maxBytes, keysBefore, callback);
        activeTask = task;
        retain(episodeKey);

        PreCacheHelper preCacheHelper = new PreCacheHelper.Factory(
                simpleCache,
                httpFactory,
                new DefaultRenderersFactory(appContext),
                looper)
                .setDownloadExecutor(downloadExecutor)
                .setListener(new PreCacheHelper.Listener() {
                    @Override
                    public void onPreCacheProgress(
                            MediaItem item, long contentLength, long bytesDownloaded, float percentageDownloaded) {
                        handleProgress(task, bytesDownloaded);
                    }

                    @Override
                    public void onPreCacheCompleted(MediaItem item) {
                        handleCompleted(task);
                    }

                    @Override
                    public void onPrepareError(MediaItem item, IOException error) {
                        handlePrepareError(task, error);
                    }

                    @Override
                    public void onDownloadError(MediaItem item, IOException error) {
                        handleDownloadError(task, error);
                    }
                })
                .create(mediaItem);
        task.preCacheHelper = preCacheHelper;
        Log.i(TAG, "start precache key=" + episodeKey + " startMs=" + startPositionMs
                + " durMs=" + durationMs + " maxBytes=" + maxBytes + " progressive=" + isProgressive);
        preCacheHelper.preCache(Math.max(0L, startPositionMs), Math.max(5_000L, durationMs));
    }

    /** 仅停止在途预缓存，保留已落盘的分片。 */
    public synchronized void stopPrecache() {
        stopActiveTaskLocked();
    }

    private void stopActiveTaskLocked() {
        ActiveTask task = activeTask;
        if (task == null) return;
        activeTask = null;
        task.canceled.set(true);
        if (task.preCacheHelper != null) {
            task.preCacheHelper.release(false);
            task.preCacheHelper = null;
        }
        if (task.fallbackWriter != null) {
            task.fallbackWriter.cancel();
        }
        if (task.fallbackFuture != null) {
            task.fallbackFuture.cancel(true);
        }
        recordNewKeysLocked(task);
        if (task.releasedRetention.compareAndSet(false, true)) {
            release(task.episodeKey);
        }
    }

    private void handleProgress(ActiveTask task, long bytesDownloaded) {
        if (task.canceled.get()) return;
        long totalCached;
        boolean hitBudget = false;
        synchronized (this) {
            if (activeTask != task) return;
            recordNewKeysLocked(task);
            task.lastReportedBytes.set(Math.max(task.lastReportedBytes.get(), bytesDownloaded));
            totalCached = Math.max(bytesDownloaded, cachedBytesForLocked(task.episodeKey));
            if (totalCached >= task.maxBytes && task.budgetReached.compareAndSet(false, true)) {
                hitBudget = true;
                Log.i(TAG, "precache reached byte budget key=" + task.episodeKey + " bytes=" + totalCached);
                stopActiveTaskLocked();
            }
        }
        if (task.callback != null) {
            task.callback.onProgress(task.episodeKey, totalCached);
            if (hitBudget) {
                task.callback.onCompleted(task.episodeKey, totalCached);
            }
        }
    }

    private void handleCompleted(ActiveTask task) {
        if (task.canceled.get() || task.budgetReached.get()) return;
        long totalCached;
        synchronized (this) {
            if (activeTask != task) return;
            recordNewKeysLocked(task);
            totalCached = Math.max(task.lastReportedBytes.get(), cachedBytesForLocked(task.episodeKey));
            stopActiveTaskLocked();
        }
        Log.i(TAG, "precache completed key=" + task.episodeKey + " bytes=" + totalCached);
        if (task.callback != null) {
            task.callback.onCompleted(task.episodeKey, totalCached);
        }
    }

    private void handlePrepareError(ActiveTask task, IOException error) {
        if (task.canceled.get() || task.budgetReached.get()) return;
        synchronized (this) {
            if (activeTask != task) return;
            recordNewKeysLocked(task);
            if (task.isProgressive && task.fallbackStarted.compareAndSet(false, true)) {
                // 部分直链容器（如无 SeekMap 的 FLV/MKV 或不支持 Range 的服务）无法通过 DownloadHelper 解析 SeekMap，
                // 自动回退为 CacheWriter 顺序预读文件头至 maxBytes。
                if (task.preCacheHelper != null) {
                    task.preCacheHelper.release(false);
                    task.preCacheHelper = null;
                }
                startProgressiveHeadFallbackLocked(task);
                return;
            }
            stopActiveTaskLocked();
        }
        Log.w(TAG, "precache prepare error key=" + task.episodeKey + " msg=" + error.getMessage());
        if (task.callback != null) {
            task.callback.onFailed(task.episodeKey, error.getMessage() != null ? error.getMessage() : "prepare_error");
        }
    }

    private void handleDownloadError(ActiveTask task, IOException error) {
        if (task.budgetReached.get()) return;
        if (task.canceled.get()) return;
        long totalCached;
        synchronized (this) {
            if (activeTask != task) return;
            recordNewKeysLocked(task);
            totalCached = Math.max(task.lastReportedBytes.get(), cachedBytesForLocked(task.episodeKey));
            stopActiveTaskLocked();
        }
        // 即使中途因网络抖动中断，若已成功写入 >= 1 MB 有效开头数据，仍视作部分可用不丢弃
        if (totalCached >= 1024 * 1024L) {
            Log.i(TAG, "precache partial-usable key=" + task.episodeKey + " bytes=" + totalCached);
            if (task.callback != null) {
                task.callback.onCompleted(task.episodeKey, totalCached);
            }
            return;
        }
        Log.w(TAG, "precache download error key=" + task.episodeKey + " msg=" + error.getMessage());
        if (task.callback != null) {
            task.callback.onFailed(task.episodeKey, error.getMessage() != null ? error.getMessage() : "download_error");
        }
    }

    private void startProgressiveHeadFallbackLocked(ActiveTask task) {
        SimpleCache simpleCache = store();
        ExoMediaSourceHelper helper = ExoMediaSourceHelper.getInstance(appContext);
        CacheDataSource dataSource = new CacheDataSource.Factory()
                .setCache(simpleCache)
                .setUpstreamDataSourceFactory(helper.getHttpDataSourceFactory(task.headers))
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                .createDataSourceForDownloading();
        DataSpec spec = new DataSpec.Builder()
                .setUri(Uri.parse(task.url))
                .setKey(task.episodeKey)
                .setPosition(0L)
                .setLength(task.maxBytes)
                .build();
        CacheWriter writer = new CacheWriter(
                dataSource,
                spec,
                new byte[64 * 1024],
                (requestLength, bytesCached, newBytesCached) -> {
                    if (task.canceled.get()) return;
                    task.lastReportedBytes.set(bytesCached);
                    if (task.callback != null) task.callback.onProgress(task.episodeKey, bytesCached);
                    if (bytesCached >= task.maxBytes && task.budgetReached.compareAndSet(false, true)) {
                        if (task.fallbackWriter != null) task.fallbackWriter.cancel();
                    }
                });
        task.fallbackWriter = writer;
        task.fallbackFuture = downloadExecutor.submit(() -> {
            try {
                writer.cache();
                handleCompleted(task);
            } catch (IOException e) {
                if (task.budgetReached.get()) {
                    long cached;
                    synchronized (NextEpisodeMediaCache.this) {
                        recordNewKeysLocked(task);
                        cached = Math.max(task.lastReportedBytes.get(), cachedBytesForLocked(task.episodeKey));
                        stopActiveTaskLocked();
                    }
                    if (task.callback != null) task.callback.onCompleted(task.episodeKey, cached);
                } else {
                    handleDownloadError(task, e);
                }
            } catch (Throwable t) {
                handleDownloadError(task, new IOException(t));
            }
        });
    }

    private void recordNewKeysLocked(ActiveTask task) {
        SimpleCache existing = existing();
        if (existing == null) return;
        for (String key : existing.getKeys()) {
            if (!task.keysBefore.contains(key)) {
                registerResourceKeyLocked(task.episodeKey, key);
            }
        }
    }

    private void registerResourceKeyLocked(String episodeKey, String resourceKey) {
        Set<String> keys = episodeResourceKeys.get(episodeKey);
        if (keys == null) {
            keys = new HashSet<>();
            episodeResourceKeys.put(episodeKey, keys);
        }
        keys.add(resourceKey);
    }

    public synchronized long cachedBytesFor(String episodeKey) {
        return cachedBytesForLocked(episodeKey);
    }

    private long cachedBytesForLocked(String episodeKey) {
        SimpleCache existing = existing();
        if (existing == null || episodeKey == null) return 0L;
        Set<String> resourceKeys = episodeResourceKeys.get(episodeKey);
        if (resourceKeys == null || resourceKeys.isEmpty()) {
            return resourceLengthLocked(existing, episodeKey);
        }
        long total = 0L;
        for (String rk : resourceKeys) {
            total += resourceLengthLocked(existing, rk);
        }
        return total;
    }

    private long resourceLengthLocked(SimpleCache simpleCache, String resourceKey) {
        long sum = 0L;
        for (CacheSpan span : simpleCache.getCachedSpans(resourceKey)) {
            if (span.isCached) sum += span.length;
        }
        return sum;
    }

    public synchronized boolean hasCachedData(String episodeKey) {
        return cachedBytesForLocked(episodeKey) > 0L;
    }

    /** 释放指定集的预缓存；若播放器正在读取，则挂入 pendingRemoval 等读取结束后立即删除。 */
    public synchronized void evict(@Nullable String episodeKey) {
        if (episodeKey == null || episodeKey.isEmpty()) return;
        if (activeTask != null && episodeKey.equals(activeTask.episodeKey)) {
            stopActiveTaskLocked();
        }
        Integer count = users.get(episodeKey);
        if (count != null && count > 0) {
            pendingRemoval.add(episodeKey);
            return;
        }
        removeEpisodeResourcesLocked(episodeKey);
    }

    /** 清理当前无播放器引用的所有预缓存（退页 / 换剧 / 系统低内存时调用）。 */
    public synchronized void evictAllUnused() {
        stopActiveTaskLocked();
        SimpleCache existing = existing();
        if (existing == null) return;
        Set<String> retainedResources = new HashSet<>();
        for (Map.Entry<String, Integer> entry : users.entrySet()) {
            if (entry.getValue() > 0) {
                retainedResources.add(entry.getKey());
                Set<String> mapped = episodeResourceKeys.get(entry.getKey());
                if (mapped != null) retainedResources.addAll(mapped);
            }
        }
        List<String> keysToRemove = new ArrayList<>();
        for (String key : existing.getKeys()) {
            if (!retainedResources.contains(key)) {
                keysToRemove.add(key);
            }
        }
        for (String key : keysToRemove) {
            existing.removeResource(key);
        }
        List<String> epKeysToDrop = new ArrayList<>();
        for (String epKey : episodeResourceKeys.keySet()) {
            if (!users.containsKey(epKey)) epKeysToDrop.add(epKey);
        }
        for (String epKey : epKeysToDrop) {
            episodeResourceKeys.remove(epKey);
            pendingRemoval.remove(epKey);
        }
        discardEmptyStoreLocked();
    }

    public synchronized Usage usage() {
        SimpleCache existing = existing();
        if (existing == null) return new Usage(0L, 0);
        int items = 0;
        for (String key : existing.getKeys()) {
            if (!existing.getCachedSpans(key).isEmpty()) items++;
        }
        return new Usage(existing.getCacheSpace(), items);
    }

    /** 全量清理（接入 CacheCenter 存储管理）；活跃条目延迟到播完后自动删净。 */
    public synchronized long clearAll() {
        stopActiveTaskLocked();
        pendingRemoval.addAll(users.keySet());
        SimpleCache existing = existing();
        if (existing == null) return 0L;
        long before = existing.getCacheSpace();
        Set<String> retainedResources = new HashSet<>();
        for (String epKey : users.keySet()) {
            retainedResources.add(epKey);
            Set<String> mapped = episodeResourceKeys.get(epKey);
            if (mapped != null) retainedResources.addAll(mapped);
        }
        for (String key : new ArrayList<>(existing.getKeys())) {
            if (!retainedResources.contains(key)) {
                existing.removeResource(key);
            }
        }
        long freed = Math.max(0L, before - existing.getCacheSpace());
        for (String epKey : new ArrayList<>(episodeResourceKeys.keySet())) {
            if (!users.containsKey(epKey)) episodeResourceKeys.remove(epKey);
        }
        discardEmptyStoreLocked();
        return freed;
    }

    private void removeEpisodeResourcesLocked(String episodeKey) {
        SimpleCache existing = existing();
        Set<String> mapped = episodeResourceKeys.remove(episodeKey);
        pendingRemoval.remove(episodeKey);
        if (existing == null) return;
        if (mapped != null && !mapped.isEmpty()) {
            for (String rk : mapped) {
                existing.removeResource(rk);
            }
        } else {
            existing.removeResource(episodeKey);
        }
        discardEmptyStoreLocked();
    }

    private void discardEmptyStoreLocked() {
        if (users.isEmpty() && cache != null && cache.getCacheSpace() == 0) {
            cache.release();
            cache = null;
            SimpleCache.delete(directory, null);
        }
    }

    synchronized void retain(String episodeKey) {
        Integer count = users.get(episodeKey);
        users.put(episodeKey, count == null ? 1 : count + 1);
    }

    synchronized void release(String episodeKey) {
        Integer count = users.get(episodeKey);
        if (count == null) return;
        if (count > 1) {
            users.put(episodeKey, count - 1);
        } else {
            users.remove(episodeKey);
            if (pendingRemoval.remove(episodeKey)) {
                removeEpisodeResourcesLocked(episodeKey);
            }
        }
    }

    /** 包装播放器 MediaSource：在 prepare 到 release 整个生命周期持有引用，防止播放中被清理。 */
    MediaSource wrapMediaSource(String episodeKey, MediaSource child) {
        return new RetainingMediaSource(episodeKey, child);
    }

    final class RetainingMediaSource extends WrappingMediaSource {
        private final String episodeKey;
        private final MediaSource wrapped;
        private boolean retained;

        RetainingMediaSource(String episodeKey, MediaSource child) {
            super(child);
            this.episodeKey = episodeKey;
            this.wrapped = child;
        }

        MediaSource getChildSource() {
            return wrapped;
        }

        @Override
        protected void prepareSourceInternal() {
            retain(episodeKey);
            retained = true;
            super.prepareSourceInternal();
        }

        @Override
        protected void releaseSourceInternal() {
            try {
                super.releaseSourceInternal();
            } finally {
                if (retained) {
                    release(episodeKey);
                    retained = false;
                }
            }
        }
    }

    /**
     * 播放器只读缓存数据源工厂：
     * 命中预缓存分片直接读盘；超出预缓区间直接走上游网络，不向预缓存池继续写盘。
     */
    DataSource.Factory readOnlyCacheFactory(String episodeKey, DataSource.Factory upstream) {
        return () -> new ReadOnlyCacheReader(episodeKey, upstream);
    }

    private final class ReadOnlyCacheReader implements DataSource {
        private final String episodeKey;
        private final DataSource.Factory upstream;
        private final List<TransferListener> listeners = new ArrayList<>();
        @Nullable private CacheDataSource delegate;
        private boolean retained;

        ReadOnlyCacheReader(String episodeKey, DataSource.Factory upstream) {
            this.episodeKey = episodeKey;
            this.upstream = upstream;
        }

        @Override
        public long open(DataSpec spec) throws IOException {
            retain(episodeKey);
            retained = true;
            delegate = new CacheDataSource.Factory()
                    .setCache(store())
                    .setUpstreamDataSourceFactory(upstream)
                    .setCacheWriteDataSinkFactory(null)
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                    .createDataSource();
            for (TransferListener listener : listeners) {
                delegate.addTransferListener(listener);
            }
            return delegate.open(spec);
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (delegate == null) throw new IOException("Preload cache reader is closed");
            return delegate.read(buffer, offset, length);
        }

        @Override
        public void close() throws IOException {
            try {
                if (delegate != null) delegate.close();
            } finally {
                delegate = null;
                if (retained) {
                    release(episodeKey);
                    retained = false;
                }
            }
        }

        @Override
        public void addTransferListener(TransferListener transferListener) {
            listeners.add(transferListener);
            if (delegate != null) delegate.addTransferListener(transferListener);
        }

        @Nullable
        @Override
        public Uri getUri() {
            return delegate == null ? null : delegate.getUri();
        }

        @Override
        public Map<String, List<String>> getResponseHeaders() {
            return delegate == null ? Collections.emptyMap() : delegate.getResponseHeaders();
        }
    }

    private static final class ActiveTask {
        final String episodeKey;
        final String url;
        @Nullable final Map<String, String> headers;
        final boolean isProgressive;
        final long startPositionMs;
        final long durationMs;
        final long maxBytes;
        final Set<String> keysBefore;
        @Nullable final PrecacheCallback callback;
        final AtomicBoolean canceled = new AtomicBoolean(false);
        final AtomicBoolean budgetReached = new AtomicBoolean(false);
        final AtomicBoolean fallbackStarted = new AtomicBoolean(false);
        final AtomicBoolean releasedRetention = new AtomicBoolean(false);
        final AtomicLong lastReportedBytes = new AtomicLong(0L);
        @Nullable PreCacheHelper preCacheHelper;
        @Nullable CacheWriter fallbackWriter;
        @Nullable Future<?> fallbackFuture;

        ActiveTask(
                String episodeKey,
                String url,
                @Nullable Map<String, String> headers,
                boolean isProgressive,
                long startPositionMs,
                long durationMs,
                long maxBytes,
                Set<String> keysBefore,
                @Nullable PrecacheCallback callback) {
            this.episodeKey = episodeKey;
            this.url = url;
            this.headers = headers;
            this.isProgressive = isProgressive;
            this.startPositionMs = startPositionMs;
            this.durationMs = durationMs;
            this.maxBytes = maxBytes;
            this.keysBefore = keysBefore;
            this.callback = callback;
        }
    }
}
