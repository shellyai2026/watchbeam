package com.joe.watchbeam.preview

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Locale
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pure JVM Wear OS Watch Face Format (WFF v2) structural validator.
 *
 * Catches high-impact schema mistakes before beaming to a Galaxy Watch (Wear OS 5/6),
 * including:
 *  - Missing `res/raw/watchface.xml` (non-WFF Wear OS companion apps)
 *  - Malformed XML or missing `<WatchFace>` / `<Scene>` root elements
 *  - `<ListOption>` or `<BooleanOption>` inside `<Scene>` containing > 1 direct child element
 *    (which causes Wear OS 6 to render a completely blank screen)
 *  - Missing drawable resources referenced via `resource="..."` inside `<Scene>`
 *  - Presence of `classes.dex` inside a WFF watch face APK (Wear OS 5/6 requires resource-only WFF)
 */
object WffValidator {

    enum class Severity { ERROR, WARNING }

    data class ValidationIssue(
        val severity: Severity,
        val message: String
    )

    data class ValidationReport(
        val hasWatchFaceXml: Boolean,
        val hasDex: Boolean,
        val width: Int,
        val height: Int,
        val drawableCount: Int,
        val issues: List<ValidationIssue>
    ) {
        val errorCount: Int get() = issues.count { it.severity == Severity.ERROR }
        val warningCount: Int get() = issues.count { it.severity == Severity.WARNING }
        val isCleanWff: Boolean get() = hasWatchFaceXml && errorCount == 0
    }

    /**
     * Inspects an `.apk` file directly and validates its `res/raw/watchface.xml`
     * against all drawables packaged inside the APK.
     */
    fun validateApk(apkFile: File): ValidationReport {
        if (!apkFile.exists() || !apkFile.isFile || apkFile.length() == 0L) {
            return ValidationReport(
                hasWatchFaceXml = false,
                hasDex = false,
                width = 450,
                height = 450,
                drawableCount = 0,
                issues = listOf(ValidationIssue(Severity.ERROR, "APK file is missing or empty."))
            )
        }

        return try {
            ZipFile(apkFile).use { zip ->
                val xmlEntry = zip.getEntry("res/raw/watchface.xml")
                val hasDex = zip.getEntry("classes.dex") != null
                val drawables = LinkedHashSet<String>()
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val ze = entries.nextElement()
                    if (ze.isDirectory) continue
                    val name = ze.name
                    if (name.startsWith("res/drawable")) {
                        val lower = name.lowercase(Locale.US)
                        if (lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".xml")) {
                            val leaf = name.substringAfterLast('/')
                            val base = leaf.substringBeforeLast('.')
                            if (base.isNotEmpty()) drawables.add(base)
                        }
                    }
                }

                if (xmlEntry == null) {
                    return ValidationReport(
                        hasWatchFaceXml = false,
                        hasDex = hasDex,
                        width = 450,
                        height = 450,
                        drawableCount = drawables.size,
                        issues = listOf(
                            ValidationIssue(
                                Severity.WARNING,
                                "Not a WFF watch face (no res/raw/watchface.xml). Regular Wear OS companion apps can still be installed."
                            )
                        )
                    )
                }

                val xmlBytes = zip.getInputStream(xmlEntry).use { it.readBytes() }
                validateXmlBytes(xmlBytes, drawables, hasDex)
            }
        } catch (e: Exception) {
            ValidationReport(
                hasWatchFaceXml = false,
                hasDex = false,
                width = 450,
                height = 450,
                drawableCount = 0,
                issues = listOf(ValidationIssue(Severity.ERROR, "Failed to read APK archive: ${e.message}"))
            )
        }
    }

    /**
     * Validates raw `watchface.xml` bytes against a known set of drawable names.
     */
    fun validateXmlBytes(
        xmlBytes: ByteArray,
        availableDrawables: Set<String>,
        hasDex: Boolean = false
    ): ValidationReport {
        val issues = mutableListOf<ValidationIssue>()
        if (hasDex) {
            issues.add(
                ValidationIssue(
                    Severity.WARNING,
                    "APK contains classes.dex alongside watchface.xml. Wear OS 5/6 WFF watch faces should be resource-only (hasCode=\"false\")."
                )
            )
        }

        val doc = try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            factory.newDocumentBuilder().parse(ByteArrayInputStream(xmlBytes))
        } catch (e: Exception) {
            issues.add(ValidationIssue(Severity.ERROR, "watchface.xml is malformed XML: ${e.message}"))
            return ValidationReport(
                hasWatchFaceXml = true,
                hasDex = hasDex,
                width = 450,
                height = 450,
                drawableCount = availableDrawables.size,
                issues = issues
            )
        }

        val root = doc.documentElement
        if (root == null || root.tagName != "WatchFace") {
            issues.add(ValidationIssue(Severity.ERROR, "Root element must be <WatchFace>."))
            return ValidationReport(
                hasWatchFaceXml = true,
                hasDex = hasDex,
                width = 450,
                height = 450,
                drawableCount = availableDrawables.size,
                issues = issues
            )
        }

        val width = root.getAttribute("width").toIntOrNull() ?: 450
        val height = root.getAttribute("height").toIntOrNull() ?: 450
        val scene = directChildElements(root).firstOrNull { it.tagName == "Scene" }
        if (scene == null) {
            issues.add(ValidationIssue(Severity.ERROR, "Missing <Scene> element inside <WatchFace>."))
            return ValidationReport(
                hasWatchFaceXml = true,
                hasDex = hasDex,
                width = width,
                height = height,
                drawableCount = availableDrawables.size,
                issues = issues
            )
        }

        val missingResources = LinkedHashSet<String>()
        walkElements(scene) { el ->
            when (el.tagName) {
                "ListOption" -> {
                    val children = directChildElements(el)
                    if (children.size > 1) {
                        val parentId = (el.parentNode as? Element)?.getAttribute("id").orEmpty().ifBlank { "?" }
                        val optId = el.getAttribute("id").ifBlank { "?" }
                        issues.add(
                            ValidationIssue(
                                Severity.ERROR,
                                "<ListOption id=\"$optId\"> in \"$parentId\" has ${children.size} children. WFF v2 allows only 1 child (wrap in a <Group>) — Wear OS 6 renders blank otherwise."
                            )
                        )
                    }
                }
                "BooleanOption" -> {
                    val children = directChildElements(el)
                    if (children.size > 1) {
                        val parentId = (el.parentNode as? Element)?.getAttribute("id").orEmpty().ifBlank { "?" }
                        val optId = el.getAttribute("id").ifBlank { "?" }
                        issues.add(
                            ValidationIssue(
                                Severity.ERROR,
                                "<BooleanOption id=\"$optId\"> in \"$parentId\" has ${children.size} children. WFF v2 allows only 1 child (wrap in a <Group>)."
                            )
                        )
                    }
                }
            }

            if (el.hasAttribute("resource")) {
                val res = el.getAttribute("resource").trim()
                if (res.isNotEmpty() && !res.startsWith("[") && !availableDrawables.contains(res)) {
                    missingResources.add(res)
                }
            }
        }

        missingResources.forEach { res ->
            issues.add(
                ValidationIssue(
                    Severity.ERROR,
                    "Missing drawable \"$res\" referenced in watchface.xml."
                )
            )
        }

        return ValidationReport(
            hasWatchFaceXml = true,
            hasDex = hasDex,
            width = width,
            height = height,
            drawableCount = availableDrawables.size,
            issues = issues
        )
    }

    private fun directChildElements(parent: Element): List<Element> {
        val list = mutableListOf<Element>()
        val nl = parent.childNodes
        for (i in 0 until nl.length) {
            val n = nl.item(i)
            if (n.nodeType == Node.ELEMENT_NODE && n is Element) {
                list.add(n)
            }
        }
        return list
    }

    private fun walkElements(root: Element, visitor: (Element) -> Unit) {
        visitor(root)
        val nl = root.childNodes
        for (i in 0 until nl.length) {
            val n = nl.item(i)
            if (n.nodeType == Node.ELEMENT_NODE && n is Element) {
                walkElements(n, visitor)
            }
        }
    }
}
