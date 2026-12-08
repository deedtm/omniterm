package io.github.deedtm.omniterm.data.parser

/**
 * Lightweight, zero-dependency pure-Kotlin streaming XML parser for OOXML (XLSX / DOCX)
 * documents in KMP commonMain, replacing JVM-only javax.xml.parsers.SAXParserFactory.
 */
internal object XmlStreamParser {

    interface Handler {
        fun onStartElement(localName: String, rawName: String, attributes: Map<String, String>) {}
        fun onCharacters(text: String) {}
        fun onEndElement(localName: String, rawName: String) {}
    }

    fun parse(xmlBytes: ByteArray, handler: Handler) {
        val xml = xmlBytes.decodeToString()
        parse(xml, handler)
    }

    fun parse(xml: String, handler: Handler) {
        val len = xml.length
        var i = 0
        if (len > 0 && xml[0] == '\uFEFF') i = 1

        while (i < len) {
            val lt = xml.indexOf('<', i)
            if (lt < 0) {
                if (i < len) {
                    val text = decodeEntities(xml.substring(i, len))
                    if (text.isNotEmpty()) handler.onCharacters(text)
                }
                break
            }
            if (lt > i) {
                val text = decodeEntities(xml.substring(i, lt))
                if (text.isNotEmpty()) handler.onCharacters(text)
            }
            if (lt + 1 >= len) break

            val next = xml[lt + 1]
            when {
                next == '?' -> {
                    val end = xml.indexOf("?>", lt + 2)
                    i = if (end < 0) len else end + 2
                }
                next == '!' -> {
                    when {
                        xml.startsWith("<!--", lt) -> {
                            val end = xml.indexOf("-->", lt + 4)
                            i = if (end < 0) len else end + 3
                        }
                        xml.startsWith("<![CDATA[", lt) -> {
                            val end = xml.indexOf("]]>", lt + 9)
                            if (end < 0) {
                                handler.onCharacters(xml.substring(lt + 9))
                                i = len
                            } else {
                                handler.onCharacters(xml.substring(lt + 9, end))
                                i = end + 3
                            }
                        }
                        else -> {
                            val end = xml.indexOf('>', lt + 2)
                            i = if (end < 0) len else end + 1
                        }
                    }
                }
                next == '/' -> {
                    val end = xml.indexOf('>', lt + 2)
                    if (end < 0) break
                    val rawName = xml.substring(lt + 2, end).trim()
                    val localName = rawName.substringAfter(':')
                    handler.onEndElement(localName, rawName)
                    i = end + 1
                }
                else -> {
                    var pos = lt + 1
                    while (pos < len && !xml[pos].isWhitespace() && xml[pos] != '>' && xml[pos] != '/') {
                        pos++
                    }
                    val rawName = xml.substring(lt + 1, pos)
                    val localName = rawName.substringAfter(':')

                    val attrs = LinkedHashMap<String, String>()
                    var selfClosing = false

                    while (pos < len) {
                        while (pos < len && xml[pos].isWhitespace()) pos++
                        if (pos >= len) break
                        if (xml[pos] == '>') {
                            pos++
                            break
                        }
                        if (xml[pos] == '/') {
                            if (pos + 1 < len && xml[pos + 1] == '>') {
                                selfClosing = true
                                pos += 2
                                break
                            }
                            pos++
                            continue
                        }
                        val attrNameStart = pos
                        while (pos < len && !xml[pos].isWhitespace() && xml[pos] != '=' && xml[pos] != '>' && xml[pos] != '/') {
                            pos++
                        }
                        val attrName = xml.substring(attrNameStart, pos)
                        while (pos < len && xml[pos].isWhitespace()) pos++
                        if (pos < len && xml[pos] == '=') {
                            pos++
                            while (pos < len && xml[pos].isWhitespace()) pos++
                            if (pos < len && (xml[pos] == '"' || xml[pos] == '\'')) {
                                val quote = xml[pos]
                                pos++
                                val valStart = pos
                                val valEnd = xml.indexOf(quote, pos)
                                if (valEnd < 0) {
                                    attrs[attrName] = decodeEntities(xml.substring(valStart))
                                    pos = len
                                } else {
                                    attrs[attrName] = decodeEntities(xml.substring(valStart, valEnd))
                                    pos = valEnd + 1
                                }
                            } else {
                                val valStart = pos
                                while (pos < len && !xml[pos].isWhitespace() && xml[pos] != '>' && xml[pos] != '/') {
                                    pos++
                                }
                                attrs[attrName] = decodeEntities(xml.substring(valStart, pos))
                            }
                        } else if (attrName.isNotEmpty()) {
                            attrs[attrName] = ""
                        } else if (pos < len) {
                            pos++
                        }
                    }

                    if (rawName.isNotEmpty()) {
                        handler.onStartElement(localName, rawName, attrs)
                        if (selfClosing) {
                            handler.onEndElement(localName, rawName)
                        }
                    }
                    i = pos
                }
            }
        }
    }

    private fun decodeEntities(raw: String): String {
        if ('&' !in raw) return raw
        val out = StringBuilder(raw.length)
        var i = 0
        val len = raw.length
        while (i < len) {
            val ch = raw[i]
            if (ch == '&') {
                val semi = raw.indexOf(';', i + 1)
                if (semi > i + 1 && semi - i <= 12) {
                    val entity = raw.substring(i + 1, semi)
                    val decoded = when {
                        entity == "amp" -> "&"
                        entity == "lt" -> "<"
                        entity == "gt" -> ">"
                        entity == "quot" -> "\""
                        entity == "apos" -> "'"
                        entity.startsWith("#x") || entity.startsWith("#X") -> {
                            entity.substring(2).toIntOrNull(16)?.let { codePointToString(it) }
                        }
                        entity.startsWith("#") -> {
                            entity.substring(1).toIntOrNull(10)?.let { codePointToString(it) }
                        }
                        else -> null
                    }
                    if (decoded != null) {
                        out.append(decoded)
                        i = semi + 1
                        continue
                    }
                }
            }
            out.append(ch)
            i++
        }
        return out.toString()
    }

    private fun codePointToString(cp: Int): String? {
        if (cp <= 0 || cp > 0x10FFFF || cp in 0xD800..0xDFFF) return null
        return if (cp <= 0xFFFF) {
            cp.toChar().toString()
        } else {
            val offset = cp - 0x10000
            val high = (0xD800 + (offset shr 10)).toChar()
            val low = (0xDC00 + (offset and 0x3FF)).toChar()
            charArrayOf(high, low).concatToString()
        }
    }
}
