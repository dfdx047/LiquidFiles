// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.dfdx047.liquidfiles.data.apk

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Parser, patcher e serializador leve para Android Binary XML (`AndroidManifest.xml` / AXML).
 * Preserva o StringPool, o `RES_XML_RESOURCE_MAP` (IDs de recursos do framework) e todos os
 * nós binários, permitindo clonar pacotes (`package`, `authorities`, `permission`, `label`)
 * e injetar um `<provider>` de DocumentsProvider diretamente no manifesto compilado.
 */
object AxmlEditor {

    private const val CHUNK_AXML_FILE = 0x0003
    private const val CHUNK_STRING_POOL = 0x0001
    private const val CHUNK_RESOURCE_MAP = 0x0180
    private const val CHUNK_START_NAMESPACE = 0x0100
    private const val CHUNK_END_NAMESPACE = 0x0101
    private const val CHUNK_START_ELEMENT = 0x0102
    private const val CHUNK_END_ELEMENT = 0x0103
    private const val CHUNK_CDATA = 0x0104

    private const val FLAG_UTF8 = 0x0100

    private const val TYPE_NULL = 0x00
    private const val TYPE_STRING = 0x03
    private const val TYPE_INT_DEC = 0x10
    private const val TYPE_INT_BOOLEAN = 0x12

    private const val ANDROID_NS_URI = "http://schemas.android.com/apk/res/android"
    private const val INJECTED_PROVIDER_CLASS = "com.liquidfiles.injected.InjectedDocumentsProvider"

    // IDs oficiais do framework Android (android.R.attr.*)
    private const val ATTR_NAME = 0x01010003
    private const val ATTR_PERMISSION = 0x01010006
    private const val ATTR_LABEL = 0x01010001
    private const val ATTR_EXPORTED = 0x01010010
    private const val ATTR_AUTHORITIES = 0x01010018
    private const val ATTR_GRANT_URI_PERMS = 0x0101001b

    private data class AxmlAttribute(
        var ns: Int,
        var name: Int,
        var rawValue: Int,
        var typedSize: Int,
        var res0: Int,
        var dataType: Int,
        var data: Int,
    )

    private sealed interface AxmlNode {
        val type: Int
        var lineNumber: Int
        var comment: Int

        data class Namespace(
            override val type: Int,
            override var lineNumber: Int,
            override var comment: Int,
            var prefix: Int,
            var uri: Int,
        ) : AxmlNode

        data class StartElement(
            override var lineNumber: Int,
            override var comment: Int,
            var ns: Int,
            var name: Int,
            var attrStart: Int,
            var attrSize: Int,
            var idIndex: Int,
            var classIndex: Int,
            var styleIndex: Int,
            val attributes: MutableList<AxmlAttribute>,
        ) : AxmlNode {
            override val type: Int get() = CHUNK_START_ELEMENT
        }

        data class EndElement(
            override var lineNumber: Int,
            override var comment: Int,
            var ns: Int,
            var name: Int,
        ) : AxmlNode {
            override val type: Int get() = CHUNK_END_ELEMENT
        }

        data class Cdata(
            override var lineNumber: Int,
            override var comment: Int,
            var dataIdx: Int,
            var typedSize: Int,
            var res0: Int,
            var dataType: Int,
            var data: Int,
        ) : AxmlNode {
            override val type: Int get() = CHUNK_CDATA
        }
    }

    private class ParsedAxml(
        val strings: MutableList<String>,
        val styleCount: Int,
        val rawStylesBlock: ByteArray,
        val resourceIds: MutableList<Int>,
        val nodes: MutableList<AxmlNode>,
    ) {
        fun getString(idx: Int): String? = strings.getOrNull(idx)

        fun ensurePlainString(text: String): Int {
            // Prefere índice fora do resourceMap para não acoplar texto comum a um attr resId
            for (i in resourceIds.size until strings.size) {
                if (strings[i] == text) return i
            }
            val newIdx = strings.size
            strings.add(text)
            return newIdx
        }

        fun ensureResourceString(attrName: String, resId: Int): Int {
            val existing = resourceIds.indexOf(resId)
            if (existing >= 0) return existing

            val insertAt = resourceIds.size
            resourceIds.add(insertAt, resId)
            strings.add(insertAt, attrName)

            fun shift(idx: Int): Int = if (idx >= insertAt) idx + 1 else idx

            for (node in nodes) {
                when (node) {
                    is AxmlNode.Namespace -> {
                        node.comment = shift(node.comment)
                        node.prefix = shift(node.prefix)
                        node.uri = shift(node.uri)
                    }
                    is AxmlNode.StartElement -> {
                        node.comment = shift(node.comment)
                        node.ns = shift(node.ns)
                        node.name = shift(node.name)
                        for (attr in node.attributes) {
                            attr.ns = shift(attr.ns)
                            attr.name = shift(attr.name)
                            attr.rawValue = shift(attr.rawValue)
                            if (attr.dataType == TYPE_STRING) {
                                attr.data = shift(attr.data)
                            }
                        }
                    }
                    is AxmlNode.EndElement -> {
                        node.comment = shift(node.comment)
                        node.ns = shift(node.ns)
                        node.name = shift(node.name)
                    }
                    is AxmlNode.Cdata -> {
                        node.comment = shift(node.comment)
                        node.dataIdx = shift(node.dataIdx)
                        if (node.dataType == TYPE_STRING) {
                            node.data = shift(node.data)
                        }
                    }
                }
            }
            return insertAt
        }

        fun findAndroidNamespaceUriIdx(): Int {
            val existing = strings.indexOf(ANDROID_NS_URI)
            if (existing >= 0) return existing
            return ensurePlainString(ANDROID_NS_URI)
        }
    }

    /** Lê rapidamente o `package` declarado em `<manifest package="...">`. */
    fun readPackageName(axmlBytes: ByteArray): String? = runCatching {
        val parsed = parse(axmlBytes)
        val manifestNode = parsed.nodes
            .filterIsInstance<AxmlNode.StartElement>()
            .firstOrNull { parsed.getString(it.name) == "manifest" }
            ?: return@runCatching null
        val pkgAttr = manifestNode.attributes.firstOrNull { parsed.getString(it.name) == "package" }
            ?: return@runCatching null
        parsed.getString(pkgAttr.rawValue) ?: parsed.getString(pkgAttr.data)
    }.getOrNull()

    /** Lê `<manifest split="...">` (ex.: "config.arm64_v8a"); null no APK base. */
    fun readSplitName(axmlBytes: ByteArray): String? = runCatching {
        val parsed = parse(axmlBytes)
        val manifestNode = parsed.nodes
            .filterIsInstance<AxmlNode.StartElement>()
            .firstOrNull { parsed.getString(it.name) == "manifest" }
            ?: return@runCatching null
        val attr = manifestNode.attributes.firstOrNull { parsed.getString(it.name) == "split" }
            ?: return@runCatching null
        (parsed.getString(attr.rawValue) ?: parsed.getString(attr.data))?.takeIf { it.isNotBlank() }
    }.getOrNull()

    /** Lê o `android:label` textual de `<application>` quando for string direta no manifesto. */
    fun readApplicationLabel(axmlBytes: ByteArray): String? = runCatching {
        val parsed = parse(axmlBytes)
        val appNode = parsed.nodes
            .filterIsInstance<AxmlNode.StartElement>()
            .firstOrNull { parsed.getString(it.name) == "application" }
            ?: return@runCatching null
        val labelAttr = appNode.attributes.firstOrNull { attr ->
            val resId = parsed.resourceIds.getOrNull(attr.name)
            resId == ATTR_LABEL || parsed.getString(attr.name) == "label"
        } ?: return@runCatching null
        if (labelAttr.dataType == TYPE_STRING) parsed.getString(labelAttr.data) else null
    }.getOrNull()

    /**
     * Aplica patches de clonagem em `AndroidManifest.xml`:
     *  - Atualiza `<manifest package="...">` para [newPackageName]
     *  - Expande `android:name` relativo (`.MainActivity`) em `<application>`, `<activity>`,
     *    `<service>`, `<receiver>`, `<provider>` e `<activity-alias>` para `oldPkg.MainActivity`
     *  - Renomeia `android:authorities` de `<provider>` e `<permission>`/`<uses-permission>`
     *    com prefixo do pacote antigo para evitar colisão de instalação no sistema
     *  - Atualiza `android:label` se [newLabel] for informado
     */
    fun patchForClone(
        axmlBytes: ByteArray,
        newPackageName: String,
        newLabel: String? = null,
    ): ByteArray {
        val cleanNewPkg = newPackageName.trim()
        require(cleanNewPkg.contains('.') && !cleanNewPkg.contains(' ')) {
            "Invalid package name: $cleanNewPkg"
        }
        val parsed = parse(axmlBytes)
        val manifest = parsed.nodes
            .filterIsInstance<AxmlNode.StartElement>()
            .firstOrNull { parsed.getString(it.name) == "manifest" }
            ?: error("Manifest tag not found")

        val pkgAttr = manifest.attributes.firstOrNull { parsed.getString(it.name) == "package" }
            ?: error("package attribute not found in <manifest>")
        val oldPkg = parsed.getString(pkgAttr.rawValue)
            ?: parsed.getString(pkgAttr.data)
            ?: error("Cannot read current package name")

        val newPkgIdx = parsed.ensurePlainString(cleanNewPkg)
        pkgAttr.rawValue = newPkgIdx
        pkgAttr.dataType = TYPE_STRING
        pkgAttr.data = newPkgIdx

        val componentTags = setOf(
            "application", "activity", "activity-alias", "service", "receiver", "provider",
        )
        val permissionTags = setOf("permission", "permission-tree", "permission-group", "uses-permission")

        for (node in parsed.nodes.filterIsInstance<AxmlNode.StartElement>()) {
            val tag = parsed.getString(node.name) ?: continue
            val isComponent = tag in componentTags
            val isPermission = tag in permissionTags

            for (attr in node.attributes) {
                val attrName = parsed.getString(attr.name)
                val attrResId = parsed.resourceIds.getOrNull(attr.name)

                // Expande class names relativos no pacote original
                if (isComponent && (attrResId == ATTR_NAME || attrName == "name") && attr.dataType == TYPE_STRING) {
                    val cur = parsed.getString(attr.data)
                    if (!cur.isNullOrBlank()) {
                        val expanded = when {
                            cur.startsWith(".") -> "$oldPkg$cur"
                            !cur.contains('.') -> "$oldPkg.$cur"
                            else -> cur
                        }
                        if (expanded != cur) {
                            val idx = parsed.ensurePlainString(expanded)
                            attr.rawValue = idx
                            attr.data = idx
                        }
                    }
                }

                // Reescreve targetActivity relativo em activity-alias
                if (tag == "activity-alias" && attrName == "targetActivity" && attr.dataType == TYPE_STRING) {
                    val cur = parsed.getString(attr.data)
                    if (!cur.isNullOrBlank()) {
                        val expanded = when {
                            cur.startsWith(".") -> "$oldPkg$cur"
                            !cur.contains('.') -> "$oldPkg.$cur"
                            else -> cur
                        }
                        if (expanded != cur) {
                            val idx = parsed.ensurePlainString(expanded)
                            attr.rawValue = idx
                            attr.data = idx
                        }
                    }
                }

                // Renomeia authorities dos providers para evitar INSTALL_FAILED_CONFLICTING_PROVIDER
                if (tag == "provider" && (attrResId == ATTR_AUTHORITIES || attrName == "authorities") && attr.dataType == TYPE_STRING) {
                    val cur = parsed.getString(attr.data)
                    if (!cur.isNullOrBlank()) {
                        val updated = cur.split(';').joinToString(";") { part ->
                            when {
                                part == oldPkg -> cleanNewPkg
                                part.startsWith("$oldPkg.") -> cleanNewPkg + part.removePrefix(oldPkg)
                                else -> "$cleanNewPkg.$part"
                            }
                        }
                        val idx = parsed.ensurePlainString(updated)
                        attr.rawValue = idx
                        attr.data = idx
                    }
                }

                // Renomeia permissões próprias do app (evita INSTALL_FAILED_DUPLICATE_PERMISSION)
                if (isPermission && (attrResId == ATTR_NAME || attrName == "name") && attr.dataType == TYPE_STRING) {
                    val cur = parsed.getString(attr.data)
                    if (!cur.isNullOrBlank() && cur.startsWith("$oldPkg.") && !cur.startsWith("android.permission.")) {
                        val updated = cleanNewPkg + cur.removePrefix(oldPkg)
                        val idx = parsed.ensurePlainString(updated)
                        attr.rawValue = idx
                        attr.data = idx
                    }
                }
            }

            // Altera nome exibido do app clonado
            if (tag == "application" && !newLabel.isNullOrBlank()) {
                val labelAttrNameIdx = parsed.ensureResourceString("label", ATTR_LABEL)
                val nsIdx = parsed.findAndroidNamespaceUriIdx()
                val labelStrIdx = parsed.ensurePlainString(newLabel.trim())
                val existingLabel = node.attributes.firstOrNull {
                    parsed.resourceIds.getOrNull(it.name) == ATTR_LABEL || parsed.getString(it.name) == "label"
                }
                if (existingLabel != null) {
                    existingLabel.rawValue = labelStrIdx
                    existingLabel.dataType = TYPE_STRING
                    existingLabel.data = labelStrIdx
                } else {
                    node.attributes.add(
                        0,
                        AxmlAttribute(
                            ns = nsIdx,
                            name = labelAttrNameIdx,
                            rawValue = labelStrIdx,
                            typedSize = 8,
                            res0 = 0,
                            dataType = TYPE_STRING,
                            data = labelStrIdx,
                        ),
                    )
                    sortAttributesByResId(parsed, node.attributes)
                }
            }
        }

        return serialize(parsed)
    }

    /**
     * Injeta `<provider android:name="com.liquidfiles.injected.InjectedDocumentsProvider" ...>`
     * dentro de `<application>` com `intent-filter` para `android.content.action.DOCUMENTS_PROVIDER`.
     * Retorna o par `(manifestoPatchado, authority)`.
     */
    fun injectDocumentsProvider(axmlBytes: ByteArray): Pair<ByteArray, String> {
        val parsed = parse(axmlBytes)
        val pkg = parsed.nodes
            .filterIsInstance<AxmlNode.StartElement>()
            .firstOrNull { parsed.getString(it.name) == "manifest" }
            ?.attributes
            ?.firstOrNull { parsed.getString(it.name) == "package" }
            ?.let { parsed.getString(it.rawValue) ?: parsed.getString(it.data) }
            ?.takeIf { it.isNotBlank() }
            ?: "com.liquidfiles.app"

        val authority = "$pkg.liquidfiles.documents"

        // Verifica se já existe injeção prévia
        val alreadyPresent = parsed.nodes
            .filterIsInstance<AxmlNode.StartElement>()
            .any { elem ->
                parsed.getString(elem.name) == "provider" && elem.attributes.any { attr ->
                    (parsed.resourceIds.getOrNull(attr.name) == ATTR_NAME || parsed.getString(attr.name) == "name") &&
                        parsed.getString(attr.data) == INJECTED_PROVIDER_CLASS
                }
            }
        if (alreadyPresent) {
            return serialize(parsed) to authority
        }

        // Garante nomes de atributos mapeados aos resourceIds do framework (devem ficar na ResourceMap!)
        val attrNameIdx = parsed.ensureResourceString("name", ATTR_NAME)
        val attrPermIdx = parsed.ensureResourceString("permission", ATTR_PERMISSION)
        val attrExportedIdx = parsed.ensureResourceString("exported", ATTR_EXPORTED)
        val attrAuthIdx = parsed.ensureResourceString("authorities", ATTR_AUTHORITIES)
        val attrGrantIdx = parsed.ensureResourceString("grantUriPermissions", ATTR_GRANT_URI_PERMS)

        val androidNsIdx = parsed.findAndroidNamespaceUriIdx()
        val providerTagIdx = parsed.ensurePlainString("provider")
        val intentFilterTagIdx = parsed.ensurePlainString("intent-filter")
        val actionTagIdx = parsed.ensurePlainString("action")

        val providerClassStrIdx = parsed.ensurePlainString(INJECTED_PROVIDER_CLASS)
        val manageDocsPermIdx = parsed.ensurePlainString("android.permission.MANAGE_DOCUMENTS")
        val authorityStrIdx = parsed.ensurePlainString(authority)
        val docsActionStrIdx = parsed.ensurePlainString("android.content.action.DOCUMENTS_PROVIDER")

        val appEndIdx = parsed.nodes.indexOfLast {
            it is AxmlNode.EndElement && parsed.getString(it.name) == "application"
        }
        require(appEndIdx >= 0) { "</application> not found in AndroidManifest.xml" }

        val line = parsed.nodes[appEndIdx].lineNumber.coerceAtLeast(1)

        // Atributos ordenados estritamente pelo Resource ID (exigência do ResXMLParser do Android)
        val providerAttrs = mutableListOf(
            AxmlAttribute(androidNsIdx, attrNameIdx, providerClassStrIdx, 8, 0, TYPE_STRING, providerClassStrIdx),
            AxmlAttribute(androidNsIdx, attrPermIdx, manageDocsPermIdx, 8, 0, TYPE_STRING, manageDocsPermIdx),
            AxmlAttribute(androidNsIdx, attrExportedIdx, -1, 8, 0, TYPE_INT_BOOLEAN, -1),
            AxmlAttribute(androidNsIdx, attrAuthIdx, authorityStrIdx, 8, 0, TYPE_STRING, authorityStrIdx),
            AxmlAttribute(androidNsIdx, attrGrantIdx, -1, 8, 0, TYPE_INT_BOOLEAN, -1),
        )
        sortAttributesByResId(parsed, providerAttrs)

        val injectedNodes = listOf(
            AxmlNode.StartElement(
                lineNumber = line,
                comment = -1,
                ns = -1,
                name = providerTagIdx,
                attrStart = 20,
                attrSize = 20,
                idIndex = 0,
                classIndex = 0,
                styleIndex = 0,
                attributes = providerAttrs,
            ),
            AxmlNode.StartElement(
                lineNumber = line,
                comment = -1,
                ns = -1,
                name = intentFilterTagIdx,
                attrStart = 20,
                attrSize = 20,
                idIndex = 0,
                classIndex = 0,
                styleIndex = 0,
                attributes = mutableListOf(),
            ),
            AxmlNode.StartElement(
                lineNumber = line,
                comment = -1,
                ns = -1,
                name = actionTagIdx,
                attrStart = 20,
                attrSize = 20,
                idIndex = 0,
                classIndex = 0,
                styleIndex = 0,
                attributes = mutableListOf(
                    AxmlAttribute(androidNsIdx, attrNameIdx, docsActionStrIdx, 8, 0, TYPE_STRING, docsActionStrIdx),
                ),
            ),
            AxmlNode.EndElement(lineNumber = line, comment = -1, ns = -1, name = actionTagIdx),
            AxmlNode.EndElement(lineNumber = line, comment = -1, ns = -1, name = intentFilterTagIdx),
            AxmlNode.EndElement(lineNumber = line, comment = -1, ns = -1, name = providerTagIdx),
        )

        parsed.nodes.addAll(appEndIdx, injectedNodes)
        return serialize(parsed) to authority
    }

    private fun sortAttributesByResId(parsed: ParsedAxml, attrs: MutableList<AxmlAttribute>) {
        attrs.sortBy { attr ->
            parsed.resourceIds.getOrNull(attr.name)?.toLong()?.and(0xFFFFFFFFL) ?: Long.MAX_VALUE
        }
    }

    // ------------------------------------------------------------------ parser & serializer

    private fun parse(bytes: ByteArray): ParsedAxml {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val fileType = buf.short.toInt() and 0xFFFF
        val fileHeaderSize = buf.short.toInt() and 0xFFFF
        val fileSize = buf.int
        require(fileType == CHUNK_AXML_FILE) { "Not an AXML file (type=$fileType)" }
        buf.position(fileHeaderSize)

        var strings = mutableListOf<String>()
        var styleCount = 0
        var rawStylesBlock = ByteArray(0)
        val resourceIds = mutableListOf<Int>()
        val nodes = mutableListOf<AxmlNode>()

        while (buf.position() + 8 <= fileSize && buf.remaining() >= 8) {
            val chunkStart = buf.position()
            val chunkType = buf.short.toInt() and 0xFFFF
            val headerSize = buf.short.toInt() and 0xFFFF
            val chunkSize = buf.int

            when (chunkType) {
                CHUNK_STRING_POOL -> {
                    val strCount = buf.int
                    styleCount = buf.int
                    val flags = buf.int
                    val stringsStart = buf.int
                    val stylesStart = buf.int
                    val isUtf8 = (flags and FLAG_UTF8) != 0

                    val offsets = IntArray(strCount) { buf.int }
                    if (styleCount > 0) {
                        val stylesBegin = if (stylesStart > 0) chunkStart + stylesStart else chunkStart + headerSize + strCount * 4
                        val stylesLen = (chunkStart + chunkSize - stylesBegin).coerceAtLeast(0)
                        if (stylesLen > 0) {
                            rawStylesBlock = ByteArray(stylesLen)
                            val savedPos = buf.position()
                            buf.position(stylesBegin)
                            buf.get(rawStylesBlock)
                            buf.position(savedPos)
                        }
                    }

                    val poolBase = chunkStart + stringsStart
                    strings = MutableList(strCount) { i ->
                        decodePoolString(bytes, poolBase + offsets[i], isUtf8)
                    }
                }

                CHUNK_RESOURCE_MAP -> {
                    val count = (chunkSize - headerSize) / 4
                    for (i in 0 until count) {
                        resourceIds += buf.int
                    }
                }

                CHUNK_START_NAMESPACE, CHUNK_END_NAMESPACE -> {
                    val line = buf.int
                    val comment = buf.int
                    buf.position(chunkStart + headerSize)
                    val prefix = buf.int
                    val uri = buf.int
                    nodes += AxmlNode.Namespace(chunkType, line, comment, prefix, uri)
                }

                CHUNK_START_ELEMENT -> {
                    val line = buf.int
                    val comment = buf.int
                    buf.position(chunkStart + headerSize)
                    val ns = buf.int
                    val name = buf.int
                    val attrStart = buf.short.toInt() and 0xFFFF
                    val attrSize = buf.short.toInt() and 0xFFFF
                    val attrCount = buf.short.toInt() and 0xFFFF
                    val idIndex = buf.short.toInt() and 0xFFFF
                    val classIndex = buf.short.toInt() and 0xFFFF
                    val styleIndex = buf.short.toInt() and 0xFFFF

                    buf.position(chunkStart + headerSize + attrStart)
                    val attrs = MutableList(attrCount) {
                        val aNs = buf.int
                        val aName = buf.int
                        val aRaw = buf.int
                        val aTypedSize = buf.short.toInt() and 0xFFFF
                        val aRes0 = buf.get().toInt() and 0xFF
                        val aDataType = buf.get().toInt() and 0xFF
                        val aData = buf.int
                        AxmlAttribute(aNs, aName, aRaw, aTypedSize, aRes0, aDataType, aData)
                    }
                    nodes += AxmlNode.StartElement(line, comment, ns, name, attrStart, attrSize, idIndex, classIndex, styleIndex, attrs)
                }

                CHUNK_END_ELEMENT -> {
                    val line = buf.int
                    val comment = buf.int
                    buf.position(chunkStart + headerSize)
                    val ns = buf.int
                    val name = buf.int
                    nodes += AxmlNode.EndElement(line, comment, ns, name)
                }

                CHUNK_CDATA -> {
                    val line = buf.int
                    val comment = buf.int
                    buf.position(chunkStart + headerSize)
                    val dataIdx = buf.int
                    val typedSize = buf.short.toInt() and 0xFFFF
                    val res0 = buf.get().toInt() and 0xFF
                    val dataType = buf.get().toInt() and 0xFF
                    val data = buf.int
                    nodes += AxmlNode.Cdata(line, comment, dataIdx, typedSize, res0, dataType, data)
                }
            }
            buf.position(chunkStart + chunkSize)
        }

        return ParsedAxml(strings, styleCount, rawStylesBlock, resourceIds, nodes)
    }

    private fun decodePoolString(bytes: ByteArray, pos: Int, isUtf8: Boolean): String {
        var p = pos
        if (isUtf8) {
            // charLen
            val b1 = bytes[p++].toInt() and 0xFF
            if ((b1 and 0x80) != 0) p++
            // byteLen
            val l1 = bytes[p++].toInt() and 0xFF
            val byteLen = if ((l1 and 0x80) != 0) {
                val l2 = bytes[p++].toInt() and 0xFF
                ((l1 and 0x7F) shl 8) or l2
            } else {
                l1
            }
            return String(bytes, p, byteLen, StandardCharsets.UTF_8)
        } else {
            val v1 = ((bytes[p].toInt() and 0xFF) or ((bytes[p + 1].toInt() and 0xFF) shl 8))
            p += 2
            val charLen = if ((v1 and 0x8000) != 0) {
                val v2 = ((bytes[p].toInt() and 0xFF) or ((bytes[p + 1].toInt() and 0xFF) shl 8))
                p += 2
                ((v1 and 0x7FFF) shl 16) or v2
            } else {
                v1
            }
            return String(bytes, p, charLen * 2, StandardCharsets.UTF_16LE)
        }
    }

    private fun serialize(parsed: ParsedAxml): ByteArray {
        val stringPoolBytes = serializeStringPool(parsed)
        val resMapBytes = serializeResourceMap(parsed.resourceIds)
        val nodesBytes = serializeNodes(parsed.nodes)

        val totalSize = 8 + stringPoolBytes.size + resMapBytes.size + nodesBytes.size
        val out = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        out.putShort(CHUNK_AXML_FILE.toShort())
        out.putShort(8)
        out.putInt(totalSize)
        out.put(stringPoolBytes)
        out.put(resMapBytes)
        out.put(nodesBytes)
        return out.array()
    }

    private fun serializeStringPool(parsed: ParsedAxml): ByteArray {
        val count = parsed.strings.size
        val strOffsets = IntArray(count)
        val strDataOut = ByteArrayOutputStream()

        for (i in 0 until count) {
            strOffsets[i] = strDataOut.size()
            val str = parsed.strings[i]
            val utf16 = str.toByteArray(StandardCharsets.UTF_16LE)
            val charLen = utf16.size / 2
            if (charLen > 0x7FFF) {
                val high = ((charLen shr 16) and 0x7FFF) or 0x8000
                val low = charLen and 0xFFFF
                strDataOut.write(high and 0xFF)
                strDataOut.write((high shr 8) and 0xFF)
                strDataOut.write(low and 0xFF)
                strDataOut.write((low shr 8) and 0xFF)
            } else {
                strDataOut.write(charLen and 0xFF)
                strDataOut.write((charLen shr 8) and 0xFF)
            }
            strDataOut.write(utf16)
            strDataOut.write(0)
            strDataOut.write(0)
        }

        // Pad de 4 bytes no bloco de strings
        while (strDataOut.size() % 4 != 0) strDataOut.write(0)

        val headerSize = 28
        val stylesCount = if (parsed.rawStylesBlock.isNotEmpty()) parsed.styleCount else 0
        val stringsStart = headerSize + count * 4 + stylesCount * 4
        val rawStrBytes = strDataOut.toByteArray()
        val stylesStart = if (stylesCount > 0) stringsStart + rawStrBytes.size else 0
        val chunkSize = stringsStart + rawStrBytes.size + (if (stylesCount > 0) parsed.rawStylesBlock.size else 0)

        val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(CHUNK_STRING_POOL.toShort())
        buf.putShort(headerSize.toShort())
        buf.putInt(chunkSize)
        buf.putInt(count)
        buf.putInt(stylesCount)
        buf.putInt(0) // flags = UTF-16LE
        buf.putInt(stringsStart)
        buf.putInt(stylesStart)
        for (off in strOffsets) buf.putInt(off)
        // styleOffsets são zero-filled se não usados, ou reconstruídos raramente
        for (i in 0 until stylesCount) buf.putInt(0)
        buf.put(rawStrBytes)
        if (stylesCount > 0) buf.put(parsed.rawStylesBlock)
        return buf.array()
    }

    private fun serializeResourceMap(resourceIds: List<Int>): ByteArray {
        val chunkSize = 8 + resourceIds.size * 4
        val buf = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(CHUNK_RESOURCE_MAP.toShort())
        buf.putShort(8)
        buf.putInt(chunkSize)
        for (id in resourceIds) buf.putInt(id)
        return buf.array()
    }

    private fun serializeNodes(nodes: List<AxmlNode>): ByteArray {
        val out = ByteArrayOutputStream()
        for (node in nodes) {
            when (node) {
                is AxmlNode.Namespace -> {
                    val buf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
                    buf.putShort(node.type.toShort())
                    buf.putShort(16)
                    buf.putInt(24)
                    buf.putInt(node.lineNumber)
                    buf.putInt(node.comment)
                    buf.putInt(node.prefix)
                    buf.putInt(node.uri)
                    out.write(buf.array())
                }
                is AxmlNode.StartElement -> {
                    val size = 36 + node.attributes.size * 20
                    val buf = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
                    buf.putShort(CHUNK_START_ELEMENT.toShort())
                    buf.putShort(16)
                    buf.putInt(size)
                    buf.putInt(node.lineNumber)
                    buf.putInt(node.comment)
                    buf.putInt(node.ns)
                    buf.putInt(node.name)
                    buf.putShort(20)
                    buf.putShort(20)
                    buf.putShort(node.attributes.size.toShort())
                    buf.putShort(node.idIndex.toShort())
                    buf.putShort(node.classIndex.toShort())
                    buf.putShort(node.styleIndex.toShort())
                    for (attr in node.attributes) {
                        buf.putInt(attr.ns)
                        buf.putInt(attr.name)
                        buf.putInt(attr.rawValue)
                        buf.putShort(attr.typedSize.toShort())
                        buf.put(attr.res0.toByte())
                        buf.put(attr.dataType.toByte())
                        buf.putInt(attr.data)
                    }
                    out.write(buf.array())
                }
                is AxmlNode.EndElement -> {
                    val buf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
                    buf.putShort(CHUNK_END_ELEMENT.toShort())
                    buf.putShort(16)
                    buf.putInt(24)
                    buf.putInt(node.lineNumber)
                    buf.putInt(node.comment)
                    buf.putInt(node.ns)
                    buf.putInt(node.name)
                    out.write(buf.array())
                }
                is AxmlNode.Cdata -> {
                    val buf = ByteBuffer.allocate(28).order(ByteOrder.LITTLE_ENDIAN)
                    buf.putShort(CHUNK_CDATA.toShort())
                    buf.putShort(16)
                    buf.putInt(28)
                    buf.putInt(node.lineNumber)
                    buf.putInt(node.comment)
                    buf.putInt(node.dataIdx)
                    buf.putShort(node.typedSize.toShort())
                    buf.put(node.res0.toByte())
                    buf.put(node.dataType.toByte())
                    buf.putInt(node.data)
                    out.write(buf.array())
                }
            }
        }
        return out.toByteArray()
    }
}
