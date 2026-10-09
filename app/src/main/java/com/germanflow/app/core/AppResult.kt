package com.germanflow.app.core

/**
 * Result type for fallible operations (sync, parsing, storage, network).
 *
 * Errors are VALUES, not exceptions: every call site is forced to decide
 * what happens on failure — no silent catch blocks, no surprise crashes.
 * Mirrors the Result<T> pattern from TypeScript.
 */
sealed interface AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>
    data class Failure(val error: AppError) : AppResult<Nothing>

    val isSuccess: Boolean get() = this is Success

    fun getOrNull(): T? = when (this) {
        is Success -> data
        is Failure -> null
    }

    fun errorOrNull(): AppError? = when (this) {
        is Success -> null
        is Failure -> error
    }

    fun <R> map(transform: (T) -> R): AppResult<R> = when (this) {
        is Success -> Success(transform(data))
        is Failure -> this
    }

    fun <R> fold(onSuccess: (T) -> R, onFailure: (AppError) -> R): R = when (this) {
        is Success -> onSuccess(data)
        is Failure -> onFailure(error)
    }
}

/** Typed failure causes — the debugging trail starts here. */
sealed class AppError(
    val message: String,
    val cause: Throwable? = null
) {
    /** Remote fetch failed (offline, timeout, HTTP error). */
    class Network(message: String, cause: Throwable? = null) : AppError(message, cause)

    /** JSON/schema violated — content file is malformed or from a future schema. */
    class Parse(message: String, cause: Throwable? = null) : AppError(message, cause)

    /** Local persistence failed (Room/DataStore/file writes). */
    class Storage(message: String, cause: Throwable? = null) : AppError(message, cause)

    /** Optional backend not configured (e.g. Firebase before setup) or signed out. */
    class Unavailable(message: String, cause: Throwable? = null) : AppError(message, cause)

    /** Anything unclassified — always logged with its stack trace. */
    class Unknown(message: String, cause: Throwable? = null) : AppError(message, cause)
}
