package com.germanflow.app.core

import com.google.android.gms.tasks.Task
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Minimal bridge from Play Services Task<T> to suspending calls.
 * We deliberately avoid the kotlinx-coroutines-play-services dependency
 * for one function — fewer moving parts.
 */
suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result -> cont.resume(result) }
    addOnFailureListener { error -> cont.resumeWithException(error) }
    // Cancellation: the coroutine resumes with CancellationException; the
    // Task listener then no-ops on an already-resumed continuation.
}
