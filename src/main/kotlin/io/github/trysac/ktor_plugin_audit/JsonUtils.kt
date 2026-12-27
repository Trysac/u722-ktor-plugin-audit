package io.github.trysac.ktor_plugin_audit

import java.security.MessageDigest

/** Fixed genesis hash used as the prevHash of the first line in a chain. */
internal const val GENESIS_HASH: String = "0"

/** Computes the SHA-256 hex digest of the given input. */
internal fun sha256(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val bytes = digest.digest(input.toByteArray(Charsets.UTF_8))
    return bytes.joinToString("") { "%02x".format(it) }
}

/** Serializes the event to a JSON object string (without prevHash). */
internal fun AuditEvent.toJsonString(): String {
    val builder = StringBuilder()
    val resourceValue = resource
    val statusValue = status
    builder.append("{")
    builder.append("\"id\":\"").append(escapeJson(id)).append("\",")
    builder.append("\"at\":\"").append(escapeJson(at.toString())).append("\",")
    builder.append("\"actor\":\"").append(escapeJson(actor)).append("\",")
    builder.append("\"action\":\"").append(escapeJson(action)).append("\",")
    if (resourceValue != null) {
        builder.append("\"resource\":\"").append(escapeJson(resourceValue)).append("\",")
    }
    builder.append("\"outcome\":\"").append(outcome.name).append("\",")
    if (statusValue != null) {
        builder.append("\"status\":").append(statusValue).append(",")
    }
    builder.append("\"durationMs\":").append(durationMs).append(",")
    builder.append("\"requestId\":\"").append(escapeJson(requestId)).append("\",")
    builder.append("\"details\":").append(anyToJson(details))
    builder.append("}")
    return builder.toString()
}

/** Marker of the self-hash field appended to each JSON line. */
private const val HASH_FIELD_MARKER: String = ",\"hash\":\""

/**
 * Constructs the final JSON line by inserting a prevHash field and a self-hash field
 * before the closing brace. The self-hash is the SHA-256 of the line without the hash field.
 */
internal fun buildJsonLine(
    eventJson: String,
    prevHash: String,
): String {
    val content = eventJson.dropLast(1) + ",\"prevHash\":\"" + escapeJson(prevHash) + "\"}"
    val hash = sha256(content)
    return content.dropLast(1) + HASH_FIELD_MARKER + hash + "\"}"
}

/** Matches the trailing self-hash field of a JSON line. */
private val LINE_HASH_TAIL: Regex = Regex(",\"hash\":\"([0-9a-f]{64})\"}\\z")

/** Matches the trailing prevHash and hash fields of a JSON line. */
private val PREV_HASH_TAIL: Regex = Regex(",\"prevHash\":\"(0|[0-9a-f]{64})\",\"hash\":\"[0-9a-f]{64}\"}\\z")

/** Extracts the prevHash value from the tail of a JSON line. */
internal fun extractPrevHash(line: String): String? = PREV_HASH_TAIL.find(line)?.groupValues?.get(1)

/** Extracts the self-hash value from the tail of a JSON line. */
internal fun extractLineHash(line: String): String? = LINE_HASH_TAIL.find(line)?.groupValues?.get(1)

/** Returns the line content without the trailing self-hash field. */
internal fun lineWithoutHashField(line: String): String {
    val markerIndex = line.lastIndexOf(HASH_FIELD_MARKER)
    return if (markerIndex >= 0) line.substring(0, markerIndex) + "}" else line
}

/**
 * Redacts values associated with sensitive keys in a map, recursively handling nested maps and lists.
 * Keys are matched case-insensitively.
 */
internal fun redactMap(
    input: Map<String, Any?>,
    sensitiveKeys: Set<String>,
): Map<String, Any?> {
    val normalized = sensitiveKeys.map { it.lowercase() }.toSet()
    return input.mapValues { (key, value) ->
        if (isSensitiveKey(key, normalized)) "[redacted]" else redactValue(value, normalized)
    }
}

private fun isSensitiveKey(
    key: String,
    sensitiveKeys: Set<String>,
): Boolean {
    val lower = key.lowercase()
    return sensitiveKeys.any { it.isNotEmpty() && lower.contains(it) }
}

private fun redactValue(
    value: Any?,
    sensitiveKeys: Set<String>,
): Any? =
    when (value) {
        is Map<*, *> -> {
            value.entries.associate { (k, v) ->
                val key = k.toString()
                if (isSensitiveKey(key, sensitiveKeys)) key to "[redacted]" else key to redactValue(v, sensitiveKeys)
            }
        }

        is List<*> -> {
            value.map { redactValue(it, sensitiveKeys) }
        }

        else -> {
            value
        }
    }
