package com.github.tvbox.osc.mobile.data.network

import java.io.IOException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response

internal data class HttpTextResponse(val code: Int, val body: String) {
    val isSuccessful: Boolean get() = code in 200..299
}

/** Cancellation closes the socket even while a response body is still being read. */
internal suspend fun Call.awaitTextResponse(): HttpTextResponse = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, error: IOException) {
            continuation.resumeWith(Result.failure(error))
        }

        override fun onResponse(call: Call, response: Response) {
            if (!continuation.isActive) {
                response.close()
                return
            }
            val result = runCatching {
                response.use { HttpTextResponse(it.code(), it.body()?.string().orEmpty()) }
            }
            continuation.resumeWith(result)
        }
    })
}
