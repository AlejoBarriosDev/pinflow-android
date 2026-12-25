package com.alejobarrios.pinflow.data.extractor

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object UrlSanitizer {

    private val URL_CANDIDATE_REGEX = Regex("""(?i)https?://[^\s<>"'`]+""")

    private val DISALLOWED_PREFIX_REGEX = Regex(
        """(?i)(javascript|file|content|data|ftp|blob|vbscript):$""",
    )

    private val DISALLOWED_SCHEME_START_REGEX = Regex(
        """(?i)^\s*(javascript|file|content|data|ftp|blob|vbscript):""",
    )

    private val DISALLOWED_SCHEME_IN_LINE_REGEX = Regex(
        """(?i)(?:^|[\s"'(<\[])(javascript|file|content|data|ftp|blob|vbscript):""",
    )

    private val PINTEREST_HOST_REGEX = Regex(
        """^(?:[a-z0-9-]+\.)*pinterest\.[a-z]{2,}(?:\.[a-z]{2,})?$""",
    )

    private const val TRAILING_PUNCTUATION = ".,;:!?]}\"'“”’›»…"

    fun sanitize(rawInput: String): String? = extractFirstUrl(rawInput)

    fun extractFirstUrl(rawInput: String): String? {
        if (rawInput.isBlank()) return null
        if (DISALLOWED_SCHEME_START_REGEX.containsMatchIn(rawInput)) return null

        val matches = URL_CANDIDATE_REGEX.findAll(rawInput)
        for (match in matches) {
            val startIndex = match.range.first
            val prefix = rawInput.substring(0, startIndex)
            val lineStart = prefix.lastIndexOf('\n').let { if (it < 0) 0 else it + 1 }
            val linePrefix = prefix.substring(lineStart)
            if (DISALLOWED_PREFIX_REGEX.containsMatchIn(prefix) ||
                DISALLOWED_SCHEME_IN_LINE_REGEX.containsMatchIn(linePrefix)
            ) {
                continue
            }

            val cleaned = trimTrailingPunctuation(match.value)
            if (cleaned.isBlank()) continue

            val httpUrl = cleaned.toHttpUrlOrNull() ?: continue
            val scheme = httpUrl.scheme.lowercase()
            if (scheme != "http" && scheme != "https") continue
            if (httpUrl.host.isBlank() || httpUrl.host.any { it.isWhitespace() }) continue

            return httpUrl.toString()
        }

        return null
    }

    fun isPinterestUrl(url: String): Boolean {
        val host = url.toHttpUrlOrNull()?.host?.lowercase() ?: return false
        if (host == "pin.it" || host == "www.pin.it") return true
        return PINTEREST_HOST_REGEX.matches(host)
    }

    private fun trimTrailingPunctuation(raw: String): String {
        var result = raw
        while (result.isNotEmpty()) {
            val last = result.last()
            if (last in TRAILING_PUNCTUATION) {
                result = result.dropLast(1)
            } else if (last == ')') {
                val openCount = result.count { it == '(' }
                val closeCount = result.count { it == ')' }
                if (closeCount > openCount) {
                    result = result.dropLast(1)
                } else {
                    break
                }
            } else {
                break
            }
        }
        return result
    }
}
