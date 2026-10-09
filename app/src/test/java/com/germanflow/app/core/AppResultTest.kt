package com.germanflow.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppResultTest {

    private val ok = AppResult.Success(42)
    private val failed = AppResult.Failure(AppError.Network("offline"))

    @Test
    fun `success exposes data and reports state`() {
        assertEquals(42, ok.getOrNull())
        assertNull(ok.errorOrNull())
        assertTrue(ok.isSuccess)
    }

    @Test
    fun `failure exposes error and reports state`() {
        assertNull(failed.getOrNull())
        assertTrue(failed.errorOrNull() is AppError.Network)
        assertTrue(!failed.isSuccess)
    }

    @Test
    fun `map transforms success and skips failure`() {
        assertEquals(
            AppResult.Success(84),
            ok.map { it * 2 }
        )
        val failedInt: AppResult<Int> = failed
        assertEquals(failed, failedInt.map { it * 2 })
    }

    @Test
    fun `fold routes to the correct branch`() {
        assertEquals("42", ok.fold(onSuccess = { it.toString() }, onFailure = { "err" }))
        assertEquals("err", failed.fold(onSuccess = { it.toString() }, onFailure = { "err" }))
    }
}
