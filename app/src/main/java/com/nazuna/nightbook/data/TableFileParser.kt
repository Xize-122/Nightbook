package com.nazuna.nightbook.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.ZipFile

/**
 * Reads files returned by Android's document picker.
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
        val warnings: List<String> = emptyList(),
    ) {
        fun importNotice(message: String): String = when {
            warnings.isNotEmpty() -> "$message ${warnings.joinToString("；")}。"
            truncated -> "$message 部分内容已截断。"
            else -> message
        }
    }

    fun parse(context: Context, uri: Uri): ParsedTable {
        val resolver = context.applicationContext.contentResolver
        val sourceName = querySourceName(context, uri)?.takeIf { it.isNotBlank() } ?: "未命名文件"
        val mime = resolver.getType(uri).orEmpty().lowercase(Locale.ROOT)
        val extension = sourceName.substringAfterLast('.', "").lowercase(Locale.ROOT)

        val bytes = resolver.openInputStream(uri)?.buffered()?.use { input ->
            input.mark(4)
            val header = ByteArray(4)
            var size = 0
            while (size < header.size) {
                val count = input.read(header, size, header.size - size)
                if (count < 0) break
                size += count
            }
            input.reset()
            val isZip = size == 4 && header.contentEquals(byteArrayOf(0x50, 0x4b, 0x03, 0x04))
            if (extension == "xlsx" || mime == XLSX_MIME || isZip) {
                if (!isZip) throw IOException("文件不是可读取的 XLSX，可能已损坏或加密")
                return parseXlsx(input, sourceName, context.cacheDir)
            }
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
            if (allRows.none { row -> row.cells.any { it.isNotBlank() } }) throw IOException("工作表没有可读取的内容")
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
                markdown = body.trim().ifEmpty { throw IOException("文件没有可读取的内容") },
                sourceName = sourceName,
                sheetNames = emptyList(),
                truncated = truncated,
            )
        }

        throw IllegalArgumentException("暂不支持该文件类型，请选择 xlsx/csv/tsv/txt/md")
    }

    // ----- XLSX -----

    internal fun parseXlsx(input: InputStream, sourceName: String, cacheDirectory: File): ParsedTable {
        val entries = readXlsxEntries(input, cacheDirectory)
        if (entries.isEmpty()) throw IOException("这不是有效的 xlsx 文件")

        val sharedStrings = entries["xl/sharedStrings.xml"]
            ?.let(::parseSharedStrings)
            ?: emptyList()
        val sheets = resolveSheets(entries)
        if (sheets.isEmpty()) throw IOException("xlsx 中没有可读取的工作表")

        val output = StringBuilder()
        val sheetNames = sheets.map { it.name }
        val warnings = mutableListOf<String>()
        var hasData = false

        for ((index, sheet) in sheets.withIndex()) {
            val remaining = MAX_XLSX_REVIEW_CHARS - output.length
            if (remaining < 160) {
                warnings += "已达内容上限，未纳入 ${sheets.drop(index).joinToString("、") { it.name }}"
                break
            }
            val xml = entries[sheet.path]
            val heading = "### ${inline(sheet.name)}"
            if (xml == null) {
                warnings += "「${sheet.name}」缺少工作表数据"
                continue
            }
            val worksheet = try {
                parseWorksheet(xml, sharedStrings)
            } catch (error: org.xmlpull.v1.XmlPullParserException) {
                warnings += "「${sheet.name}」无法读取"
                continue
            }
            if (worksheet.totalRows == 0) continue
            val rendered = renderTable(
                rows = worksheet.rows,
                maxRows = MAX_ROWS_PER_SHEET,
                cellLimit = MAX_CELL_CHARS,
                charLimit = maxOf(80, remaining / (sheets.size - index) - heading.length - 76),
            )
            var section = "$heading\n${rendered.markdown}"
            if (rendered.truncated || worksheet.totalRows > rendered.rowsShown) {
                val clipped = "「${sheet.name}」共 ${worksheet.totalRows} 行，纳入 ${rendered.rowsShown} 行，部分内容可能已截断"
                warnings += clipped
                section += "\n> $clipped。"
            }
            if (output.length + section.length + 2 > MAX_XLSX_REVIEW_CHARS) {
                warnings += "「${sheet.name}」超出内容上限，未纳入"
                continue
            }
            hasData = true
            appendSection(output, section)
        }

        if (!hasData) throw IOException(
            warnings.joinToString("；").ifBlank { "XLSX 中没有可读取的非空单元格" },
        )
        val omittedNotices = warnings.distinct().filterNot { it in output }
        if (omittedNotices.isNotEmpty()) {
            appendSection(output, omittedNotices.joinToString("\n") { "> $it。" })
        }
        return ParsedTable(
            markdown = output.toString(),
            sourceName = sourceName,
            sheetNames = sheetNames,
            truncated = warnings.isNotEmpty(),
            warnings = warnings,
        )
    }

    private fun readXlsxEntries(input: InputStream, cacheDirectory: File): Map<String, ByteArray> {
        // Document providers may supply a stream that cannot seek. ZipFile reads sizes from the
        // central directory, including archives with ZIP64 descriptors for small entries.
        val archive = File.createTempFile("nightbook-xlsx-", ".zip", cacheDirectory)
        val entries = LinkedHashMap<String, ByteArray>()
        var unpackedBytes = 0L
        try {
            archive.outputStream().use { output ->
                copyLimited(input, output, MAX_XLSX_ARCHIVE_BYTES, "XLSX 文件超过 128 MiB")
            }
            ZipFile(archive).use { zip ->
                if (zip.size() > MAX_ZIP_ENTRIES) throw IOException("XLSX 文件条目过多")
                for (entry in zip.entries()) {
                    val path = entry.name.replace('\\', '/').trimStart('/')
                    if (entry.isDirectory || !shouldKeepEntry(path)) continue
                    val bytes = try {
                        CheckedInputStream(zip.getInputStream(entry), CRC32()).use { checked ->
                            readAllLimited(checked, MAX_XML_ENTRY_BYTES).also {
                                if (it.size.toLong() != entry.size || checked.checksum.value != entry.crc) {
                                    throw IOException("文件内容校验失败")
                                }
                            }
                        }
                    } catch (error: IOException) {
                        throw IOException("无法读取 XLSX 部件 ${path.substringAfterLast('/')}：${error.message}", error)
                    }
                    unpackedBytes += bytes.size
                    if (unpackedBytes > MAX_XLSX_UNCOMPRESSED_BYTES) throw IOException("表格解压后过大")
                    entries[path] = bytes
                }
            }
            return entries
        } finally {
            archive.delete()
        }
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
                    val fallback = if (relationships.isEmpty()) {
                        "xl/worksheets/sheet${result.size + 1}.xml".takeIf(entries::containsKey)
                    } else null
                    val path = resolved ?: fallback
                    result += SheetDescriptor(name.ifBlank { "Sheet${result.size + 1}" }, path)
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
                    if (!id.isNullOrBlank() && !target.isNullOrBlank() &&
                        attribute(parser, "Type").orEmpty().endsWith("/worksheet") &&
                        !attribute(parser, "TargetMode").equals("External", ignoreCase = true)
                    ) {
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

        run {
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
                                val column = cellRef?.let(::columnIndex) ?: row.size
                                if (column in 0 until MAX_EXCEL_COLUMNS) {
                                    while (row.size < column) row += ""
                                    if (row.size == column) row += value else row[column] = value
                                }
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
            if (value > MAX_EXCEL_COLUMNS) return -1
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

    private fun renderTable(
        rows: List<Row>, maxRows: Int, cellLimit: Int, charLimit: Int = MAX_XLSX_REVIEW_CHARS,
    ): RenderedTable {
        val shown = if (rows.size > maxRows) rows.take(maxRows) else rows
        if (shown.isEmpty()) {
            return RenderedTable(markdown = "_（空表）_", truncated = false, rowsShown = 0)
        }
        val actualWidth = shown.maxOf { it.cells.size }.coerceAtLeast(1)
        val width = minOf(actualWidth, (charLimit / 18).coerceAtLeast(1))
        val compactCellLimit = minOf(cellLimit, (charLimit / (width * 3)).coerceAtLeast(2))
        val builder = StringBuilder()
        var rowsShown = 0
        for (row in shown) {
            val renderedRow = buildString {
                appendMarkdownRow(this, List(width) { column ->
                    sanitizeCell(row.cells.getOrNull(column).orEmpty(), compactCellLimit)
                })
                if (rowsShown == 0) {
                    append('|')
                    repeat(width) { append(" --- |") }
                    append('\n')
                }
            }
            if (builder.length + renderedRow.length > charLimit) {
                if (rowsShown == 0) {
                    builder.append(renderedRow.take(charLimit)).append("…")
                    rowsShown = 1
                }
                break
            }
            builder.append(renderedRow)
            rowsShown++
        }
        val truncated = rowsShown < rows.size || width < actualWidth || shown.take(rowsShown)
            .any { row -> row.cells.take(width).any { it.length > compactCellLimit } }
        if (truncated) {
            builder.append("\n> 预览前 $rowsShown 行，部分内容已截断。")
        }
        return RenderedTable(
            markdown = builder.toString().trimEnd(),
            truncated = truncated,
            rowsShown = rowsShown,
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
        copyLimited(input, output, limit, "文件超过大小上限")
        return output.toByteArray()
    }

    private fun copyLimited(input: InputStream, output: OutputStream, limit: Int, limitMessage: String) {
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            total += count
            if (total > limit) throw IOException(limitMessage)
            output.write(buffer, 0, count)
        }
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
    private data class SheetDescriptor(val name: String, val path: String?)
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
    private const val MAX_XLSX_REVIEW_CHARS = 19_600
    private const val MAX_EXCEL_COLUMNS = 16_384
    private const val MAX_ZIP_ENTRIES = 4_096
    private const val MAX_RAW_FILE_BYTES = 24 * 1024 * 1024
    private const val MAX_XLSX_ARCHIVE_BYTES = 128 * 1024 * 1024
    private const val MAX_XML_ENTRY_BYTES = 12 * 1024 * 1024
    private const val MAX_XLSX_UNCOMPRESSED_BYTES = 48L * 1024L * 1024L
    private const val XLSX_MIME =
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
}
