package com.germanflow.app.core

import com.google.firebase.FirebaseApp
import java.io.IOException

/**
 * Single choke point for every Firebase call in the app.
 *
 * Before google-services.json exists, Firebase throws
 * IllegalStateException on first access — guard() turns that (and every
 * other failure) into a typed AppError instead of a crash. The product
 * is fully usable without Firebase; cloud is an enhancement.
 */
object FirebaseGate {

    val isConfigured: Boolean
        get() = runCatching { FirebaseApp.getInstance() }.isSuccess

    inline fun <T> guard(what: String, block: () -> T): AppResult<T> =
        runCatching { block() }.fold(
            onSuccess = { AppResult.Success(it) },
            onFailure = { e ->
                Logger.w("Firebase", "$what failed: ${e.message}")
                val error = when {
                    e is IllegalStateException || e is ClassNotFoundException ->
                        AppError.Unavailable("$what: Firebase not configured", e)
                    e is IOException ->
                        AppError.Network("$what failed: ${e.message}", e)
                    else ->
                        AppError.Unknown("$what failed: ${e.message}", e)
                }
                AppResult.Failure(error)
            }
        )
}
