package com.nexus.router.core.router.xml

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Parsed representation of a ZTE ThinkLua `<ajax_response_xml_root>` XML payload.
 */
data class ZteXmlResponse(
    val errorId: String,
    val errorStr: String,
    val errorParam: String,
    val errorType: String,
    val encodedFields: Set<String>,
    val objects: Map<String, List<Map<String, String>>>,
    val rawText: String
) {
    val isSessionExpired: Boolean
        get() = errorStr.equals("SessionTimeout", ignoreCase = true) ||
            errorStr.equals("NeedLogin", ignoreCase = true) ||
            errorId == "-1" && errorStr.contains("session", ignoreCase = true) ||
            rawText.contains("login_entry", ignoreCase = true) && !rawText.contains("<ajax_response_xml_root")

    val isSuccess: Boolean
        get() = !isSessionExpired && (
            errorStr.equals("SUCC", ignoreCase = true) ||
                errorId == "0" ||
                (errorStr.isBlank() && errorId.isBlank() && objects.isNotEmpty())
            )

    fun rows(objectId: String): List<Map<String, String>> = objects[objectId].orEmpty()

    fun firstRow(objectId: String): Map<String, String>? = objects[objectId]?.firstOrNull()

    fun hasObject(objectId: String): Boolean = objects.containsKey(objectId)
}

object ZteXmlParser {

    private val loginTokenRegex = Regex("""<ajax_response_xml_root>\s*([0-9]+)\s*</ajax_response_xml_root>""")
    private val digitsFallbackRegex = Regex("""\b(\d{4,16})\b""")

    /**
     * Extracts the numeric login challenge token from `GET /?_type=loginData&_tag=login_token`.
     */
    fun parseLoginToken(body: String): String? {
        loginTokenRegex.find(body)?.groupValues?.getOrNull(1)?.let { return it }
        val trimmed = body.trim()
        if (trimmed.all { it.isDigit() } && trimmed.isNotEmpty()) return trimmed
        return digitsFallbackRegex.find(trimmed)?.groupValues?.getOrNull(1)
    }

    /**
     * Parses a ZTE `<ajax_response_xml_root>` XML document into object tables and status fields.
     */
    fun parse(xml: String): ZteXmlResponse {
        val trimmed = xml.trim()
        if (!trimmed.contains("<ajax_response_xml_root")) {
            return ZteXmlResponse(
                errorId = if (trimmed.contains("login", ignoreCase = true)) "SESSION" else "NON_XML",
                errorStr = if (trimmed.contains("login", ignoreCase = true)) "SessionTimeout" else "NonXmlResponse",
                errorParam = "",
                errorType = "",
                encodedFields = emptySet(),
                objects = emptyMap(),
                rawText = xml
            )
        }

        // Sanitize stray control characters that some embedded ONT firmwares emit in hostnames
        val sanitized = trimmed.replace(Regex("""[\x00-\x08\x0B\x0C\x0E-\x1F]"""), "")

        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            isExpandEntityReferences = false
        }

        val doc = factory.newDocumentBuilder()
            .parse(ByteArrayInputStream(sanitized.toByteArray(StandardCharsets.UTF_8)))
        val root = doc.documentElement

        var errorId = ""
        var errorStr = ""
        var errorParam = ""
        var errorType = ""
        val encodedFields = mutableSetOf<String>()
        val objects = linkedMapOf<String, MutableList<Map<String, String>>>()

        val children = root.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val elem = node as Element
            when (val tag = elem.tagName) {
                "IF_ERRORID" -> errorId = elem.textContent.trim()
                "IF_ERRORSTR" -> errorStr = elem.textContent.trim()
                "IF_ERRORPARAM" -> errorParam = elem.textContent.trim()
                "IF_ERRORTYPE" -> errorType = elem.textContent.trim()
                "encode" -> {
                    elem.textContent.split(",")
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .forEach { encodedFields.add(it) }
                }
                else -> {
                    val instances = parseInstances(elem)
                    val list = objects.getOrPut(tag) { mutableListOf() }
                    list.addAll(instances)
                }
            }
        }

        return ZteXmlResponse(
            errorId = errorId,
            errorStr = errorStr,
            errorParam = errorParam,
            errorType = errorType,
            encodedFields = encodedFields,
            objects = objects,
            rawText = xml
        )
    }

    private fun parseInstances(container: Element): List<Map<String, String>> {
        val result = mutableListOf<Map<String, String>>()
        val children = container.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val child = node as Element
            if (child.tagName == "Instance") {
                result.add(parseInstance(child))
            }
        }
        return result
    }

    private fun parseInstance(instanceElem: Element): Map<String, String> {
        val map = linkedMapOf<String, String>()
        val children = instanceElem.childNodes
        var pendingName: String? = null
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val child = node as Element
            when (child.tagName) {
                "ParaName" -> pendingName = child.textContent.trim()
                "ParaValue" -> {
                    val key = pendingName
                    if (key != null) {
                        map[key] = child.textContent
                        pendingName = null
                    }
                }
                else -> {
                    // Fallback for flat key/value XML tags if present in some firmwares
                    map[child.tagName] = child.textContent.trim()
                }
            }
        }
        return map
    }
}
