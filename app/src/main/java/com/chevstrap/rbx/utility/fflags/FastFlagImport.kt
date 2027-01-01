package com.chevstrap.rbx.utility.fflags

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

object FastFlagImport {
    fun parse(text: String): Map<String, String> {
        val json = try { Json.parseToJsonElement(text) } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("Enter a valid JSON object.")
        }
        if (json !is JsonObject || json.isEmpty()) throw IllegalArgumentException("Enter a JSON object containing at least one flag.")
        rejectDuplicateRootKeys(text)
        val flags = LinkedHashMap<String, String>()
        for ((rawName, value) in json) {
            val name = rawName.trim()
            if (!FastFlagValidator.isWellFormedName(name)) throw IllegalArgumentException("$name is not a valid FastFlag name.")
            if (name in flags) throw IllegalArgumentException("Flag names must be unique.")
            if (value !is JsonPrimitive || value is JsonNull) throw IllegalArgumentException("$name must have a string, number, or boolean value.")
            flags[name] = value.content
        }
        return flags
    }

    private fun rejectDuplicateRootKeys(text: String) {
        var index = skipWhitespace(text, 0)
        if (text.getOrNull(index) != '{') throw IllegalArgumentException("Enter a JSON object containing FastFlags.")
        index++
        val names = HashSet<String>()
        while (index < text.length) {
            index = skipWhitespace(text, index)
            if (text.getOrNull(index) == '}') return
            val end = stringEnd(text, index)
            val name = try { Json.parseToJsonElement(text.substring(index, end)).jsonPrimitive.content } catch (_: Exception) {
                throw IllegalArgumentException("FastFlag names must be JSON strings.")
            }
            if (!names.add(name)) throw IllegalArgumentException("Duplicate FastFlag key: $name")
            index = skipWhitespace(text, end)
            if (text.getOrNull(index) != ':') throw IllegalArgumentException("A FastFlag key is missing its value.")
            index = skipWhitespace(text, index + 1)
            index = if (text.getOrNull(index) == '"') stringEnd(text, index) else {
                while (index < text.length && text[index] != ',' && text[index] != '}') index++
                index
            }
            index = skipWhitespace(text, index)
            when (text.getOrNull(index)) {
                ',' -> index++
                '}' -> return
                else -> throw IllegalArgumentException("FastFlag JSON is malformed.")
            }
        }
        throw IllegalArgumentException("FastFlag JSON is malformed.")
    }

    private fun stringEnd(text: String, start: Int): Int {
        if (text.getOrNull(start) != '"') throw IllegalArgumentException("FastFlag names must be JSON strings.")
        var escaped = false
        for (i in start + 1 until text.length) {
            val char = text[i]
            if (escaped) escaped = false
            else if (char == '\\') escaped = true
            else if (char == '"') return i + 1
        }
        throw IllegalArgumentException("FastFlag JSON contains an unterminated string.")
    }

    private fun skipWhitespace(text: String, from: Int): Int {
        var index = from
        while (index < text.length && text[index].isWhitespace()) index++
        return index
    }
}
