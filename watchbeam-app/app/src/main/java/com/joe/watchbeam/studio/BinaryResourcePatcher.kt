package com.joe.watchbeam.studio

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Kotlin binary patcher for Android compiled XML (`AndroidManifest.xml`, AXML)
 * and Android Resource Table (`resources.arsc`, ARSC).
 *
 * Allows WatchBeam's Watch Face Studio to stamp any unique package ID, display name,
 * and `versionCode` directly into the pre-compiled WFF v2 base template right on the phone
 * — with zero PC or `aapt2` binary required!
 */
object BinaryResourcePatcher {

    private const val RES_STRING_POOL_TYPE = 0x0001
    private const val RES_TABLE_TYPE = 0x0002
    private const val RES_XML_TYPE = 0x0003
    private const val RES_XML_RESOURCE_MAP_TYPE = 0x0180
    private const val RES_XML_START_ELEMENT_TYPE = 0x0102
    private const val RES_TABLE_PACKAGE_TYPE = 0x0200

    private const val UTF8_FLAG = 1 shl 8
    private const val ATTR_VERSION_CODE_RES_ID = 0x0101021b
    private const val TYPE_INT_DEC = 0x10

    const val TEMPLATE_PACKAGE = "com.joe.watchbeam.wf.slot000000"
    const val TEMPLATE_FACE_NAME = "WATCHBEAM_FACE_NAME"

    /**
     * Patches `AndroidManifest.xml` (AXML):
     *  - Replaces [TEMPLATE_PACKAGE] in the XML StringPool with [newPackageName].
     *  - Updates `android:versionCode` integer attribute to [versionCode].
     *  - Updates `android:versionName` string `"1.0.0"` to [versionName].
     */
    fun patchManifestXml(
        axmlBytes: ByteArray,
        newPackageName: String,
        versionCode: Int,
        versionName: String
    ): ByteArray {
        val patchedStrings = patchRootStringPool(
            data = axmlBytes,
            expectedRootType = RES_XML_TYPE,
            replacements = mapOf(
                TEMPLATE_PACKAGE to newPackageName,
                "1.0.0" to versionName
            )
        )
        return patchVersionCodeInAxml(patchedStrings, versionCode)
    }

    /**
     * Patches `resources.arsc` (ARSC):
     *  - Replaces [TEMPLATE_FACE_NAME] in the Global StringPool with [newDisplayName].
     *  - Updates the fixed 256-byte `ResTable_package.name` field to [newPackageName].
     */
    fun patchResourcesArsc(
        arscBytes: ByteArray,
        newPackageName: String,
        newDisplayName: String
    ): ByteArray {
        val patchedStrings = patchRootStringPool(
            data = arscBytes,
            expectedRootType = RES_TABLE_TYPE,
            replacements = mapOf(
                TEMPLATE_FACE_NAME to newDisplayName,
                TEMPLATE_PACKAGE to newPackageName
            )
        )
        return patchPackageNameInArsc(patchedStrings, newPackageName)
    }

    /**
     * Patches ANY compiled `AndroidManifest.xml` (AXML) with an arbitrary old -> new package name
     * and updated `android:versionCode`.
     */
    fun patchManifestXmlArbitrary(
        axmlBytes: ByteArray,
        oldPackageName: String?,
        newPackageName: String?,
        newVersionCode: Int?
    ): ByteArray {
        var result = axmlBytes
        if (!oldPackageName.isNullOrBlank() && !newPackageName.isNullOrBlank() && oldPackageName != newPackageName) {
            result = patchRootStringPool(
                data = result,
                expectedRootType = RES_XML_TYPE,
                replacements = mapOf(oldPackageName to newPackageName)
            )
        }
        if (newVersionCode != null && newVersionCode > 0) {
            result = patchVersionCodeInAxml(result, newVersionCode)
        }
        return result
    }

    /**
     * Patches ANY compiled `resources.arsc` (ARSC) with an optional new package name and/or display label.
     */
    fun patchResourcesArscArbitrary(
        arscBytes: ByteArray,
        oldPackageName: String?,
        newPackageName: String?,
        oldDisplayName: String?,
        newDisplayName: String?
    ): ByteArray {
        var result = arscBytes
        val replacements = linkedMapOf<String, String>()
        if (!oldDisplayName.isNullOrBlank() && !newDisplayName.isNullOrBlank() && oldDisplayName != newDisplayName) {
            replacements[oldDisplayName] = newDisplayName
        }
        if (!oldPackageName.isNullOrBlank() && !newPackageName.isNullOrBlank() && oldPackageName != newPackageName) {
            replacements[oldPackageName] = newPackageName
        }
        if (replacements.isNotEmpty()) {
            result = patchRootStringPool(
                data = result,
                expectedRootType = RES_TABLE_TYPE,
                replacements = replacements
            )
        }
        if (!newPackageName.isNullOrBlank() && newPackageName != oldPackageName) {
            result = patchPackageNameInArsc(result, newPackageName)
        }
        return result
    }

    /**
     * Reads the package name from `ResTable_package.name` inside any `resources.arsc`.
     */
    fun readPackageNameFromArsc(arscBytes: ByteArray): String? {
        val bb = ByteBuffer.wrap(arscBytes).order(ByteOrder.LITTLE_ENDIAN)
        if (arscBytes.size < 12) return null
        val rootHeaderSize = bb.getShort(2).toInt() and 0xFFFF
        var offset = rootHeaderSize
        while (offset + 8 <= arscBytes.size) {
            val type = bb.getShort(offset).toInt() and 0xFFFF
            val size = bb.getInt(offset + 4)
            if (size <= 0 || offset + size > arscBytes.size) break
            if (type == RES_TABLE_PACKAGE_TYPE && offset + 12 + 256 <= arscBytes.size) {
                val nameStart = offset + 12
                val sb = StringBuilder()
                var i = 0
                while (i < 256) {
                    val ch = bb.getShort(nameStart + i).toInt() and 0xFFFF
                    if (ch == 0) break
                    sb.append(ch.toChar())
                    i += 2
                }
                return sb.toString().ifBlank { null }
            }
            offset += size
        }
        return null
    }

    /**
     * Reads `android:versionCode` integer attribute from any compiled `AndroidManifest.xml`.
     */
    fun readVersionCodeFromAxml(axmlBytes: ByteArray): Int? {
        val bb = ByteBuffer.wrap(axmlBytes).order(ByteOrder.LITTLE_ENDIAN)
        if (axmlBytes.size < 8) return null
        val rootHeaderSize = bb.getShort(2).toInt() and 0xFFFF
        var offset = rootHeaderSize
        var versionCodeStringIndex = -1
        while (offset + 8 <= axmlBytes.size) {
            val type = bb.getShort(offset).toInt() and 0xFFFF
            val headerSize = bb.getShort(offset + 2).toInt() and 0xFFFF
            val size = bb.getInt(offset + 4)
            if (size <= 0 || offset + size > axmlBytes.size) break
            if (type == RES_XML_RESOURCE_MAP_TYPE) {
                val count = (size - headerSize) / 4
                for (i in 0 until count) {
                    if (bb.getInt(offset + headerSize + i * 4) == ATTR_VERSION_CODE_RES_ID) {
                        versionCodeStringIndex = i
                        break
                    }
                }
            } else if (type == RES_XML_START_ELEMENT_TYPE && versionCodeStringIndex >= 0) {
                val attrExt = offset + headerSize
                val attrStart = bb.getShort(attrExt + 8).toInt() and 0xFFFF
                val attrSize = bb.getShort(attrExt + 10).toInt() and 0xFFFF
                val attrCount = bb.getShort(attrExt + 12).toInt() and 0xFFFF
                val attrsBase = attrExt + attrStart
                for (i in 0 until attrCount) {
                    val aOff = attrsBase + i * attrSize
                    if (bb.getInt(aOff + 4) == versionCodeStringIndex) {
                        val valueType = axmlBytes[aOff + 15].toInt() and 0xFF
                        if (valueType == TYPE_INT_DEC) {
                            return bb.getInt(aOff + 16)
                        }
                    }
                }
            }
            offset += size
        }
        return null
    }

    /**
     * Parses the first `ResStringPool` chunk immediately after the root header (`ResXMLTree` or `ResTable`),
     * applies [replacements], re-serializes the pool with valid 4-byte alignment, and adjusts the
     * root container chunk's total byte size.
     */
    fun patchRootStringPool(
        data: ByteArray,
        expectedRootType: Int,
        replacements: Map<String, String>
    ): ByteArray {
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val rootType = bb.getShort(0).toInt() and 0xFFFF
        val rootHeaderSize = bb.getShort(2).toInt() and 0xFFFF
        val rootSize = bb.getInt(4)
        require(rootType == expectedRootType) {
            "Unexpected root chunk type 0x${rootType.toString(16)} (expected 0x${expectedRootType.toString(16)})"
        }

        val poolOffset = rootHeaderSize
        val poolType = bb.getShort(poolOffset).toInt() and 0xFFFF
        val poolHeaderSize = bb.getShort(poolOffset + 2).toInt() and 0xFFFF
        val oldPoolSize = bb.getInt(poolOffset + 4)
        require(poolType == RES_STRING_POOL_TYPE) {
            "Expected RES_STRING_POOL at offset $poolOffset, got 0x${poolType.toString(16)}"
        }

        val stringCount = bb.getInt(poolOffset + 8)
        val styleCount = bb.getInt(poolOffset + 12)
        val flags = bb.getInt(poolOffset + 16)
        val stringsStart = bb.getInt(poolOffset + 20)
        val stylesStart = bb.getInt(poolOffset + 24)
        val isUtf8 = (flags and UTF8_FLAG) != 0

        // Decode all existing strings
        val stringDataBase = poolOffset + stringsStart
        val strings = ArrayList<String>(stringCount)
        for (i in 0 until stringCount) {
            val relOff = bb.getInt(poolOffset + poolHeaderSize + i * 4)
            val str = if (isUtf8) {
                decodeUtf8String(data, stringDataBase + relOff)
            } else {
                decodeUtf16String(data, stringDataBase + relOff)
            }
            strings.add(replacements[str] ?: str)
        }

        // Preserve raw styles table if present
        val styleOffsetsBytes = if (styleCount > 0) {
            val styleOffPos = poolOffset + poolHeaderSize + stringCount * 4
            data.copyOfRange(styleOffPos, styleOffPos + styleCount * 4)
        } else {
            ByteArray(0)
        }
        val stylesDataBytes = if (styleCount > 0 && stylesStart > 0) {
            data.copyOfRange(poolOffset + stylesStart, poolOffset + oldPoolSize)
        } else {
            ByteArray(0)
        }

        // Re-encode strings
        val encodedOffsets = IntArray(stringCount)
        val stringDataOut = ByteArrayOutputStream()
        for (i in 0 until stringCount) {
            encodedOffsets[i] = stringDataOut.size()
            if (isUtf8) {
                writeUtf8String(stringDataOut, strings[i])
            } else {
                writeUtf16String(stringDataOut, strings[i])
            }
        }
        // Pad string data to 4-byte boundary
        while (stringDataOut.size() % 4 != 0) {
            stringDataOut.write(0)
        }
        val newStringsData = stringDataOut.toByteArray()

        val newStringsStart = poolHeaderSize + stringCount * 4 + styleCount * 4
        val newStylesStart = if (styleCount > 0) newStringsStart + newStringsData.size else 0
        var newPoolSize = newStringsStart + newStringsData.size + stylesDataBytes.size
        val poolTrailingPad = (4 - (newPoolSize % 4)) % 4
        newPoolSize += poolTrailingPad

        // Build new ResStringPool chunk
        val newPool = ByteArray(newPoolSize)
        val pb = ByteBuffer.wrap(newPool).order(ByteOrder.LITTLE_ENDIAN)
        pb.putShort(0, RES_STRING_POOL_TYPE.toShort())
        pb.putShort(2, poolHeaderSize.toShort())
        pb.putInt(4, newPoolSize)
        pb.putInt(8, stringCount)
        pb.putInt(12, styleCount)
        pb.putInt(16, flags)
        pb.putInt(20, newStringsStart)
        pb.putInt(24, newStylesStart)

        var cursor = poolHeaderSize
        for (off in encodedOffsets) {
            pb.putInt(cursor, off)
            cursor += 4
        }
        if (styleOffsetsBytes.isNotEmpty()) {
            System.arraycopy(styleOffsetsBytes, 0, newPool, cursor, styleOffsetsBytes.size)
            cursor += styleOffsetsBytes.size
        }
        System.arraycopy(newStringsData, 0, newPool, newStringsStart, newStringsData.size)
        if (stylesDataBytes.isNotEmpty()) {
            System.arraycopy(stylesDataBytes, 0, newPool, newStylesStart, stylesDataBytes.size)
        }

        // Reassemble entire binary (rootHeader + newPool + remaining chunks)
        val tailStart = poolOffset + oldPoolSize
        val tailSize = data.size - tailStart
        val newRootSize = rootSize + (newPoolSize - oldPoolSize)
        val out = ByteArray(rootHeaderSize + newPoolSize + tailSize)
        System.arraycopy(data, 0, out, 0, rootHeaderSize)
        System.arraycopy(newPool, 0, out, rootHeaderSize, newPoolSize)
        System.arraycopy(data, tailStart, out, rootHeaderSize + newPoolSize, tailSize)

        ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN).putInt(4, newRootSize)
        return out
    }

    private fun patchVersionCodeInAxml(axml: ByteArray, newVersionCode: Int): ByteArray {
        val out = axml.copyOf()
        val bb = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        val rootHeaderSize = bb.getShort(2).toInt() and 0xFFFF

        var offset = rootHeaderSize
        var versionCodeStringIndex = -1

        while (offset + 8 <= out.size) {
            val type = bb.getShort(offset).toInt() and 0xFFFF
            val headerSize = bb.getShort(offset + 2).toInt() and 0xFFFF
            val size = bb.getInt(offset + 4)
            if (size <= 0 || offset + size > out.size) break

            if (type == RES_XML_RESOURCE_MAP_TYPE) {
                val count = (size - headerSize) / 4
                for (i in 0 until count) {
                    val resId = bb.getInt(offset + headerSize + i * 4)
                    if (resId == ATTR_VERSION_CODE_RES_ID) {
                        versionCodeStringIndex = i
                        break
                    }
                }
            } else if (type == RES_XML_START_ELEMENT_TYPE && versionCodeStringIndex >= 0) {
                // ResXMLTree_attrExt starts at offset + headerSize (size 20 bytes before attributes)
                val attrExt = offset + headerSize
                val attrStart = bb.getShort(attrExt + 8).toInt() and 0xFFFF
                val attrSize = bb.getShort(attrExt + 10).toInt() and 0xFFFF
                val attrCount = bb.getShort(attrExt + 12).toInt() and 0xFFFF
                val attrsBase = attrExt + attrStart
                for (i in 0 until attrCount) {
                    val aOff = attrsBase + i * attrSize
                    val nameIdx = bb.getInt(aOff + 4)
                    if (nameIdx == versionCodeStringIndex) {
                        val valueType = out[aOff + 15].toInt() and 0xFF
                        if (valueType == TYPE_INT_DEC) {
                            bb.putInt(aOff + 16, newVersionCode)
                        }
                    }
                }
            }
            offset += size
        }
        return out
    }

    private fun patchPackageNameInArsc(arsc: ByteArray, newPackageName: String): ByteArray {
        val out = arsc.copyOf()
        val bb = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        val rootHeaderSize = bb.getShort(2).toInt() and 0xFFFF

        var offset = rootHeaderSize
        while (offset + 8 <= out.size) {
            val type = bb.getShort(offset).toInt() and 0xFFFF
            val size = bb.getInt(offset + 4)
            if (size <= 0 || offset + size > out.size) break

            if (type == RES_TABLE_PACKAGE_TYPE) {
                // ResTable_package: 8-byte header + 4-byte id + 256-byte name (128 UTF-16LE chars)
                val nameStart = offset + 12
                val encoded = newPackageName.toByteArray(Charsets.UTF_16LE)
                require(encoded.size <= 254) { "Package name too long for ARSC: $newPackageName" }
                java.util.Arrays.fill(out, nameStart, nameStart + 256, 0.toByte())
                System.arraycopy(encoded, 0, out, nameStart, encoded.size)
                break
            }
            offset += size
        }
        return out
    }

    private fun decodeUtf8String(data: ByteArray, start: Int): String {
        var pos = start
        // 1. Skip UTF-16 char count varint
        val c1 = data[pos++].toInt() and 0xFF
        if ((c1 and 0x80) != 0) pos++
        // 2. Read UTF-8 byte length varint
        val b1 = data[pos++].toInt() and 0xFF
        val byteLen = if ((b1 and 0x80) != 0) {
            val b2 = data[pos++].toInt() and 0xFF
            ((b1 and 0x7F) shl 8) or b2
        } else {
            b1
        }
        return String(data, pos, byteLen, Charsets.UTF_8)
    }

    private fun writeUtf8String(out: ByteArrayOutputStream, str: String) {
        val utf16Len = str.length
        if (utf16Len >= 0x80) {
            out.write(((utf16Len shr 8) and 0x7F) or 0x80)
            out.write(utf16Len and 0xFF)
        } else {
            out.write(utf16Len)
        }
        val utf8 = str.toByteArray(Charsets.UTF_8)
        if (utf8.size >= 0x80) {
            out.write(((utf8.size shr 8) and 0x7F) or 0x80)
            out.write(utf8.size and 0xFF)
        } else {
            out.write(utf8.size)
        }
        out.write(utf8)
        out.write(0)
    }

    private fun decodeUtf16String(data: ByteArray, start: Int): String {
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        var pos = start
        val first = bb.getShort(pos).toInt() and 0xFFFF
        pos += 2
        val charLen = if ((first and 0x8000) != 0) {
            val second = bb.getShort(pos).toInt() and 0xFFFF
            pos += 2
            ((first and 0x7FFF) shl 16) or second
        } else {
            first
        }
        return String(data, pos, charLen * 2, Charsets.UTF_16LE)
    }

    private fun writeUtf16String(out: ByteArrayOutputStream, str: String) {
        val len = str.length
        if (len >= 0x8000) {
            val hi = ((len shr 16) and 0x7FFF) or 0x8000
            val lo = len and 0xFFFF
            out.write(hi and 0xFF)
            out.write((hi shr 8) and 0xFF)
            out.write(lo and 0xFF)
            out.write((lo shr 8) and 0xFF)
        } else {
            out.write(len and 0xFF)
            out.write((len shr 8) and 0xFF)
        }
        out.write(str.toByteArray(Charsets.UTF_16LE))
        out.write(0)
        out.write(0)
    }
}
