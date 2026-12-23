package com.github.tvbox.osc.mobile.data.network

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.Timeout
import okio.buffer
import org.junit.Assert.*
import org.junit.Test

class CancellableHttpTest {
    @Test fun coroutineCancellationCancelsHttpCall() = runBlocking {
        val call = PendingCall()
        val request = async(start = CoroutineStart.UNDISPATCHED) { call.awaitTextResponse() }
        call.enqueued.await()
        request.cancelAndJoin()
        assertTrue(call.isCanceled())
        // OkHttp can deliver a cancellation failure after the coroutine has already left.
        call.callback.onFailure(call, IOException("Canceled"))
        assertTrue(request.isCancelled)
    }

    @Test fun completedAndLateResponsesAlwaysCloseTheirBodies() = runBlocking {
        val call = PendingCall()
        val request = async(start = CoroutineStart.UNDISPATCHED) { call.awaitTextResponse() }
        val body = TrackingBody("{\"list\":[]}")
        call.callback.onResponse(call, response(body))
        assertEquals("{\"list\":[]}", request.await().body)
        assertTrue(body.closed)

        val cancelledCall = PendingCall()
        val cancelled = async(start = CoroutineStart.UNDISPATCHED) { cancelledCall.awaitTextResponse() }
        cancelled.cancelAndJoin()
        val lateBody = TrackingBody("late")
        cancelledCall.callback.onResponse(cancelledCall, response(lateBody))
        assertTrue(lateBody.closed)
    }

    private fun response(body: ResponseBody) = Response.Builder().request(Request.Builder().url("http://localhost/").build())
        .protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body).build()

    private class TrackingBody(text: String) : ResponseBody() {
        var closed = false
        private val input = object : ForwardingSource(Buffer().writeUtf8(text)) {
            override fun close() { closed = true; super.close() }
        }.buffer()
        override fun contentType(): MediaType? = null
        override fun contentLength(): Long = -1
        override fun source(): BufferedSource = input
    }

    private class PendingCall : Call {
        val enqueued = CompletableDeferred<Unit>()
        lateinit var callback: Callback
        private var cancelled = false
        override fun request(): Request = Request.Builder().url("http://localhost/").build()
        override fun execute(): Response = error("Only asynchronous execution is supported")
        override fun enqueue(responseCallback: Callback) { callback = responseCallback; enqueued.complete(Unit) }
        override fun cancel() { cancelled = true }
        override fun isExecuted(): Boolean = ::callback.isInitialized
        override fun isCanceled(): Boolean = cancelled
        override fun timeout(): Timeout = Timeout.NONE
        public override fun clone(): Call = PendingCall()
    }
}
