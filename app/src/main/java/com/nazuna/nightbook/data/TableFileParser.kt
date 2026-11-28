package com.nazuna.nightbook.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Zero-dependency table/text reader for the future attachment flow.
 *
 * XLSX is read as an OOXML zip with XmlPullParser (no POI). CSV/TSV become Markdown tables;
 * TXT/MD stay as plain text. Text encodings are decoded strictly as UTF-8 first and fall back
 * to GBK so Chinese exports from desktop Excel do not turn into mojibake.
 */
object TableFileParser {
    data class ParsedTable(
        val markdown: String,
        val sourceName: String,
        val sheetNames: List<String>,
        val truncated: Boolean,
    )

    fun parse(context: Context, uri: Uri): ParsedTable {
        val resolver = context.applicationContext.contentResolver
        val sourceName = querySourceName(context, uri) ?: "未命名文件"
        val mime = resolver.getType(uri).orEmpty().lowercase(Locale.ROOT)
        val extension = sourceName.substringAfterLast('.', "").lowercase(Locale.ROOT)

        if (extension == "xlsx" || mime == XLSX_MIME) {
            val stream = resolver.openInputStream(uri)
                ?: throw IOException("无法打开表格文件")
            return stream.use { parseXlsx(it, sourceName) }
        }

        val bytes = resolver.openInputStream(uri)?.use { input ->
            readAllLimited(input, MAX_RAW_FILE_BYTES)
        } ?: throw IOException("无法读取文件")
        val text = decodeText(bytes)

        val isCsv = extension == "csv" || mime == "text/csv"
        val isTsv = extension == "tsv" || mime == "text/tab-separated-values"
        if (isCsv || isTsv) {
            val delimiter = if (isTsv) '\t' else ','
            val allRows = parseDelimited(text, delimiter)
            val rendered = renderTable(
                rows = allRows,
                maxRows = MAX_ROWS_PER_TABLE,
                cellLimit = MAX_CELL_CHARS,
            )
            return ParsedTable(
                markdown = rendered.markdown,
                sourceName = sourceName,
                sheetNames = emptyList(),
                truncated = rendered.truncated,
            )
        }

        if (extension in setOf("txt", "md") || mime.startsWith("text/")) {
            val truncated = text.length > MAX_TEXT_CHARS
            val body = if (truncated) {
                text.take(MAX_TEXT_CHARS) +
                    "\n\n_（全文 ${text.length} 字符，已截断为前 $MAX_TEXT_CHARS 字符）_"
            } else {
                text
            }
            return ParsedTable(
                markdown = body.trim(),
                sourceName = sourceName,
                sheetNames = emptyList(),
                truncated = truncated,
            )
        }

        throw IllegalArgumentException("暂不支持该文件类型，请选择 xlsx/csv/tsv/txt/md")
    }

    // ----- XLSX -----

    private fun parseXlsx(input: InputStream, sourceName: String): ParsedTable {
        val entries = LinkedHashMap<String, ByteArray>()
        var unpackedBytes = 0L
        ZipInputStream(BufferedInputStream(input)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val path = entry.name.replace('\\', '/').trimStart('/')
                if (!entry.isDirectory && shouldKeepEntry(path)) {
                    val bytes = readAllLimited(zip, MAX_XML_ENTRY_BYTES)
                    unpackedBytes += bytes.size
                    if (unpackedBytes > MAX_XLSX_UNCOMPRESSED_BYTES) {
                        throw IOException("表格解压后过大")
                    }
                    entries[path] = bytes
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        if (entries.isEmpty()) throw IOException("这不是有效的 xlsx 文件")

        val sharedStrings = entries["xl/sharedStrings.xml"]
            ?.let(::parseSharedStrings)
            ?: emptyList()
        val sheets = resolveSheets(entries)
        if (sheets.isEmpty()) throw IOException("xlsx 中没有可读取的工作表")

        val output = StringBuilder()
        val sheetNames = ArrayList<String>(sheets.size)
        var truncated = false

        for ((index, sheet) in sheets.withIndex()) {
            sheetNames += sheet.name
            val xml = entries[sheet.path]
            val heading = "### Sheet: ${inline(sheet.name.ifBlank { "Sheet${index + 1}" })}"
            if (xml == null) {
                appendSection(output, heading + "\n_（工作表内容缺失）_")
                continue
            }
            val worksheet = parseWorksheet(xml, sharedStrings)
            val rendered = renderTable(
                rows = worksheet.rows,
                maxRows = MAX_ROWS_PER_SHEET,
                cellLimit = MAX_CELL_CHARS,
            )
            var section = "$heading\n${rendered.markdown}"
            if (rendered.truncated || worksheet.totalRows > rendered.rowsShown) {
                truncated = true
                section += "\n> 本 Sheet 共 ${worksheet.totalRows} 行，已截断为前 ${rendered.rowsShown} 行。"
            }
            if (output.length + section.length > MAX_MARKDOWN_CHARS) {
                truncated = true
                appendSection(output, "_（输出达到长度上限，后续 Sheet 已省略）_")
                break
            }
            appendSection(output, section)
        }

        val finalText = if (output.length > MAX_MARKDOWN_CHARS) {
            truncated = true
            output.toString().take(MAX_MARKDOWN_CHARS) + "\n\n_（内容达到长度上限，已截断）_"
        } else {
            output.toString().trim()
        }
        return ParsedTable(
            markdown = finalText,
            sourceName = sourceName,
            sheetNames = sheetNames,
            truncated = truncated,
        )
    }

    private fun shouldKeepEntry(path: String): Boolean =
        path == "xl/workbook.xml" ||
            path == "xl/_rels/workbook.xml.rels" ||
            path == "xl/sharedStrings.xml" ||
            (path.startsWith("xl/worksheets/") && path.endsWith(".xml"))

    private fun resolveSheets(entries: Map<String, ByteArray>): List<SheetDescriptor> {
        val workbook = entries["xl/workbook.xml"]
        val relationships = entries["xl/_rels/workbook.xml.rels"]
            ?.let(::parseRelationships)
            .orEmpty()
        val refs = workbook?.let { parseWorkbookSheets(it, relationships, entries) }.orEmpty()
        if (refs.isNotEmpty()) return refs

        return entries.keys
            .filter { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }
            .sortedWith(compareBy<String> { it.sheetNumber() }.thenBy { it })
            .mapIndexed { index, path ->
                SheetDescriptor("Sheet${index + 1}", path)
            }
    }

    private fun parseWorkbookSheets(
        bytes: ByteArray,
        relationships: Map<String, String>,
        entries: Map<String, ByteArray>,
    ): List<SheetDescriptor> {
        val result = ArrayList<SheetDescriptor>()
        try {
            val parser = newParser(bytes)
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && localName(parser) == "sheet") {
                    val name = attribute(parser, "name").orEmpty().trim()
                    val relationshipId = attribute(parser, "id")
                    val resolved = relationshipId?.let(relationships::get)
                        ?.let(::resolveXlsxPath)
                        ?.takeIf(entries::containsKey)
                    val fallback = "xl/worksheets/sheet${result.size + 1}.xml"
                        .takeIf(entries::containsKey)
                    val path = resolved ?: fallback
                    if (path != null) {
                        result += SheetDescriptor(name.ifBlank { "Sheet${result.size + 1}" }, path)
                    }
                }
                event = parser.next()
            }
        } catch (_: Exception) {
            // A malformed workbook falls back to sheetN.xml discovery below.
            return emptyList()
        }
        return result
    }

    private fun parseRelationships(bytes: ByteArray): Map<String, String> {
        val result = HashMap<String, String>()
        try {
            val parser = newParser(bytes)
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && localName(parser) == "Relationship") {
                    val id = attribute(parser, "Id")
                    val target = attribute(parser, "Target")
                    if (!id.isNullOrBlank() && !target.isNullOrBlank()) {
                        result[id] = resolveXlsxPath(target)
                    }
                }
                event = parser.next()
            }
        } catch (_: Exception) {
            return emptyMap()
        }
        return result
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val result = ArrayList<String>()
        try {
            val parser = newParser(bytes)
            var current: StringBuilder? = null
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> when (localName(parser)) {
                        "si" -> current = StringBuilder()
                        "t" -> current?.append(parser.nextText())
                    }

                    XmlPullParser.END_TAG -> if (localName(parser) == "si") {
                        current?.let { result += it.toString() }
                        current = null
                    }
                }
                event = parser.next()
            }
        } catch (_: Exception) {
            return emptyList()
        }
        return result
    }

    private fun parseWorksheet(bytes: ByteArray, sharedStrings: List<String>): Worksheet {
        val rows = ArrayList<Row>()
        var totalRows = 0
        var currentRow: MutableList<String>? = null
        var cellRef: String? = null
        var cellType: String = ""
        var cellValue: String = ""
        var inCell = false

        fun finishRow() {
            val row = currentRow ?: return
            while (row.isNotEmpty() && row.last().isBlank()) row.removeAt(row.lastIndex)
            if (row.any { it.isNotBlank() }) {
                totalRows++
                if (rows.size < MAX_ROWS_PER_SHEET) {
                    rows += Row(row.toList())
                }
            }
            currentRow = null
        }

        try {
            val parser = newParser(bytes)
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> when (localName(parser)) {
                        "row" -> {
                            finishRow()
                            currentRow = ArrayList()
                        }

                        "c" -> {
                            cellRef = attribute(parser, "r")
                            cellType = attribute(parser, "t").orEmpty()
                            cellValue = ""
                            inCell = true
                        }

                        "v" -> if (inCell) cellValue = parser.nextText()

                        "t" -> if (inCell && cellType == "inlineStr") {
                            cellValue += parser.nextText()
                        }
                    }

                    XmlPullParser.END_TAG -> when (localName(parser)) {
                        "c" -> {
                            val row = currentRow
                            if (row != null && inCell) {
                                val value = when (cellType) {
                                    "s" -> sharedStrings.getOrNull(
                                        cellValue.trim().toIntOrNull() ?: -1,
                                    ).orEmpty()

                                    "b" -> if (cellValue.trim() == "1") "TRUE" else "FALSE"
                                    else -> cellValue
                                }
                                val column = cellRef?.let(::columnIndex)?.takeIf { it >= 0 }
                                    ?: row.size
                                while (row.size < column) row += ""
                                if (row.size == column) row += value else row[column] = value
                            }
                            inCell = false
                            cellRef = null
                            cellType = ""
                            cellValue = ""
                        }

                        "row" -> finishRow()
                    }
                }
                event = parser.next()
            }
        } catch (_: Exception) {
            // Return whatever complete rows were read; the caller marks the sheet as truncated only
            // when the row budget was hit. A malformed sheet produces a readable partial table.
        }
        finishRow()
        return Worksheet(rows = rows, totalRows = totalRows)
    }

    private fun columnIndex(cellRef: String): Int {
        var value = 0
        var sawLetter = false
        for (char in cellRef) {
            val upper = char.uppercaseChar()
            if (upper !in 'A'..'Z') break
            sawLetter = true
            value = value * 26 + (upper - 'A' + 1)
        }
        return if (sawLetter) value - 1 else -1
    }

    private fun newParser(bytes: ByteArray): XmlPullParser {
        val parser = Xml.newPullParser()
        runCatching {
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        }
        parser.setInput(ByteArrayInputStream(bytes), null)
        return parser
    }

    private fun localName(parser: XmlPullParser): String =
        parser.name.substringAfter(':')

    private fun attribute(parser: XmlPullParser, name: String): String? {
        for (index in 0 until parser.attributeCount) {
            val local = parser.getAttributeName(index).substringAfter(':')
            if (local.equals(name, ignoreCase = true)) return parser.getAttributeValue(index)
        }
        return null
    }

    // ----- CSV / TSV -----

    private fun parseDelimited(text: String, delimiter: Char): List<Row> {
        val rows = ArrayList<Row>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var quoted = false
        var index = 0
        while (index < text.length) {
            val char = text[index]
            if (quoted) {
                when {
                    char == '"' && index + 1 < text.length && text[index + 1] == '"' -> {
                        field.append('"')
                        index++
                    }

                    char == '"' -> quoted = false
                    else -> field.append(char)
                }
            } else {
                when (char) {
                    '"' -> if (field.isEmpty()) quoted = true else field.append(char)
                    delimiter -> {
                        row += field.toString()
                        field.clear()
                    }

                    '\r' -> {
                        if (index + 1 < text.length && text[index + 1] == '\n') index++
                        row += field.toString()
                        field.clear()
                        if (row.any { it.isNotBlank() }) rows += Row(row.toList())
                        row = ArrayList()
                    }

                    '\n' -> {
                        row += field.toString()
                        field.clear()
                        if (row.any { it.isNotBlank() }) rows += Row(row.toList())
                        row = ArrayList()
                    }

                    else -> field.append(char)
                }
            }
            index++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row += field.toString()
            if (row.any { it.isNotBlank() }) rows += Row(row.toList())
        }
        return rows
    }

    // ----- Markdown rendering -----

    private fun renderTable(rows: List<Row>, maxRows: Int, cellLimit: Int): RenderedTable {
        val shown = if (rows.size > maxRows) rows.take(maxRows) else rows
        val truncated = rows.size > maxRows
        if (shown.isEmpty()) {
            return RenderedTable(markdown = "_（空表）_", truncated = truncated, rowsShown = 0)
        }
        val width = shown.maxOf { it.cells.size }.coerceAtLeast(1)
        val normalized = shown.map { row ->
            List(width) { column -> sanitizeCell(row.cells.getOrNull(column).orEmpty(), cellLimit) }
        }
        val builder = StringBuilder()
        appendMarkdownRow(builder, normalized.first())
        builder.append('|')
        repeat(width) { builder.append(" --- |") }
        builder.append('\n')
        normalized.drop(1).forEach { row -> appendMarkdownRow(builder, row) }
        if (truncated) {
            builder.append("\n> 共 ${rows.size} 行，已截断为前 $maxRows 行。")
        }
        return RenderedTable(
            markdown = builder.toString().trimEnd(),
            truncated = truncated,
            rowsShown = shown.size,
        )
    }

    private fun appendMarkdownRow(builder: StringBuilder, cells: List<String>) {
        builder.append('|')
        cells.forEach { cell -> builder.append(' ').append(cell).append(" |") }
        builder.append('\n')
    }

    private fun sanitizeCell(raw: String, limit: Int): String {
        val compact = raw.trim().replace("\r\n", "\n").replace('\r', '\n')
        val limited = if (compact.length > limit) compact.take(limit) + "…" else compact
        return limited.replace("\n", "<br>").replace("|", "\\|")
    }

    private fun inline(raw: String): String =
        raw.replace("\r", " ").replace("\n", " ").replace("|", "\\|").trim()

    private fun appendSection(builder: StringBuilder, section: String) {
        if (builder.isNotEmpty()) builder.append("\n\n")
        builder.append(section.trim())
    }

    // ----- Text decoding and I/O helpers -----

    private fun decodeText(bytes: ByteArray): String {
        val data = if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            bytes.copyOfRange(3, bytes.size)
        } else {
            bytes
        }
        strictDecode(data, Charsets.UTF_8)?.let { return it }
        strictDecode(data, Charset.forName("GBK"))?.let { return it }
        return String(data, Charset.forName("GBK"))
    }

    private fun strictDecode(bytes: ByteArray, charset: Charset): String? = try {
        charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (_: CharacterCodingException) {
        null
    }

    private fun querySourceName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readAllLimited(input: InputStream, limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            total += count
            if (total > limit) throw IOException("文件超过大小上限")
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun resolveXlsxPath(target: String): String {
        var path = target.substringBefore('#').substringBefore('?')
            .replace('\\', '/')
            .trim()
        if (path.startsWith("/")) path = path.trimStart('/')
        if (!path.startsWith("xl/")) path = "xl/$path"
        val parts = path.split('/')
        val stack = ArrayList<String>(parts.size)
        for (part in parts) {
            when (part) {
                "", "." -> Unit
                ".." -> if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
                else -> stack += part
            }
        }
        return stack.joinToString("/")
    }

    private fun String.sheetNumber(): Int =
        Regex("sheet(\\d+)\\.xml", RegexOption.IGNORE_CASE)
            .find(this)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: Int.MAX_VALUE

    private data class Row(val cells: List<String>)
    private data class SheetDescriptor(val name: String, val path: String)
    private data class Worksheet(val rows: List<Row>, val totalRows: Int)
    private data class RenderedTable(
        val markdown: String,
        val truncated: Boolean,
        val rowsShown: Int,
    )

    private const val MAX_ROWS_PER_SHEET = 200
    private const val MAX_ROWS_PER_TABLE = 300
    private const val MAX_CELL_CHARS = 1_000
    private const val MAX_TEXT_CHARS = 30_000
    private const val MAX_MARKDOWN_CHARS = 60_000
    private const val MAX_RAW_FILE_BYTES = 24 * 1024 * 1024
    private const val MAX_XML_ENTRY_BYTES = 12 * 1024 * 1024
    private const val MAX_XLSX_UNCOMPRESSED_BYTES = 48L * 1024L * 1024L
    private const val XLSX_MIME =
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
}
