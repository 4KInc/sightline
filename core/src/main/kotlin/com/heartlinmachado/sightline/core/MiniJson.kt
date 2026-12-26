package com.heartlinmachado.sightline.core

/**
 * A small JSON reader and writer, so the core stays free of dependencies and the headset,
 * the relay and the tests all read the story form the same way.
 * Objects become Map<String, Any?>, arrays List<Any?>, numbers Double.
 */
object MiniJson {
    fun parse(text: String): Any? {
        val r = Reader(text)
        val v = r.value()
        r.skipSpace()
        require(r.i == text.length) { "Extra text after JSON at ${r.i}" }
        return v
    }

    fun write(v: Any?): String = StringBuilder().also { put(it, v) }.toString()

    private fun put(sb: StringBuilder, v: Any?) {
        when (v) {
            null -> sb.append("null")
            is Boolean -> sb.append(v)
            is Number -> {
                val d = v.toDouble()
                if (d == Math.rint(d) && kotlin.math.abs(d) < 1e15) sb.append(d.toLong()) else sb.append(d)
            }
            is String -> {
                sb.append('"')
                for (c in v) when (c) {
                    '"' -> sb.append("\\\"")
                    '\\' -> sb.append("\\\\")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    '\t' -> sb.append("\\t")
                    else -> if (c < ' ') sb.append(String.format("\\u%04x", c.code)) else sb.append(c)
                }
                sb.append('"')
            }
            is Map<*, *> -> {
                sb.append('{')
                v.entries.forEachIndexed { i, (k, x) ->
                    if (i > 0) sb.append(',')
                    put(sb, k.toString()); sb.append(':'); put(sb, x)
                }
                sb.append('}')
            }
            is Iterable<*> -> {
                sb.append('[')
                v.forEachIndexed { i, x -> if (i > 0) sb.append(','); put(sb, x) }
                sb.append(']')
            }
            is Enum<*> -> put(sb, v.name)
            else -> put(sb, v.toString())
        }
    }

    private class Reader(val s: String) {
        var i = 0

        fun skipSpace() { while (i < s.length && s[i].isWhitespace()) i++ }

        fun value(): Any? {
            skipSpace()
            require(i < s.length) { "Unexpected end of JSON" }
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> word("true", true)
                'f' -> word("false", false)
                'n' -> word("null", null)
                else -> if (c == '-' || c.isDigit()) num() else error("Unexpected '$c' at $i")
            }
        }

        fun word(w: String, v: Any?): Any? {
            require(s.startsWith(w, i)) { "Expected $w at $i" }
            i += w.length
            return v
        }

        fun num(): Double {
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            return s.substring(start, i).toDouble()
        }

        fun str(): String {
            i++ // opening quote
            val sb = StringBuilder()
            while (true) {
                require(i < s.length) { "Unterminated string" }
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        val e = s[i++]
                        when (e) {
                            'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                            'b' -> sb.append('\b'); 'f' -> sb.append('\u000c')
                            'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                            else -> sb.append(e)
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        fun obj(): Map<String, Any?> {
            i++
            val m = LinkedHashMap<String, Any?>()
            skipSpace()
            if (s[i] == '}') { i++; return m }
            while (true) {
                skipSpace()
                val k = str()
                skipSpace()
                require(s[i] == ':') { "Expected ':' at $i" }
                i++
                m[k] = value()
                skipSpace()
                when (s[i++]) {
                    ',' -> continue
                    '}' -> return m
                    else -> error("Expected ',' or '}' at ${i - 1}")
                }
            }
        }

        fun arr(): List<Any?> {
            i++
            val l = ArrayList<Any?>()
            skipSpace()
            if (s[i] == ']') { i++; return l }
            while (true) {
                l.add(value())
                skipSpace()
                when (s[i++]) {
                    ',' -> continue
                    ']' -> return l
                    else -> error("Expected ',' or ']' at ${i - 1}")
                }
            }
        }
    }
}
