package io.github.trysac.ktor_plugin_audit

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class RedactionTest {
    @Test
    fun redactsSensitiveKeysCaseInsensitive() {
        val input =
            mapOf(
                "password" to "secret",
                "PASSWORD" to "secret",
                "Token" to "abc",
                "Authorization" to "Bearer xyz",
                "secret" to "value",
                "normal" to "keep",
            )
        val sensitive = setOf("password", "token", "authorization", "secret")
        val result = redactMap(input, sensitive)
        assertEquals("[redacted]", result["password"])
        assertEquals("[redacted]", result["PASSWORD"])
        assertEquals("[redacted]", result["Token"])
        assertEquals("[redacted]", result["Authorization"])
        assertEquals("[redacted]", result["secret"])
        assertEquals("keep", result["normal"])
    }

    @Test
    fun redactsNestedMapsAndLists() {
        val input =
            mapOf(
                "outer" to
                    mapOf(
                        "innerSecret" to "hidden",
                        "list" to listOf(mapOf("token" to "nested"), "plain"),
                    ),
            )
        val sensitive = setOf("token", "secret")
        val result = redactMap(input, sensitive)
        val outer = result["outer"] as Map<*, *>
        assertEquals("[redacted]", outer["innerSecret"])
        val list = outer["list"] as List<*>
        val firstItem = list[0] as Map<*, *>
        assertEquals("[redacted]", firstItem["token"])
        assertEquals("plain", list[1])
    }
}
