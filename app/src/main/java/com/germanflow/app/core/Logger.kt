package com.germanflow.app.core

import android.util.Log

/**
 * Single logging façade for the whole app.
 *
 * One import, one grep-able tag strategy: every call is logged to Logcat
 * now; in Phase 5 errors additionally flow to Crashlytics. Feature code
 * must never call android.util.Log directly.
 */
object Logger {
    private const val GLOBAL_TAG = "GermanFlow"

    fun d(tag: String, message: String) = Log.d("$GLOBAL_TAG/$tag", message)
    fun i(tag: String, message: String) = Log.i("$GLOBAL_TAG/$tag", message)
    fun w(tag: String, message: String, throwable: Throwable? = null) =
        Log.w("$GLOBAL_TAG/$tag", message, throwable)
    fun e(tag: String, message: String, throwable: Throwable? = null) =
        Log.e("$GLOBAL_TAG/$tag", message, throwable)
}
