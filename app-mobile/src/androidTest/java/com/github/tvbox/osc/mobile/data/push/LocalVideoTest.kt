package com.github.tvbox.osc.mobile.data.push

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.ContextWrapper
import android.content.pm.ProviderInfo
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.mobile.data.awaitNext
import com.github.tvbox.osc.viewmodel.SourceViewModel
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 用真实文件描述符和本地提供方覆盖 SAF URI 到内置直连播放的完整数据链。 */
@SdkSuppress(minSdkVersion = 29)
class LocalVideoTest {
    private val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var fixtureFile: File
    private lateinit var provider: VideoProvider
    private lateinit var localContext: ContextWrapper

    @Before fun setUp() {
        fixtureFile = File.createTempFile("local-video-", ".mp4", targetContext.cacheDir).apply {
            writeBytes(byteArrayOf(0, 0, 0, 24, 102, 116, 121, 112))
        }
        provider = VideoProvider(fixtureFile).apply {
            attachInfo(targetContext, ProviderInfo().apply { authority = AUTHORITY })
        }
        val resolver = ContentResolver.wrap(provider)
        localContext = object : ContextWrapper(targetContext) {
            override fun getContentResolver(): ContentResolver = resolver
        }
    }

    @After fun tearDown() {
        fixtureFile.delete()
    }

    @Test fun documentUriAndSafeTitleReachBuiltinDirectPlaybackUnchanged() = runBlocking {
        provider.displayName = "  测试\$片#2\r\n高清\t.mp4  "
        val uri = Uri.parse("content://$AUTHORITY/document/primary%3AMovies%2Fmovie.mp4?key=a+b%2Fc\$d")
        val item = localVideoItem(localContext, uri)
        assertEquals("测试＄片＃2 高清 .mp4", item.name)
        assertEquals("${item.name}\$$uri", item.id)
        assertEquals("push_fallback", item.sourceKey)
        assertEquals(listOf(uri), provider.openedUris)

        withTimeout(8_000) {
            withContext(Dispatchers.Main.immediate) {
                val source = SourceViewModel().apply { setResolvePushDetails(false) }
                val detailResponse = async(start = CoroutineStart.UNDISPATCHED) { source.detailResult.awaitNext() }
                source.getDetail(item.sourceKey, item.id)
                val video = requireNotNull(detailResponse.await()).movie.videoList.single()
                assertEquals(item.name, video.name)
                val direct = video.urlBean.infoList.first()
                assertEquals("直连", direct.flag)
                assertEquals(uri.toString(), direct.beanList.single().url)
                assertEquals(item.name, direct.beanList.single().name)

                val playResponse = async(start = CoroutineStart.UNDISPATCHED) { source.playResult.awaitNext() }
                source.getPlay(item.sourceKey, direct.flag, "local-progress", direct.beanList.single().url, "local-subtitle")
                val play = requireNotNull(playResponse.await())
                assertEquals(0, play.getInt("parse"))
                assertEquals(uri.toString(), play.getString("url"))
            }
        }
    }

    @Test fun missingDisplayNameFallsBackToDocumentBasename() {
        provider.queryFailure = IllegalArgumentException("Metadata unavailable")
        val uri = Uri.parse("content://$AUTHORITY/document/primary%3AMovies%2Fmovie%24%232.mp4")
        val item = localVideoItem(localContext, uri)
        assertEquals("movie＄＃2.mp4", item.name)
        assertEquals("${item.name}\$$uri", item.id)
    }

    @Test fun readableFileUriAlsoUsesBuiltinPlaybackWithoutRewritingIt() {
        val uri = Uri.fromFile(fixtureFile)
        val item = localVideoItem(targetContext, uri)
        assertEquals(fixtureFile.name, item.name)
        assertEquals("${fixtureFile.name}\$$uri", item.id)
        assertEquals("push_fallback", item.sourceKey)
    }

    @Test fun deniedReadPermissionProducesRecoverableError() {
        provider.openFailure = SecurityException("Grant expired")
        val error = captureFailure { localVideoItem(localContext, Uri.parse("content://$AUTHORITY/document/123")) }
        assertEquals("没有读取该视频的权限，请重新选择", error.message)
        assertTrue(error.cause is SecurityException)
    }

    @Test fun missingDocumentProducesRecoverableError() {
        provider.openFailure = FileNotFoundException("Document removed")
        val error = captureFailure { localVideoItem(localContext, Uri.parse("content://$AUTHORITY/document/123")) }
        assertEquals("无法读取视频文件，请重新选择", error.message)
        assertTrue(error.cause is FileNotFoundException)
    }

    @Test fun remoteUrlIsRejectedBeforeAccessingTheProvider() {
        val error = captureFailure { localVideoItem(localContext, Uri.parse("https://example.com/movie.mp4")) }
        assertEquals("请选择本地视频文件", error.message)
        assertTrue(provider.openedUris.isEmpty())
    }

    @Test fun cancelledDocumentReadIsNotPresentedAsAFileError() {
        val cancellation = CancellationException("Selection changed")
        provider.openFailure = cancellation
        try {
            localVideoItem(localContext, Uri.parse("content://$AUTHORITY/document/123"))
        } catch (error: CancellationException) {
            assertEquals(cancellation, error)
            return
        }
        throw AssertionError("Expected cancellation to propagate")
    }

    private fun captureFailure(action: () -> Unit): IOException {
        try {
            action()
        } catch (error: IOException) {
            return error
        }
        throw AssertionError("Expected an IOException")
    }

    private class VideoProvider(private val file: File) : ContentProvider() {
        var displayName = "本地测试.mp4"
        var queryFailure: RuntimeException? = null
        var openFailure: Exception? = null
        val openedUris = mutableListOf<Uri>()

        override fun onCreate() = true
        override fun getType(uri: Uri) = "video/mp4"
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
            queryFailure?.let { throw it }
            return MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf(displayName)) }
        }
        override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor {
            openedUris += uri
            openFailure?.let { throw it }
            check(mode == "r")
            return AssetFileDescriptor(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), 0, file.length())
        }
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    }

    private companion object {
        const val AUTHORITY = "com.koreplay.mobile.local-video-test"
    }
}
