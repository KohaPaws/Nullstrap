package com.chevstrap.rbx.utility

import org.json.JSONObject

object DiscordErrors {

    private val REQUIRED_SCOPES = listOf("identify")
    private val REQUIRED_RPC_SCOPES = listOf("rpc", "rpc.activities.write")

    fun extractMessage(body: String?): String {
        val raw = body?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        if (!raw.startsWith("{")) return raw.take(240)
        return try {
            val json = JSONObject(raw)
            json.optString("error_description").ifBlank {
                json.optString("message").ifBlank {
                    json.optString("error").ifBlank {
                        raw.take(240)
                    }
                }
            }
        } catch (_: Exception) {
            raw.take(240)
        }
    }

    private fun parseGrantedScopes(grantedScopes: String?): Set<String> =
        grantedScopes.orEmpty()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .map { it.lowercase() }
            .toSet()

    fun missingRequiredScopes(grantedScopes: String?): List<String> {
        val granted = parseGrantedScopes(grantedScopes)
        return REQUIRED_SCOPES.filterNot { granted.contains(it) }
    }

    fun missingRpcScopes(grantedScopes: String?): List<String> {
        val granted = parseGrantedScopes(grantedScopes)
        return REQUIRED_RPC_SCOPES.filterNot { granted.contains(it) }
    }

    fun containsAnyRpcScope(scopes: String?): Boolean =
        parseGrantedScopes(scopes).any { it in REQUIRED_RPC_SCOPES }

    fun rpcScopeWarning(grantedScopes: String?): String? {
        val missing = missingRpcScopes(grantedScopes)
        if (missing.isEmpty()) return null

        val granted = grantedScopes?.trim().orEmpty().ifBlank { "(none)" }
        return "Discord OAuth2 granted scopes: $granted. Legacy RPC permissions " +
                "(${missing.joinToString(", ")}) are missing. The Social SDK instead uses " +
                "the account signed in to the Discord app for Rich Presence."
    }

    fun friendly(rawMessage: String?, httpCode: Int? = null): String {
        val message = extractMessage(rawMessage)
        val lower = message.lowercase()

        val missingScopes = missingRequiredScopes(message)
        if (
            lower.contains("invalid_scope") ||
            lower.contains("invalid scope") ||
            lower.contains("scope is invalid") ||
            lower.contains("requested scope")
        ) {
            return "Discord rejected the requested permissions (invalid scope). " +
                    "This app is not approved for those Discord scopes. " +
                    "Open the WebView login to sign in without Rich Presence permissions."
        }
        if (
            lower.contains("missing scope") ||
            (lower.contains("scope") && missingScopes.isNotEmpty())
        ) {
            return "Discord sign-in is missing required permissions " +
                    "(${missingScopes.joinToString(", ")}). " +
                    "Open the WebView login to sign in without Rich Presence permissions."
        }

        if (
            lower.contains("unapproved") ||
            lower.contains("not approved") ||
            lower.contains("approved tester") ||
            lower.contains("application tester") ||
            lower.contains("not a tester") ||
            lower.contains("tester") ||
            lower.contains("not authorized to use") ||
            lower.contains("application is not authorized") ||
            lower.contains("not authorized for this application")
        ) {
            return "This Discord account is not an approved tester for the Rich Presence app. " +
                    "Ask the app owner to add your account as an application tester, then reconnect."
        }

        if (
            httpCode == 429 ||
            lower.contains("rate limit") ||
            lower.contains("rate_limited") ||
            lower.contains("too many requests") ||
            lower.contains("retry_after")
        ) {
            return "Discord rate limit reached. Wait a moment and try again."
        }

        if (
            httpCode == 401 ||
            httpCode == 4004 ||
            lower.contains("invalid token") ||
            lower.contains("token is invalid") ||
            lower.contains("invalid_grant") ||
            lower.contains("invalid grant") ||
            lower.contains("revoked") ||
            lower.contains("authentication failed") ||
            lower.contains("401: unauthorized") ||
            lower.contains("unauthorized") ||
            lower.contains("session expired") ||
            lower.contains("4004")
        ) {
            return if (httpCode == 4004 || lower.contains("4004")) {
                "Discord rejected the gateway authentication (code 4004). " +
                        "The session may be invalid, expired, or revoked. Reconnect your Discord account."
            } else {
                "Discord session expired or was revoked. Reconnect your Discord account."
            }
        }

        if (
            httpCode == 403 ||
            lower.contains("missing access") ||
            lower.contains("forbidden") ||
            lower.contains("permission")
        ) {
            return "Discord denied access for this account. Check Rich Presence permissions and application tester access."
        }

        if (message.isNotBlank()) return message.take(240)
        return if (httpCode != null) {
            "Discord request failed (HTTP $httpCode)."
        } else {
            "Discord returned an unknown error."
        }
    }
}
