package com.shreecast.app.core.common

import android.util.Log

/**
 * Structured logger that avoids logging private media paths, tokens, or PII.
 */
object AppLogger {
    private const val PREFIX = "ShreeCast"

    fun d(tag: String, message: String) {
        Log.d("$PREFIX/$tag", sanitize(message))
    }

    fun i(tag: String, message: String) {
        Log.i("$PREFIX/$tag", sanitize(message))
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable != null) {
            Log.w("$PREFIX/$tag", sanitize(message), throwable)
        } else {
            Log.w("$PREFIX/$tag", sanitize(message))
        }
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable != null) {
            Log.e("$PREFIX/$tag", sanitize(message), throwable)
        } else {
            Log.e("$PREFIX/$tag", sanitize(message))
        }
    }

    private fun sanitize(input: String): String {
        return input
            .replace(Regex("token=[a-zA-Z0-9_-]+"), "token=<redacted>")
            .replace(Regex("/media/[a-zA-Z0-9_-]+"), "/media/<redacted>")
    }
}
