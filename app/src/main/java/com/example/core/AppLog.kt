package com.example.core

import android.util.Log

/**
 * Lightweight logging helper that tags messages consistently and never crashes pure JVM unit tests.
 */
object AppLog {
    private const val TAG = "MyGoodLock"

    fun d(component: String, message: String) {
        try {
            Log.d(TAG, "[$component] $message")
        } catch (_: RuntimeException) {
            // Ignored only on unmocked JVM unit-test runtime.
        }
    }

    fun w(component: String, message: String, error: Throwable? = null) {
        try {
            if (error != null) {
                Log.w(TAG, "[$component] $message", error)
            } else {
                Log.w(TAG, "[$component] $message")
            }
        } catch (_: RuntimeException) {
            // Ignored only on unmocked JVM unit-test runtime.
        }
    }

    fun e(component: String, message: String, error: Throwable? = null) {
        try {
            if (error != null) {
                Log.e(TAG, "[$component] $message", error)
            } else {
                Log.e(TAG, "[$component] $message")
            }
        } catch (_: RuntimeException) {
            // Ignored only on unmocked JVM unit-test runtime.
        }
    }
}
