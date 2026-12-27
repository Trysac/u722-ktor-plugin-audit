package io.github.trysac.ktor_plugin_audit

/** Converts an arbitrary value to its JSON representation. */
internal fun anyToJson(value: Any?): String =
    when (value) {
        null -> {
            "null"
        }

        is String -> {
            "\"${escapeJson(value)}\""
        }

        is Number, is Boolean -> {
            value.toString()
        }

        is Map<*, *> -> {
            value.entries.joinToString(prefix = "{", postfix = "}") { (k, v) ->
                "\"${escapeJson(k.toString())}\":${anyToJson(v)}"
            }
        }

        is List<*> -> {
            value.joinToString(prefix = "[", postfix = "]") { anyToJson(it) }
        }

        else -> {
            "\"${escapeJson(value.toString())}\""
        }
    }

/** Escapes a string for inclusion in a JSON string literal. */
internal fun escapeJson(s: String): String {
    val sb = StringBuilder()
    for (c in s) {
        when (c) {
            '\\' -> sb.append("\\\\")
            '"' -> sb.append("\\\"")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '\t' -> sb.append("\\t")
            '\b' -> sb.append("\\b")
            '\u000C' -> sb.append("\\f")
            else -> if (c < ' ') sb.append("\\u%04x".format(c.code)) else sb.append(c)
        }
    }
    return sb.toString()
}
