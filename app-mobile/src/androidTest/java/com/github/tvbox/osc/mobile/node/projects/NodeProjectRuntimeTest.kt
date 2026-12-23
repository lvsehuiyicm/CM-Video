package com.github.tvbox.osc.mobile.node.projects

import android.os.Process
import androidx.test.platform.app.InstrumentationRegistry
import com.github.tvbox.osc.mobile.node.projects.api.*
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.Socket
import java.net.InetSocketAddress
import java.net.URL
import java.util.Collections
import java.util.UUID

/** Real executable Node/npm tests. Run on each supported ABI, not the JVM mock runtime. */
class NodeProjectRuntimeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val runtime: ProjectRuntime get() = NodeProjectRuntime.get()
    private lateinit var directory: File
    private val ids = mutableListOf<String>()
    private val externalDirectories = mutableListOf<File>()

    @Before fun prepare() {
        directory = File(context.filesDir, "node-runtime-test-${System.nanoTime()}").apply { mkdirs() }
    }

    @After fun cleanup() = runBlocking {
        ids.forEach { runtime.stop(it) }
        directory.deleteRecursively()
        externalDirectories.forEach { it.deleteRecursively() }
        Unit
    }

    private fun request(name: String, executable: String = "node", args: List<String> = emptyList(), service: Boolean = false,
                        env: Map<String, String> = emptyMap(), cwd: File = directory) = RuntimeRequest(
        taskId = "test-${UUID.randomUUID()}", projectId = name, workingDirectory = cwd.absolutePath,
        executable = executable, arguments = args, environment = env, serviceMode = service,
        startupTimeoutMs = 15_000, executionTimeoutMs = if (service) 0 else 30_000,
    ).also { ids += it.taskId }

    @Test fun reportsRealExitCodeAndStreamsWithIndependentEnvironment() = runBlocking {
        val events = Collections.synchronizedList(mutableListOf<RuntimeEvent>())
        val script = "console.log('CWD='+process.cwd());console.log('VALUE='+process.env.PROJECT_VALUE);console.error('intentional-error');process.exitCode=7"
        val result = runtime.execute(context, request("exit", args = listOf("-e", script), env = mapOf("PROJECT_VALUE" to "value with spaces")), events::add)
        assertEquals(7, result.exitCode)
        assertNotEquals(Process.myPid(), result.pid)
        assertTrue(events.any { it.kind == RuntimeEventKind.STDOUT && "VALUE=value with spaces" in it.message })
        assertTrue(events.any { it.kind == RuntimeEventKind.STDOUT && directory.absolutePath in it.message })
        assertTrue(events.any { it.kind == RuntimeEventKind.STDERR && "intentional-error" in it.message })
        assertTrue(result.error.orEmpty().contains("intentional-error"))
    }

    @Test fun twoProjectsHaveDistinctProcessesAndStoppingOnePreservesTheOther() = runBlocking {
        val firstReady = CompletableDeferred<Int>()
        val secondReady = CompletableDeferred<Int>()
        val firstDir = File(directory, "first").apply { mkdirs() }
        val secondDir = File(directory, "second").apply { mkdirs() }
        val script = "require('http').createServer((q,s)=>s.end(process.env.NAME)).listen(0,'127.0.0.1')"
        val first = request("isolation-one", args = listOf("-e", script), service = true, env = mapOf("NAME" to "first"), cwd = firstDir)
        val second = request("isolation-two", args = listOf("-e", script), service = true, env = mapOf("NAME" to "second"), cwd = secondDir)
        val firstRun = async(Dispatchers.IO) { runtime.execute(context, first) { if (it.kind == RuntimeEventKind.READY) firstReady.complete(it.port!!) } }
        val secondRun = async(Dispatchers.IO) { runtime.execute(context, second) { if (it.kind == RuntimeEventKind.READY) secondReady.complete(it.port!!) } }
        try {
            val a = withTimeout(20_000) { firstReady.await() }
            val b = withTimeout(20_000) { secondReady.await() }
            assertNotEquals(a, b)
            val active = runtime.runningTasks().filter { it.taskId in listOf(first.taskId, second.taskId) }
            assertEquals(2, active.size)
            assertNotEquals(active[0].pid, active[1].pid)
            assertEquals("first", get(a))
            assertEquals("second", get(b))
            assertTrue(runtime.stop(first.taskId))
            assertTrue(withTimeout(10_000) { firstRun.await() }.stopped)
            assertEquals("second", get(b))
            runtime.stop(second.taskId)
            assertTrue(withTimeout(10_000) { secondRun.await() }.stopped)
            val restarted = request("isolation-one", args = listOf("-e", "console.log('restarted')"), cwd = firstDir)
            assertEquals(0, runtime.execute(context, restarted) {}.exitCode)
        } finally {
            runtime.stop(first.taskId)
            runtime.stop(second.taskId)
        }
    }

    @Test fun npmUsesBundledCliAndRunsLifecycleAndBinCommandsThroughAndroidShell() = runBlocking {
        File(directory, "package.json").writeText("""{
          "name":"android-npm-test", "version":"1.0.0",
          "scripts":{"prestart":"node -e \"console.log('PRESTART_OK')\"","start":"tiny-command && node -e \"console.log('NODE_OK')\""},
          "dependencies":{"tiny-command":"file:./dependency"}
        }""")
        val dependency = File(directory, "dependency").apply { mkdirs() }
        File(dependency, "package.json").writeText("""{"name":"tiny-command","version":"1.0.0","bin":{"tiny-command":"cli.js"}}""")
        File(dependency, "cli.js").writeText("#!/usr/bin/env node\nconsole.log('BIN_OK')\n")
        val capabilities = runtime.inspect(context)
        assertTrue(capabilities.message, capabilities.available)
        assertTrue(capabilities.nodeVersion.startsWith("v"))
        assertEquals("10.9.2", capabilities.npmVersion)
        val log = Collections.synchronizedList(mutableListOf<RuntimeEvent>())
        val install = runtime.execute(context, request("npm", "npm", listOf("install", "--ignore-scripts", "--offline", "--no-audit", "--no-fund")), log::add)
        assertEquals(log.joinToString("\n") { it.message }, 0, install.exitCode)
        assertTrue(File(directory, "package-lock.json").isFile)
        val ci = runtime.execute(context, request("npm", "npm", listOf("ci", "--ignore-scripts", "--offline", "--no-audit", "--no-fund")), log::add)
        assertEquals(log.joinToString("\n") { it.message }, 0, ci.exitCode)
        val run = runtime.execute(context, request("npm", "npm", listOf("run", "start")), log::add)
        assertEquals(log.joinToString("\n") { it.message }, 0, run.exitCode)
        val output = log.joinToString("\n") { it.message }
        assertTrue(output, output.contains("PRESTART_OK"))
        assertTrue(output, output.contains("BIN_OK"))
        assertTrue(output, output.contains("NODE_OK"))
    }

    @Test fun startupTimeoutStopsTheProcessAndRetainsFailureReason() = runBlocking {
        val request = request("timeout", args = listOf("-e", "process.on('SIGTERM',()=>{});setInterval(()=>{},1000)"), service = true).copy(startupTimeoutMs = 1_000)
        val result = runtime.execute(context, request) {}
        assertTrue(result.timedOut)
        assertFalse(result.stopped)
        assertTrue(result.error.orEmpty().contains("启动超时"))
        assertFalse(runtime.runningTasks().any { it.taskId == request.taskId })
    }

    @Test fun cancellingTheCallingJobClosesBlockedLogReadersAndTheProcessTree() = runBlocking {
        val ready = CompletableDeferred<Int>()
        val task = request("cancel-owner", args = listOf("-e",
            "process.on('SIGTERM',()=>{});require('http').createServer((q,s)=>s.end('alive')).listen(0,'127.0.0.1')"), service = true)
        val running = launch(Dispatchers.IO) {
            runtime.execute(context, task) { if (it.kind == RuntimeEventKind.READY) ready.complete(it.port!!) }
        }
        try {
            val port = withTimeout(20_000) { ready.await() }
            assertEquals("alive", get(port))
            withTimeout(10_000) { running.cancelAndJoin() }
            assertFalse(runtime.runningTasks().any { it.taskId == task.taskId })
            val stillOpen = withContext(Dispatchers.IO) {
                runCatching { Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 1_000) } }.isSuccess
            }
            assertFalse("Cancelled service port is still listening", stillOpen)
        } finally {
            // Explicit stop also makes a broken implementation fail promptly instead
            // of leaving the regression test waiting on its own cancelled child.
            withContext(NonCancellable) { runtime.stop(task.taskId); running.cancelAndJoin() }
        }
    }

    @Test fun sharedDirectoryRunsInPlaceWithoutInstallingThenSupportsExplicitNpmAndNativeTools() = runBlocking {
        val shared = File(context.getExternalFilesDir(null), "node shared test ${UUID.randomUUID()}").apply { check(mkdirs()) }
        externalDirectories += shared
        val manifest = """{
          "name":"shared-storage-test", "version":"1.0.0",
          "scripts":{"start":"tiny-command && npx --offline tiny-command && native-command echo NATIVE_BIN_OK && node probe.cjs"},
          "dependencies":{"tiny-command":"file:./dependency"}
        }"""
        File(shared, "package.json").writeText(manifest)
        File(shared, "entry.cjs").writeText("console.log('ORIGINAL_CWD='+process.cwd());require('tiny-command')")
        val initialLog = Collections.synchronizedList(mutableListOf<RuntimeEvent>())
        val initial = runtime.execute(context, request("shared", args = listOf("entry.cjs"), cwd = shared), initialLog::add)
        assertNotEquals(0, initial.exitCode)
        assertTrue(initial.error.orEmpty(), initial.error.orEmpty().contains("tiny-command"))
        assertFalse(File(shared, "node_modules").exists())
        assertFalse(File(shared, "package-lock.json").exists())
        assertTrue(initialLog.any { it.message.contains(shared.canonicalPath) })
        assertEquals(manifest, File(shared, "package.json").readText())

        val dependency = File(shared, "dependency").apply { check(mkdirs()) }
        File(dependency, "package.json").writeText("""{"name":"tiny-command","version":"1.0.0","bin":{"tiny-command":"cli.js","native-command":"toybox"}}""")
        val source = "#!/usr/bin/env node\nconsole.log('SHARED_BIN_OK')\n"
        File(dependency, "cli.js").writeText(source)
        File("/system/bin/toybox").copyTo(File(dependency, "toybox"))
        File(shared, "probe.cjs").writeText("""
          const cp = require('node:child_process');
          cp.execFileSync('./node_modules/tiny-command/toybox', ['echo', 'NATIVE_SPAWN_OK'], { stdio: 'inherit' });
          console.log('INSTALLED_CWD=' + process.cwd());
        """.trimIndent())
        val log = Collections.synchronizedList(mutableListOf<RuntimeEvent>())
        val install = runtime.execute(context, request("shared", "shell", listOf("npm install --offline --no-audit --no-fund"), cwd = shared), log::add)
        assertEquals(log.joinToString("\n") { it.message }, 0, install.exitCode)
        val run = runtime.execute(context, request("shared", "npm", listOf("run", "start"), cwd = shared), log::add)
        val output = log.joinToString("\n") { it.message }
        assertEquals(output, 0, run.exitCode)
        assertTrue(output, output.contains("SHARED_BIN_OK"))
        assertTrue(output, output.contains("NATIVE_BIN_OK"))
        assertTrue(output, output.contains("NATIVE_SPAWN_OK"))
        assertTrue(output, output.contains("INSTALLED_CWD=" + shared.canonicalPath))
        assertEquals(source, File(dependency, "cli.js").readText())
        assertEquals(source, File(shared, "node_modules/tiny-command/cli.js").readText())
        val childDirectory = File(shared, "src").apply { check(mkdirs()) }
        val childRequest = request("shared", args = listOf("-e",
            "require('node:child_process').execFileSync('../node_modules/tiny-command/toybox',['echo','PARENT_ELF_OK'],{stdio:'inherit'});console.log('CHILD_CWD='+process.cwd())"), cwd = childDirectory)
            .copy(projectDirectory = shared.absolutePath)
        val childResult = runtime.execute(context, childRequest, log::add)
        val childOutput = log.joinToString("\n") { it.message }
        assertEquals(childOutput, 0, childResult.exitCode)
        assertTrue(childOutput, childOutput.contains("PARENT_ELF_OK"))
        assertTrue(childOutput, childOutput.contains("CHILD_CWD=" + childDirectory.canonicalPath))
    }

    @Test fun anUnrelatedOpenPortNeverCountsAsThisProjectsReadiness() = runBlocking {
        ServerSocket(0).use { occupied ->
            val events = Collections.synchronizedList(mutableListOf<RuntimeEvent>())
            val task = request("occupied", args = listOf("-e", "require('http').createServer().listen(${occupied.localPort},'127.0.0.1')"), service = true)
                .copy(expectedPort = occupied.localPort)
            val result = runtime.execute(context, task, events::add)
            assertNotEquals(0, result.exitCode)
            assertFalse(events.any { it.kind == RuntimeEventKind.READY })
            assertTrue("$result\n${events.joinToString("\n") { "${it.kind}: ${it.message}" }}", result.error.orEmpty().contains("EADDRINUSE"))
        }
    }

    @Test fun shellSupportsEnvironmentPipesRedirectionAndConditions() = runBlocking {
        val events = Collections.synchronizedList(mutableListOf<RuntimeEvent>())
        val command = "PROJECT_VALUE='a b' node -e 'console.log(process.env.PROJECT_VALUE)' | cat > result.txt && cat result.txt || echo unexpected-failure"
        val result = runtime.execute(context, request("shell", "shell", listOf(command)), events::add)
        assertEquals(events.joinToString("\n") { it.message }, 0, result.exitCode)
        assertEquals("a b", File(directory, "result.txt").readText().trim())
        assertTrue(events.any { it.kind == RuntimeEventKind.STDOUT && "a b" in it.message })
    }

    private suspend fun get(port: Int): String = withContext(Dispatchers.IO) {
        val connection = URL("http://127.0.0.1:$port/").openConnection() as HttpURLConnection
        connection.connectTimeout = 3_000
        connection.readTimeout = 3_000
        try { connection.inputStream.bufferedReader().use { it.readText() } } finally { connection.disconnect() }
    }
}
