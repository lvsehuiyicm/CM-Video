package androidx.media3.exoplayer.source.iso

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSourceUtil
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.IsoDataSource
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import xyz.doikki.videoplayer.exo.ExoMediaSourceHelper
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class MobileIsoPortTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun udfDiscExposesPlaylistsChaptersAndDefaultMainTitle() {
        val file = File(instrumentation.targetContext.cacheDir, "port-fixture.iso")
        instrumentation.context.assets.open("media3/chapters-and-editions.iso").use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        try {
            val uri = Uri.fromFile(file)
            val parsed = IsoParsedMedia.parse(MediaItem.fromUri(uri),
                DefaultDataSource.Factory(instrumentation.targetContext), uri, AtomicBoolean(false))
            assertNotNull(parsed)
            parsed!!.use {
                val selected = it.resolveEditionIndex(C.INDEX_UNSET)
                val editions = it.getEditions(selected)
                assertEquals(2, editions.size)
                assertEquals(120_000_000L, editions.first { edition -> edition.selected }.durationUs)
                val chapters = it.getChapters(selected)
                assertEquals(2, chapters.size)
                assertEquals(0L, chapters[0].timeUs)
                assertEquals(30_000_000L, chapters[1].timeUs)
                assertNotNull(it.buildSource(selected, androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy()))
                assertTrue(it.canSelectEdition(editions.first { edition -> !edition.selected }.index))
            }
        } finally { file.delete() }
    }

    @Test fun isoDetectionHandlesQueriesAndCaseInsensitiveExplicitFormat() {
        val helper = ExoMediaSourceHelper.getInstance(instrumentation.targetContext)
        assertTrue(helper.getMediaSource("https://fixture.invalid/live/Film.ISO?token=1") is IsoMediaSource)
        assertTrue(helper.getMediaSource("https://fixture.invalid/stream",
            mapOf("tvbox-format" to "iso")) is IsoMediaSource)
    }

    @Test fun m2tsHeadersAreRemovedAcrossFragmentedExtentsAndUnalignedSeeks() {
        val payload = ByteArray(188 * 3) { (it % 251).toByte() }
        val raw = payload.asList().chunked(188).flatMap { listOf<Byte>(0, 0, 0, 0) + it }.toByteArray()
        val storage = ByteArray(900)
        raw.copyInto(storage, 17, 0, 111)
        raw.copyInto(storage, 401, 111)
        val source = IsoDataSource(ByteArrayDataSource(storage), longArrayOf(17, 401),
            longArrayOf(111, (raw.size - 111).toLong()), 0, raw.size.toLong(), true, false)
        try {
            assertEquals(210L, source.open(DataSpec.Builder().setUri("memory://disc")
                .setPosition(180).setLength(210).build()))
            assertArrayEquals(payload.copyOfRange(180, 390), DataSourceUtil.readToEnd(source))
        } finally { source.close() }
    }
}
