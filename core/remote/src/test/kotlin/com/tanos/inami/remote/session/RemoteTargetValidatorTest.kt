package com.tanos.inami.remote.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteTargetValidatorTest {
    private fun valid(input: String, defaultPort: Int? = null): RemoteTarget {
        val result = RemoteTargetValidator.parse(input, defaultPort)
        assertTrue("expected valid for '$input' but was $result", result is RemoteTargetValidation.Valid)
        return (result as RemoteTargetValidation.Valid).target
    }

    private fun error(input: String, defaultPort: Int? = null): RemoteTargetError {
        val result = RemoteTargetValidator.parse(input, defaultPort)
        assertTrue("expected invalid for '$input' but was $result", result is RemoteTargetValidation.Invalid)
        return (result as RemoteTargetValidation.Invalid).error
    }

    @Test
    fun acceptsIpv4WithPort() {
        assertEquals(RemoteTarget("192.168.1.82", 3001), valid("192.168.1.82:3001"))
    }

    @Test
    fun acceptsHostnamesAndLowercasesThem() {
        assertEquals(RemoteTarget("galaxy-s24.local", 3001), valid("Galaxy-S24.local:3001"))
        assertEquals(RemoteTarget("phone", 3001), valid("phone", defaultPort = 3001))
    }

    @Test
    fun acceptsIpv6InBracketsOrBare() {
        val bracketed = valid("[fe80::1]:3001")
        assertEquals("fe80::1", bracketed.host)
        assertEquals(3001, bracketed.port)
        assertEquals("[fe80::1]:3001", bracketed.authority)

        assertEquals(RemoteTarget("::1", 3001), valid("::1", defaultPort = 3001))
        assertEquals(RemoteTarget("2001:db8::8a2e:370:7334", 4000), valid("[2001:DB8::8A2E:370:7334]:4000"))
        assertEquals(RemoteTarget("::ffff:192.168.1.82", 3001), valid("[::ffff:192.168.1.82]:3001"))
    }

    @Test
    fun trimsSurroundingWhitespaceFromTextFields() {
        assertEquals(RemoteTarget("192.168.1.82", 3001), valid("  192.168.1.82:3001 "))
    }

    @Test
    fun rejectsUrlParts() {
        assertEquals(RemoteTargetError.HAS_SCHEME, error("http://192.168.1.82:3001"))
        assertEquals(RemoteTargetError.HAS_PATH, error("/api/v1"))
        assertEquals(RemoteTargetError.HAS_PATH, error("192.168.1.82:3001/api/v1"))
        assertEquals(RemoteTargetError.HAS_QUERY, error("?x"))
        assertEquals(RemoteTargetError.HAS_QUERY, error("192.168.1.82:3001?x"))
        assertEquals(RemoteTargetError.HAS_USERINFO, error("user@host:3001"))
        assertEquals(RemoteTargetError.HAS_FRAGMENT, error("host:3001#frag"))
        assertEquals(RemoteTargetError.CONTAINS_WHITESPACE, error("192.168.1 .82:3001"))
    }

    @Test
    fun rejectsOutOfRangeAndMalformedPorts() {
        assertEquals(RemoteTargetError.INVALID_PORT, error("192.168.1.82:0"))
        assertEquals(RemoteTargetError.INVALID_PORT, error("192.168.1.82:65536"))
        assertEquals(RemoteTargetError.INVALID_PORT, error("192.168.1.82:"))
        assertEquals(RemoteTargetError.INVALID_PORT, error("192.168.1.82:-1"))
        assertEquals(RemoteTargetError.INVALID_PORT, error("192.168.1.82:99999999999"))
        assertEquals(RemoteTargetError.INVALID_PORT, error("192.168.1.82", defaultPort = 0))
        assertEquals(RemoteTargetError.MISSING_PORT, error("192.168.1.82"))
    }

    @Test
    fun rejectsInvalidHosts() {
        assertEquals(RemoteTargetError.EMPTY, error("   "))
        assertEquals(RemoteTargetError.INVALID_HOST, error("256.1.1.1:3001"))
        assertEquals(RemoteTargetError.INVALID_HOST, error("1.2.3:3001"))
        assertEquals(RemoteTargetError.INVALID_HOST, error("01.2.3.4:3001"))
        assertEquals(RemoteTargetError.INVALID_HOST, error("-bad-.local:3001"))
        assertEquals(RemoteTargetError.INVALID_HOST, error("under_score:3001"))
        assertEquals(RemoteTargetError.INVALID_HOST, error("fe80::1%eth0", defaultPort = 3001))
        assertEquals(RemoteTargetError.INVALID_HOST, error("1::2::3", defaultPort = 3001))
        assertEquals(RemoteTargetError.INVALID_HOST, error("[192.168.1.82]:3001"))
        assertEquals(RemoteTargetError.INVALID_HOST, error("[fe80::1:3001"))
        assertEquals(RemoteTargetError.INVALID_HOST, error(":3001"))
    }

    @Test
    fun separateFieldsValidateHostAndPort() {
        assertEquals(
            RemoteTargetValidation.Valid(RemoteTarget("192.168.1.82", 3001)),
            RemoteTargetValidator.validate("192.168.1.82", 3001),
        )
        assertEquals(
            RemoteTargetValidation.Valid(RemoteTarget("fe80::1", 3001)),
            RemoteTargetValidator.validate("[fe80::1]", 3001),
        )
        assertEquals(
            RemoteTargetValidation.Invalid(RemoteTargetError.INVALID_PORT),
            RemoteTargetValidator.validate("192.168.1.82", 0),
        )
        assertEquals(
            RemoteTargetValidation.Invalid(RemoteTargetError.INVALID_PORT),
            RemoteTargetValidator.validate("192.168.1.82", 65_536),
        )
        assertEquals(
            RemoteTargetValidation.Invalid(RemoteTargetError.HAS_SCHEME),
            RemoteTargetValidator.validate("http://phone", 3001),
        )
        assertEquals(
            RemoteTargetValidation.Invalid(RemoteTargetError.INVALID_HOST),
            RemoteTargetValidator.validate("192.168.1.82:3001", 3001),
        )
    }

    @Test
    fun remoteTargetConstructorRevalidates() {
        assertTrue(RemoteTargetValidator.isValidHost("192.168.1.82"))
        assertFalse(RemoteTargetValidator.isValidHost("http://phone"))
        assertFalse(RemoteTargetValidator.isValidHost("[::1]"))
        assertFailsWithIllegalArgument { RemoteTarget("phone/api/v1", 3001) }
        assertFailsWithIllegalArgument { RemoteTarget("phone", 0) }
    }

    private fun assertFailsWithIllegalArgument(block: () -> Unit) {
        try {
            block()
        } catch (expected: IllegalArgumentException) {
            return
        }
        throw AssertionError("Expected IllegalArgumentException")
    }
}
