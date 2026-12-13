package com.sikorokoro44.cloudopencode

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sikorokoro44.cloudopencode.security.EncryptedTokenStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EncryptedTokenStoreTest {
    @Test
    fun tokenSurvivesANewStoreInstanceAndClearsCleanly() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = EncryptedTokenStore(context)
        store.clear()

        store.save("session-token-123")

        assertEquals("session-token-123", store.load())
        assertEquals("session-token-123", EncryptedTokenStore(context).load())

        store.clear()
        assertNull(store.load())
    }
}
