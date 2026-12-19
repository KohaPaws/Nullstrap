package com.chevstrap.rbx.utility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscordErrorsTest {

    @Test
    fun detectsMissingIdentifyScope() {
        assertEquals(listOf("identify"), DiscordErrors.missingRequiredScopes(""))
        assertEquals(emptyList<String>(), DiscordErrors.missingRequiredScopes("identify"))
        assertEquals(listOf("identify"), DiscordErrors.missingRequiredScopes("email guilds"))

        val message = DiscordErrors.friendly(
            "invalid_scope: The requested scope is invalid, unknown, or malformed"
        )
        assertTrue(message.contains("invalid scope"))
    }

    @Test
    fun warnsWhenRpcScopesAreMissing() {
        assertEquals(
            listOf("rpc", "rpc.activities.write"),
            DiscordErrors.missingRpcScopes("identify")
        )
        assertEquals(
            listOf("rpc.activities.write"),
            DiscordErrors.missingRpcScopes("identify rpc")
        )
        assertEquals(
            emptyList<String>(),
            DiscordErrors.missingRpcScopes("identify rpc rpc.activities.write")
        )

        val warning = DiscordErrors.rpcScopeWarning("identify")
        assertTrue(warning != null)
        assertTrue(warning!!.contains("granted scopes: identify"))
        assertTrue(warning.contains("rpc.activities.write"))

        assertNull(DiscordErrors.rpcScopeWarning("identify rpc rpc.activities.write"))

        assertTrue(DiscordErrors.containsAnyRpcScope("identify rpc.activities.write rpc"))
        assertTrue(DiscordErrors.containsAnyRpcScope("identify rpc.activities.write"))
        assertTrue(!DiscordErrors.containsAnyRpcScope("identify"))
    }

    @Test
    fun mapsUnapprovedTesterErrors() {
        val message = DiscordErrors.friendly(
            "{\"message\":\"This account is not an approved tester for this application\"}",
            403
        )
        assertTrue(message.contains("approved tester"))
    }

    @Test
    fun mapsRateLimitErrors() {
        val message = DiscordErrors.friendly(
            "{\"message\":\"You are being rate limited.\",\"retry_after\":1.5}",
            429
        )
        assertTrue(message.contains("rate limit"))
    }

    @Test
    fun mapsRevokedAndGatewayAuthErrors() {
        val revoked = DiscordErrors.friendly(
            "{\"error\":\"invalid_grant\",\"error_description\":\"Token was revoked\"}",
            400
        )
        assertTrue(revoked.contains("revoked"))

        val gateway = DiscordErrors.friendly("Authentication failed", 4004)
        assertTrue(gateway.contains("4004"))
        assertTrue(gateway.contains("Reconnect"))
    }

    @Test
    fun trimsPlainErrorMessages() {
        assertEquals(
            "Invalid form body",
            DiscordErrors.extractMessage("  Invalid form body  ")
        )
    }
}
