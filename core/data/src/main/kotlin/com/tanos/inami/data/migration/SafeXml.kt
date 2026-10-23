package com.tanos.inami.data.migration

import java.io.StringReader
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

internal class XmlNode(val name: String, val attributes: Map<String, String>) {
    val children = mutableListOf<XmlNode>()
    private val content = StringBuilder()
    val text: String? get() = content.toString().trim().takeIf(String::isNotEmpty)

    fun append(chars: CharArray, start: Int, length: Int) {
        content.append(chars, start, length)
    }

    fun child(name: String): XmlNode? = children.firstOrNull { it.name == name }

    fun children(name: String): List<XmlNode> = children.filter { it.name == name }

    fun descendants(name: String): List<XmlNode> = buildList {
        val pending = ArrayDeque(children)
        while (pending.isNotEmpty()) {
            val node = pending.removeFirst()
            if (node.name == name) add(node)
            pending.addAll(node.children)
        }
    }
}

/**
 * SAX parsing that never touches the network or the file system: DTDs and external entities resolve to
 * nothing, so an exported library's DOCTYPE or a crafted file can't make the parser fetch anything.
 */
internal object SafeXml {
    fun readTree(text: String): XmlNode? {
        val handler = TreeHandler()
        return if (parse(text, handler)) handler.root else null
    }

    /** Reads an Apple property list into maps, lists, strings and booleans. Binary data is skipped. */
    fun readPlist(text: String): Any? {
        val handler = PlistHandler()
        return if (parse(text, handler)) handler.root else null
    }

    private fun parse(text: String, handler: DefaultHandler): Boolean = runCatching {
        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = false
            isValidating = false
            listOf(
                "http://xml.org/sax/features/external-general-entities",
                "http://xml.org/sax/features/external-parameter-entities",
                "http://apache.org/xml/features/nonvalidating/load-external-dtd",
            ).forEach { feature -> runCatching { setFeature(feature, false) } }
        }
        factory.newSAXParser().parse(InputSource(StringReader(text)), handler)
        true
    }.getOrDefault(false)

    private abstract class SafeHandler : DefaultHandler() {
        override fun resolveEntity(publicId: String?, systemId: String?): InputSource = InputSource(StringReader(""))
    }

    private class TreeHandler : SafeHandler() {
        private val stack = ArrayDeque<XmlNode>()
        var root: XmlNode? = null

        override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {
            val values = HashMap<String, String>(attributes.length)
            for (index in 0 until attributes.length) {
                values[attributes.getQName(index).substringAfter(':').lowercase()] = attributes.getValue(index)
            }
            val node = XmlNode(qName.substringAfter(':').lowercase(), values)
            stack.lastOrNull()?.children?.add(node) ?: run { root = node }
            stack.addLast(node)
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            stack.lastOrNull()?.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String) {
            stack.removeLastOrNull()
        }
    }

    private class PlistHandler : SafeHandler() {
        private val containers = ArrayDeque<Any>()
        private val keys = ArrayDeque<String?>()
        private val text = StringBuilder()
        var root: Any? = null

        override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {
            when (qName) {
                "dict" -> {
                    containers.addLast(HashMap<String, Any?>())
                    keys.addLast(null)
                }
                "array" -> containers.addLast(ArrayList<Any?>())
                else -> text.setLength(0)
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            text.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String) {
            when (qName) {
                "dict" -> {
                    keys.removeLastOrNull()
                    add(containers.removeLastOrNull())
                }
                "array" -> add(containers.removeLastOrNull())
                "key" -> if (keys.isNotEmpty()) {
                    keys.removeLast()
                    keys.addLast(text.toString())
                }
                "string", "integer", "real", "date" -> add(text.toString())
                "data" -> add(null)
                "true" -> add(true)
                "false" -> add(false)
            }
        }

        @Suppress("UNCHECKED_CAST")
        private fun add(value: Any?) {
            when (val parent = containers.lastOrNull()) {
                null -> if (root == null) root = value
                is HashMap<*, *> -> {
                    val key = keys.lastOrNull() ?: return
                    (parent as HashMap<String, Any?>)[key] = value
                    keys.removeLast()
                    keys.addLast(null)
                }
                is ArrayList<*> -> (parent as ArrayList<Any?>).add(value)
            }
        }
    }
}
