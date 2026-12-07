package org.numbiex.project.arcade

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ArcadeLanAddressTest {
    @Test
    fun allowsPrivateAndLoopbackInviteAddresses() {
        assertEquals("http://192.168.1.24:38579", requirePrivateLanBaseUrl("http://192.168.1.24:38579/"))
        assertEquals("http://10.0.0.8:80", requirePrivateLanBaseUrl("http://10.0.0.8:80"))
        assertEquals("http://127.0.0.1:38579", requirePrivateLanBaseUrl("http://127.0.0.1:38579"))
        assertEquals("http://169.254.1.2:38579", requirePrivateLanBaseUrl("http://169.254.1.2:38579"))
    }

    @Test
    fun rejectsPublicHostsAndUnparseableInviteUrls() {
        assertFailsWith<IllegalArgumentException> { requirePrivateLanBaseUrl("http://8.8.8.8:38579") }
        assertFailsWith<IllegalArgumentException> { requirePrivateLanBaseUrl("http://attacker.example:38579") }
        assertFailsWith<IllegalArgumentException> { requirePrivateLanBaseUrl("https://192.168.1.24:38579") }
        assertFailsWith<IllegalArgumentException> { requirePrivateLanBaseUrl("http://192.168.1.24:70000") }
        assertFailsWith<IllegalArgumentException> { requirePrivateLanBaseUrl("http://192.168.001.24:38579") }
    }
}
