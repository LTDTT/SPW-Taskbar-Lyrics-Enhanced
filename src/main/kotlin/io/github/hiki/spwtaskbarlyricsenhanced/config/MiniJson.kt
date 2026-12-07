package io.github.hiki.spwtaskbarlyricsenhanced.config

/**
 * 极简 JSON 读写，只服务于「配置文件版本迁移」。
 *
 * 为什么不引入 Gson/Jackson：插件里只为读一遍配置就多一个依赖（以及潜在的和宿主
 * 类加载器打架）不划算。这里需要支持的范围很小：对象、数组、字符串（含转义）、
 * 数字、布尔、null——自己实现一份，行为完全可控，也方便写测试。
 */
internal object MiniJson {

    fun parse(text: String): Any? {
        val p = Parser(text)
        val value = p.parseValue()
        p.skipWhitespace()
        return value
    }

    fun write(value: Any?): String = StringBuilder().also { writeValue(it, value) }.toString()

    private fun writeValue(sb: StringBuilder, value: Any?) {
        when (value) {
            null -> sb.append("null")
            is Boolean -> sb.append(value)
            is String -> writeString(sb, value)
            is Int, is Long, is Short, is Byte -> sb.append(value.toString())
            is Float -> sb.append(if (value.isFinite()) value.toString() else "null")
            is Double -> sb.append(if (value.isFinite()) value.toString() else "null")
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                for ((k, v) in value) {
                    if (!first) sb.append(',')
                    first = false
                    writeString(sb, k.toString())
                    sb.append(':')
                    writeValue(sb, v)
                }
                sb.append('}')
            }
            is Iterable<*> -> {
                sb.append('[')
                var first = true
                for (v in value) {
                    if (!first) sb.append(',')
                    first = false
                    writeValue(sb, v)
                }
                sb.append(']')
            }
            else -> writeString(sb, value.toString())
        }
    }

    private fun writeString(sb: StringBuilder, text: String) {
        sb.append('"')
        for (ch in text) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch < ' ') sb.append("\\u%04x".format(ch.code)) else sb.append(ch)
            }
        }
        sb.append('"')
    }

    private class Parser(private val s: String) {
        private var i = 0

        fun skipWhitespace() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        fun parseValue(): Any? {
            skipWhitespace()
            if (i >= s.length) return null
            return when (s[i]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> { expect("true"); true }
                'f' -> { expect("false"); false }
                'n' -> { expect("null"); null }
                else -> parseNumber()
            }
        }

        private fun parseObject(): Map<String, Any?> {
            val out = LinkedHashMap<String, Any?>()
            i++ // {
            skipWhitespace()
            if (i < s.length && s[i] == '}') { i++; return out }
            while (i < s.length) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                require(i < s.length && s[i] == ':')
                i++
                out[key] = parseValue()
                skipWhitespace()
                if (i >= s.length) break
                when (s[i]) {
                    ',' -> i++
                    '}' -> { i++; return out }
                    else -> error("JSON object: unexpected '${s[i]}' at $i")
                }
            }
            return out
        }

        private fun parseArray(): List<Any?> {
            val out = ArrayList<Any?>()
            i++ // [
            skipWhitespace()
            if (i < s.length && s[i] == ']') { i++; return out }
            while (i < s.length) {
                out.add(parseValue())
                skipWhitespace()
                if (i >= s.length) break
                when (s[i]) {
                    ',' -> i++
                    ']' -> { i++; return out }
                    else -> error("JSON array: unexpected '${s[i]}' at $i")
                }
            }
            return out
        }

        private fun parseString(): String {
            require(i < s.length && s[i] == '"')
            i++
            val sb = StringBuilder()
            while (i < s.length) {
                val ch = s[i++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        require(i < s.length)
                        when (val e = s[i++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                val hex = s.substring(i, i + 4)
                                i += 4
                                sb.append(hex.toInt(16).toChar())
                            }
                            else -> error("JSON string: bad escape \\$e")
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            error("JSON string: unterminated")
        }

        private fun parseNumber(): Any {
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] in "-+.eE")) i++
            val token = s.substring(start, i)
            return token.toLongOrNull() ?: token.toDouble()
        }

        private fun expect(word: String) {
            require(s.startsWith(word, i)) { "JSON: expected $word" }
            i += word.length
        }
    }
}
