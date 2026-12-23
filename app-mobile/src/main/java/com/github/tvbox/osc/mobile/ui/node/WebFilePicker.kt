package com.github.tvbox.osc.mobile.ui.node

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.webkit.WebChromeClient.FileChooserParams

internal fun webFileIntent(params: FileChooserParams): Intent {
    val intent = params.createIntent()
    if (params.mode == FileChooserParams.MODE_OPEN || params.mode == FileChooserParams.MODE_OPEN_MULTIPLE) {
        // Document providers can report .js as plain text or binary data.
        if (acceptsJavaScript(params.acceptTypes.orEmpty()) ||
            acceptsJavaScript(intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES).orEmpty()) ||
            acceptsJavaScript(arrayOf(intent.type.orEmpty()))
        ) {
            intent.type = "*/*"
            intent.removeExtra(Intent.EXTRA_MIME_TYPES)
        }
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
    }
    return intent
}

internal fun webFileResult(resultCode: Int, data: Intent?): Array<Uri>? {
    val clips = data?.clipData
    return if (resultCode == Activity.RESULT_OK && clips != null && clips.itemCount > 0) {
        (0 until clips.itemCount).mapNotNull { clips.getItemAt(it).uri }
            .distinct().takeIf { it.isNotEmpty() }?.toTypedArray()
    } else {
        FileChooserParams.parseResult(resultCode, data)
    }
}
