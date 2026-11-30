package com.example.data.parser

import com.example.data.model.BudgetCategory
import java.security.MessageDigest
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

data class ParsedBankPayment(
    val merchant: String,
    val amountCents: Long,
    val paymentDateMillis: Long,
    val externalPaymentId: String,
    val note: String? = null
)

object FormatUtils {
    private val currencyFormat: NumberFormat
        get() = NumberFormat.getCurrencyInstance(Locale.US)

    fun formatCents(cents: Long): String = currencyFormat.format(cents / 100.0)

    fun formatDate(millis: Long): String {
        val formatter = SimpleDateFormat("MMM d, yyyy", Locale.US)
        return formatter.format(Date(millis))
    }

    fun formatShortDate(millis: Long): String {
        val formatter = SimpleDateFormat("MMM d", Locale.US)
        return formatter.format(Date(millis))
    }

    fun monthKeyFromMillis(millis: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        return String.format(Locale.US, "%04d-%02d", year, month)
    }

    fun currentMonthKey(): String = monthKeyFromMillis(System.currentTimeMillis())

    fun shiftMonthKey(monthKey: String, deltaMonths: Int): String {
        val parts = monthKey.split("-")
        val cal = Calendar.getInstance()
        if (parts.size == 2) {
            val year = parts[0].toIntOrNull() ?: cal.get(Calendar.YEAR)
            val month = (parts[1].toIntOrNull() ?: (cal.get(Calendar.MONTH) + 1)) - 1
            cal.set(Calendar.YEAR, year)
            cal.set(Calendar.MONTH, month)
            cal.set(Calendar.DAY_OF_MONTH, 1)
        }
        cal.add(Calendar.MONTH, deltaMonths)
        return String.format(
            Locale.US,
            "%04d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1
        )
    }

    fun formatMonthLabel(monthKey: String): String {
        val parts = monthKey.split("-")
        if (parts.size != 2) return monthKey
        val year = parts[0].toIntOrNull() ?: return monthKey
        val month = (parts[1].toIntOrNull() ?: 1) - 1
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return SimpleDateFormat("MMMM yyyy", Locale.US).format(cal.time)
    }

    fun parseDollarsToCents(input: String): Long? {
        val cleaned = input.replace("$", "").replace(",", "").trim()
        val value = cleaned.toDoubleOrNull() ?: return null
        val cents = (value * 100.0).roundToLong()
        return if (cents in 1L..1_000_000_000L) cents else null
    }
}

object CategoryAutoMatcher {
    private val rules: List<Pair<List<String>, List<String>>> = listOf(
        listOf("grocery", "groceries", "food", "market", "supermarket") to listOf(
            "trader joe", "whole foods", "kroger", "aldi", "safeway", "publix", "wegmans", "sprouts", "costco", "walmart"
        ),
        listOf("dining", "restaurant", "coffee", "eat") to listOf(
            "starbucks", "chipotle", "mcdonald", "doordash", "ubereats", "grubhub", "cafe", "coffee", "pizza", "bistro", "grill", "panera"
        ),
        listOf("transport", "transit", "auto", "car", "gas") to listOf(
            "uber", "lyft", "shell", "chevron", "exxon", "bp", "metro", "transit", "parking", "toll", "airline"
        ),
        listOf("utilities", "bills", "internet", "electric") to listOf(
            "electric", "water", "gas co", "internet", "comcast", "xfinity", "verizon", "at&t", "t-mobile", "pg&e", "coned"
        ),
        listOf("housing", "rent", "home", "mortgage") to listOf(
            "rent", "mortgage", "apartments", "property", "hoa", "home depot", "lowe's"
        ),
        listOf("entertainment", "stream", "media", "fun") to listOf(
            "netflix", "spotify", "hulu", "disney", "amc", "cinema", "steam", "playstation", "nintendo"
        ),
        listOf("health", "medical", "pharmacy", "fitness") to listOf(
            "cvs", "walgreens", "pharmacy", "dental", "clinic", "hospital", "gym", "equinox", "planet fitness"
        ),
        listOf("shopping", "retail", "clothes") to listOf(
            "amazon", "target", "best buy", "apple", "uniqlo", "nike", "ikea", "nordstrom"
        )
    )

    fun suggestCategoryId(
        merchant: String,
        hintCategory: String?,
        categories: List<BudgetCategory>
    ): String {
        if (categories.isEmpty()) return ""
        val hay = "${merchant.lowercase(Locale.US)} ${hintCategory.orEmpty().lowercase(Locale.US)}"

        for ((categoryKeywords, merchantKeywords) in rules) {
            if (merchantKeywords.any { hay.contains(it) } || categoryKeywords.any { hay.contains(it) }) {
                val match = categories.firstOrNull { cat ->
                    val catLower = cat.name.lowercase(Locale.US)
                    categoryKeywords.any { catLower.contains(it) }
                }
                if (match != null) return match.id
            }
        }

        val directMatch = categories.firstOrNull { cat ->
            hay.contains(cat.name.lowercase(Locale.US))
        }
        return directMatch?.id ?: categories.first().id
    }
}

object BankStatementParser {

    fun parse(fileName: String, content: String): List<ParsedBankPayment> {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return emptyList()

        val lowerName = fileName.lowercase(Locale.US)
        return if (lowerName.endsWith(".ofx") || lowerName.endsWith(".qfx") || trimmed.contains("<OFX>", ignoreCase = true) || trimmed.contains("<STMTTRN>", ignoreCase = true)) {
            parseOfx(trimmed)
        } else {
            parseCsv(trimmed)
        }
    }

    fun parseOfx(content: String): List<ParsedBankPayment> {
        val blocks = Regex("(?is)<STMTTRN>(.*?)</STMTTRN>").findAll(content).toList()
        val results = mutableListOf<ParsedBankPayment>()
        val fallbackSplits = if (blocks.isEmpty()) content.split(Regex("(?i)<STMTTRN>")).drop(1) else emptyList()
        val rawEntries = if (blocks.isNotEmpty()) blocks.map { it.groupValues[1] } else fallbackSplits

        rawEntries.forEachIndexed { index, block ->
            val rawAmt = extractOfxTag(block, "TRNAMT")?.toDoubleOrNull() ?: return@forEachIndexed
            // Bank payments are typically negative in OFX; skip positive deposits/credits unless TRNTYPE=DEBIT
            val trnType = extractOfxTag(block, "TRNTYPE")?.uppercase(Locale.US) ?: ""
            val isPayment = rawAmt < 0.0 || trnType == "DEBIT" || trnType == "PAYMENT" || trnType == "POS"
            if (!isPayment) return@forEachIndexed

            val amountCents = (abs(rawAmt) * 100.0).roundToLong()
            if (amountCents !in 1L..1_000_000_000L) return@forEachIndexed

            val name = extractOfxTag(block, "NAME")?.trim().orEmpty()
            val memo = extractOfxTag(block, "MEMO")?.trim().orEmpty()
            val merchant = (name.ifBlank { memo }).ifBlank { "Bank Payment" }.take(120)
            val rawDate = extractOfxTag(block, "DTPOSTED").orEmpty()
            val millis = parseDateMillis(rawDate) ?: System.currentTimeMillis()
            val fitId = extractOfxTag(block, "FITID")?.trim().orEmpty()
            val externalId = fitId.ifBlank { stableHash("ofx_${index}_${merchant}_${amountCents}_$millis") }.take(160)
            val note = if (memo.isNotBlank() && memo != merchant) memo.take(200) else null

            results += ParsedBankPayment(
                merchant = merchant,
                amountCents = amountCents,
                paymentDateMillis = millis,
                externalPaymentId = externalId,
                note = note
            )
        }
        return results
    }

    fun parseCsv(content: String): List<ParsedBankPayment> {
        val lines = content.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size < 2) return emptyList()

        val header = splitCsvLine(lines.first()).map { it.lowercase(Locale.US).trim() }
        val dateIdx = header.indexOfFirst { it.contains("date") }
        val descIdx = header.indexOfFirst {
            it.contains("description") || it.contains("merchant") || it.contains("payee") || it.contains("name") || it.contains("details") || it.contains("memo")
        }
        val amountIdx = header.indexOfFirst { it == "amount" || it.contains("amount") }
        val debitIdx = header.indexOfFirst { it.contains("debit") || it.contains("outflow") || it.contains("withdrawal") }
        val creditIdx = header.indexOfFirst { it.contains("credit") || it.contains("inflow") || it.contains("deposit") }
        val typeIdx = header.indexOfFirst { it == "type" || it.contains("transaction type") }
        val noteIdx = header.indexOfFirst { it.contains("memo") || it.contains("note") || it.contains("category") }

        if (descIdx == -1 && amountIdx == -1 && debitIdx == -1) return emptyList()

        val hasNegativeAmountsInFile = lines.drop(1).any { line ->
            val cols = splitCsvLine(line)
            val raw = cols.getOrNull(amountIdx)?.let { cleanAmount(it) }
            raw != null && raw < 0.0
        }

        val results = mutableListOf<ParsedBankPayment>()
        lines.drop(1).forEachIndexed { index, line ->
            val cols = splitCsvLine(line)
            if (cols.isEmpty()) return@forEachIndexed

            val merchantRaw = cols.getOrNull(if (descIdx >= 0) descIdx else 1)?.trim().orEmpty()
            if (merchantRaw.isBlank()) return@forEachIndexed

            val amountCents: Long = when {
                debitIdx >= 0 -> {
                    val debitVal = cols.getOrNull(debitIdx)?.let { cleanAmount(it) } ?: 0.0
                    val creditVal = if (creditIdx >= 0) cols.getOrNull(creditIdx)?.let { cleanAmount(it) } ?: 0.0 else 0.0
                    if (abs(debitVal) <= 0.001 || abs(creditVal) > 0.001) return@forEachIndexed
                    (abs(debitVal) * 100.0).roundToLong()
                }
                amountIdx >= 0 -> {
                    val amtVal = cols.getOrNull(amountIdx)?.let { cleanAmount(it) } ?: return@forEachIndexed
                    val rowType = cols.getOrNull(typeIdx)?.lowercase(Locale.US).orEmpty()
                    if (rowType.contains("credit") || rowType.contains("deposit") || rowType.contains("refund")) {
                        return@forEachIndexed
                    }
                    if (hasNegativeAmountsInFile && amtVal > 0.0 && !rowType.contains("debit")) {
                        return@forEachIndexed
                    }
                    (abs(amtVal) * 100.0).roundToLong()
                }
                else -> return@forEachIndexed
            }

            if (amountCents !in 1L..1_000_000_000L) return@forEachIndexed

            val dateRaw = cols.getOrNull(if (dateIdx >= 0) dateIdx else 0).orEmpty()
            val millis = parseDateMillis(dateRaw) ?: System.currentTimeMillis()
            val merchant = merchantRaw.take(120)
            val noteRaw = cols.getOrNull(noteIdx)?.trim()?.takeIf { it.isNotBlank() && !it.equals(merchant, ignoreCase = true) }?.take(200)
            val externalId = stableHash("csv_${index}_${dateRaw}_${merchant}_${amountCents}").take(160)

            results += ParsedBankPayment(
                merchant = merchant,
                amountCents = amountCents,
                paymentDateMillis = millis,
                externalPaymentId = externalId,
                note = noteRaw
            )
        }
        return results
    }

    private fun extractOfxTag(block: String, tag: String): String? {
        val regex = Regex("(?i)<$tag>([^<\\r\\n]+)")
        return regex.find(block)?.groupValues?.getOrNull(1)
    }

    private fun cleanAmount(raw: String): Double? {
        val normalized = raw.trim()
            .replace("$", "")
            .replace("£", "")
            .replace("€", "")
            .replace(",", "")
            .let {
                if (it.startsWith("(") && it.endsWith(")")) {
                    "-" + it.substring(1, it.length - 1)
                } else {
                    it
                }
            }
        return normalized.toDoubleOrNull()
    }

    private fun splitCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == ',' && !inQuotes -> {
                    result.add(current.toString().trim())
                    current.clear()
                }
                else -> current.append(ch)
            }
            i++
        }
        result.add(current.toString().trim())
        return result
    }

    fun parseDateMillis(raw: String): Long? {
        val cleaned = raw.trim()
        if (cleaned.isEmpty()) return null

        // Handle OFX YYYYMMDDHHMMSS or YYYYMMDD
        val ofxDigits = cleaned.takeWhile { it.isDigit() }
        if (ofxDigits.length >= 8 && cleaned.all { it.isDigit() || it == '.' || it == '[' || it == ']' || it == ':' || it == '-' || it == 'G' || it == 'M' || it == 'T' }) {
            val ymd = ofxDigits.substring(0, 8)
            try {
                val fmt = SimpleDateFormat("yyyyMMdd", Locale.US).apply { isLenient = false }
                return fmt.parse(ymd)?.time
            } catch (_: Exception) {
            }
        }

        val patterns = listOf("yyyy-MM-dd", "MM/dd/yyyy", "M/d/yyyy", "dd/MM/yyyy", "yyyy/MM/dd", "MMM d, yyyy")
        for (pattern in patterns) {
            try {
                val fmt = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
                val parsed = fmt.parse(cleaned)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun stableHash(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.take(16).joinToString("") { "%02x".format(it) }
    }
}
