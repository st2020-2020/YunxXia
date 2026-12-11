package app.yunxia.core.oss.internal

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

/** Minimal DOM helpers for small OSS XML bodies (javax.xml works on Android and in JVM tests). */
internal object OssXml {
    fun parse(bytes: ByteArray): Element {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        factory.isExpandEntityReferences = false
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        return factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes)).documentElement
    }

    fun children(parent: Element, name: String): List<Element> {
        val out = ArrayList<Element>()
        val nodes = parent.childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i)
            if (n.nodeType == Node.ELEMENT_NODE && n.nodeName == name) out += n as Element
        }
        return out
    }

    fun child(parent: Element, name: String): Element? = children(parent, name).firstOrNull()

    fun text(parent: Element, name: String): String? = child(parent, name)?.textContent

    /** Error body fields: Code, Message, RequestId, plus anything else by name. */
    data class ErrorBody(val code: String?, val message: String?, val requestId: String?)

    fun parseError(bytes: ByteArray?): ErrorBody? {
        if (bytes == null || bytes.isEmpty()) return null
        return runCatching {
            val root = parse(bytes)
            if (root.nodeName != "Error") return null
            ErrorBody(text(root, "Code"), text(root, "Message"), text(root, "RequestId"))
        }.getOrNull()
    }

    fun escape(s: String): String = buildString(s.length) {
        for (c in s) when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&apos;")
            else -> append(c)
        }
    }
}
