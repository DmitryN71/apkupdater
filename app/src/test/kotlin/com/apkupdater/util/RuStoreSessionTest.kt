package com.apkupdater.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RuStoreSessionTest {

    @Test
    fun poolSizeFitsInsideRuStoreNonceBurst() {
        assertTrue(RuStoreSession.POOL_SIZE <= 10)
    }

    @Test
    fun extraSlotsUseShortSingleRetry() {
        assertEquals(RuStoreSession.PRIMARY_NONCE_RETRY_MS, RuStoreSession.nonceRetryDelays(0))
        assertEquals(RuStoreSession.EXTRA_NONCE_RETRY_MS, RuStoreSession.nonceRetryDelays(1))
        assertTrue(RuStoreSession.EXTRA_NONCE_RETRY_MS.sum() <= 500L)
    }
}
