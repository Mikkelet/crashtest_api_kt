package dev.crashtest.proxy

import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern

/** Translates glob patterns to anchored regex.
 *  `*`  matches any chars except `/` (one segment).
 *  `**` matches any chars including `/` (across segments). */
class PatternCache {
    private val cache = ConcurrentHashMap<String, Pattern>()

    fun match(pattern: String, path: String): Boolean =
        cache.computeIfAbsent(pattern, ::compile).matcher(path).matches()

    private fun compile(pattern: String): Pattern {
        val sb = StringBuilder().append('^')
        var i = 0
        while (i < pattern.length) {
            val c = pattern[i]
            if (c == '*') {
                if (i + 1 < pattern.length && pattern[i + 1] == '*') {
                    sb.append(".*"); i += 2; continue
                }
                sb.append("[^/]*"); i++; continue
            }
            sb.append(Pattern.quote(c.toString()))
            i++
        }
        sb.append('$')
        return Pattern.compile(sb.toString())
    }
}
