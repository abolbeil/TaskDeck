package com.visualtasks.deck.util

import android.util.Log
import com.visualtasks.deck.BuildConfig

/**
 * The only logging entry point in the app. Messages are static strings (never task titles,
 * notes, file names or exceptions) and are emitted in debug builds only. Release builds also
 * strip android.util.Log.v/d/i via R8 (see proguard-rules.pro).
 */
object SafeLog {
    fun w(tag: String, message: String) {
        if (BuildConfig.DEBUG) Log.w(tag, message)
    }

    fun d(tag: String, message: String) {
        if (BuildConfig.DEBUG) Log.d(tag, message)
    }
}
