package com.github.tvbox.osc.mobile.node.projects

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.mobile.ext.nodeprojects.NodeProjectsController
import com.github.tvbox.osc.mobile.ext.nodeprojects.model.*
import com.github.tvbox.osc.mobile.ext.nodeprojects.ui.InstallMode
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt-in real project acceptance. Pass -e danmuSource <device directory>. */
class NodeProjectsAcceptanceTest {
    @Test fun actualDanmuProjectInstallsStartsStopsAndRestarts(): Unit = runBlocking {
        val arguments = InstrumentationRegistry.getArguments()
        val source = arguments.getString("danmuSource")
        assumeTrue("Pass danmuSource to run the user's real project", source != null)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = ProjectStore(context)
        val folder = File(source!!)
        assertTrue("Fixture missing at $source", File(folder, "package.json").isFile)
        val imported = ProjectLinkWorker(store).link(folder, onProgress = {
            Log.i("NodeProjectsAcceptance", "${it.stage}: ${it.currentPath} (${it.filesCopied} files)")
        })
        assertEquals("danmu-api-server", imported.name)
        assertEquals(folder.canonicalPath, imported.directory)
        assertEquals(ProjectStorageMode.LINKED, imported.storageMode)
        assertFalse(imported.config.autoInstall)
        assertTrue(imported.packageInfo.scripts.containsKey("start"))
        assertFalse(store.projectDirectory(imported.id).exists())
        store.update(imported.id) { it.copy(config = it.config.copy(port = 19433, env = mapOf("DANMU_API_PORT" to "19433"))) }
        val controller = NodeProjectsController.get(context)
        controller.actions.rescan()
        withTimeout(30_000) { controller.state.first { it.projects.any { p -> p.id == imported.id } && it.runtimeAvailable } }
        val watching = launch(Dispatchers.IO) {
            var lastSequence = 0L
            controller.state.collect { state ->
                state.logs[imported.id].orEmpty().filter { it.sequence > lastSequence }.forEach {
                    Log.i("NodeProjectsAcceptance", "${it.category}: ${it.text}")
                    lastSequence = it.sequence
                }
            }
        }
        try {
            if (!File(folder, "node_modules").exists()) {
                controller.actions.start(imported.id)
                val missing = withTimeout(15_000) { controller.state.first { state ->
                    state.projects.any { p -> p.id == imported.id && p.runtimeState == RuntimeState.FAILED }
                } }.projects.first { it.id == imported.id }
                assertTrue(missing.lastError.orEmpty(), missing.lastError.orEmpty().contains("Cannot find") || missing.lastError.orEmpty().contains("ERR_MODULE_NOT_FOUND"))
                assertFalse(controller.state.value.logs[imported.id].orEmpty().any { it.category == "npm" })
                delay(250)
            }
            controller.actions.install(imported.id, InstallMode.AUTO)
            withTimeout(30_000) { controller.state.first { it.projects.any { p -> p.id == imported.id && p.dependencyState == DependencyState.INSTALLING } } }
            val installed = withTimeout(21 * 60_000) { controller.state.first {
                it.projects.any { p -> p.id == imported.id && p.dependencyState in setOf(DependencyState.INSTALLED, DependencyState.FAILED) }
            } }.projects.first { it.id == imported.id }
            assertEquals("${installed.lastError}\n${controller.state.value.logs[imported.id]?.takeLast(30)}", DependencyState.INSTALLED, installed.dependencyState)
            assertEquals(0, installed.installExitCode)
            assertNotNull(installed.installDurationMs)
            assertTrue(File(folder, "node_modules").isDirectory)
            assertTrue(installed.packageInfo.hasLockfile)
            // A finished task may still be releasing its per-project operation lock.
            delay(250)
            var previousPid: Int? = null
            repeat(2) {
                val previousStartedAt = controller.state.value.projects.first { it.id == imported.id }.lastStartedAt
                controller.actions.start(imported.id)
                val started = withTimeout(50_000) { controller.state.first { state ->
                    state.projects.any { p -> p.id == imported.id && p.lastStartedAt != previousStartedAt && p.runtimeState in setOf(RuntimeState.RUNNING, RuntimeState.FAILED, RuntimeState.TIMED_OUT, RuntimeState.EXITED) }
                } }.projects.first { it.id == imported.id }
                assertEquals(started.lastError, RuntimeState.RUNNING, started.runtimeState)
                assertTrue(started.ports.isNotEmpty())
                assertNotNull(started.pid)
                if (previousPid != null) assertNotEquals(previousPid, started.pid)
                previousPid = started.pid
                assertTrue(started.ports.contains(19433))
                val connection = java.net.URL("http://127.0.0.1:19433/").openConnection() as java.net.HttpURLConnection
                try {
                    connection.connectTimeout = 3_000; connection.readTimeout = 3_000
                    val response = connection.responseCode
                    Log.i("NodeProjectsAcceptance", "HTTP round=${it + 1} code=$response pid=${started.pid} directory=${started.directory}")
                    assertTrue(response in 200..399)
                }
                finally { connection.disconnect() }
                controller.actions.stop(imported.id)
                withTimeout(15_000) { controller.state.first { state -> state.projects.any { p -> p.id == imported.id && p.runtimeState == RuntimeState.STOPPED } } }
                delay(250)
            }
            val restored = ProjectStore(context).get(imported.id)!!
            assertEquals(folder.canonicalPath, restored.directory)
            assertEquals(ProjectStorageMode.LINKED, restored.storageMode)
            assertEquals(RuntimeState.STOPPED, restored.runtimeState)
            assertEquals("start", restored.config.script)
            Log.i("NodeProjectsAcceptance", "PASS project=${restored.id} folder=${restored.directory}")
        } finally {
            controller.actions.stop(imported.id)
            watching.cancelAndJoin()
        }
    }

}
