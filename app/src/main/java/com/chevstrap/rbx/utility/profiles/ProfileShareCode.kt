package com.chevstrap.rbx.utility.profiles

import com.chevstrap.rbx.models.persistable.Profile
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

object ProfileShareCode {
    private const val PREFIX = "NSP1:"
    private const val MAX_DECOMPRESSED_BYTES = 1_000_000

    fun encode(profiles: List<Profile>): String {
        val raw = ProfileSerializer.encodePack(profiles).toByteArray(Charsets.UTF_8)
        val output = ByteArrayOutputStream()
        DeflaterOutputStream(output).use { it.write(raw) }
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(output.toByteArray())
    }

    fun decode(code: String): List<Profile> {
        require(code.startsWith(PREFIX)) { "This is not a Nullstrap profile code." }
        val compressed = try {
            Base64.getUrlDecoder().decode(code.removePrefix(PREFIX).trim())
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("Profile code is malformed.", e)
        }
        val output = ByteArrayOutputStream()
        InflaterInputStream(ByteArrayInputStream(compressed)).use { input ->
            val buffer = ByteArray(4096)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                require(output.size() + count <= MAX_DECOMPRESSED_BYTES) { "Profile code is too large." }
                output.write(buffer, 0, count)
            }
        }
        return ProfileSerializer.decodePack(output.toString(Charsets.UTF_8.name()))
    }
}
