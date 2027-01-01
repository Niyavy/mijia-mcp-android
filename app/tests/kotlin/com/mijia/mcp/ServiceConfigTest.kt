package com.mijia.mcp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceConfigTest {
    @Test
    fun acceptsHighestPortWhoseControlPortAlsoFits() {
        val config = ServiceConfigValidator.validate(
            portText = "65534",
            bindHostText = "127.0.0.1",
            bearerText = "test-bearer",
            allowLan = false,
            noAuth = false,
            storedBearer = "stored"
        )

        assertEquals(65534, config.port)
        assertTrue(config.port + 1 <= 65535)
    }

    @Test(expected = ServiceConfigException::class)
    fun rejectsPortWhoseControlPortWouldOverflow() {
        ServiceConfigValidator.validate(
            portText = "65535",
            bindHostText = "127.0.0.1",
            bearerText = "test-bearer",
            allowLan = false,
            noAuth = false,
            storedBearer = "stored"
        )
    }

    @Test(expected = ServiceConfigException::class)
    fun rejectsUnauthenticatedLanAccess() {
        ServiceConfigValidator.validate(
            portText = "8765",
            bindHostText = "0.0.0.0",
            bearerText = "test-bearer",
            allowLan = true,
            noAuth = true,
            storedBearer = "stored"
        )
    }

    @Test
    fun forcesLoopbackWhenLanIsDisabled() {
        val config = ServiceConfigValidator.validate(
            portText = "8765",
            bindHostText = "0.0.0.0",
            bearerText = "",
            allowLan = false,
            noAuth = true,
            storedBearer = "stored"
        )

        assertEquals("127.0.0.1", config.bindHost)
        assertEquals("stored", config.bearer)
        assertFalse(config.allowLan)
    }

    @Test
    fun rejectsInvalidIpv4Address() {
        assertNull(ServiceConfigValidator.normalizeBindHost("999.1.1.1"))
    }
}
