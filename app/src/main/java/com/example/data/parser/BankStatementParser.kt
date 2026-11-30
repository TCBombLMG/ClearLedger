package com.example.data.parser

import com.example.data.model.BudgetCategory
import com.example.data.model.PaymentDirection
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
    val direction: PaymentDirection = PaymentDirection.OUTGOING,
    val note: String? = null,
    val cardMask: String? = null,
    val detectedBankName: String? = null
)

object FormatUtils {
    private val currencyFormat: NumberFormat
        get() = NumberFormat.getCurrencyInstance(Locale.UK)

    fun formatCents(cents: Long): String = currencyFormat.format(cents / 100.0)

    fun formatDate(millis: Long): String {
        val formatter = SimpleDateFormat("d MMM yyyy", Locale.UK)
        return formatter.format(Date(millis))
    }

    fun formatShortDate(millis: Long): String {
        val formatter = SimpleDateFormat("d MMM", Locale.UK)
        return formatter.format(Date(millis))
    }

    fun monthKeyFromMillis(millis: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        return String.format(Locale.UK, "%04d-%02d", year, month)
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
            Locale.UK,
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
        return SimpleDateFormat("MMMM yyyy", Locale.UK).format(cal.time)
    }

    fun parseCurrencyToCents(input: String): Long? {
        val cleaned = input
            .replace("£", "")
            .replace("$", "")
            .replace("€", "")
            .replace(",", "")
            .trim()
        val value = cleaned.toDoubleOrNull() ?: return null
        val cents = (value * 100.0).roundToLong()
        return if (cents in 1L..1_000_000_000L) cents else null
    }
}

object CategoryAutoMatcher {
    private val rules: List<Pair<List<String>, List<String>>> = listOf(
        listOf("grocery", "groceries", "food", "market", "supermarket") to listOf(
            "tesco", "sainsbury", "asda", "morrisons", "aldi", "lidl", "waitrose",
            "co-op", "coop", "marks & spencer", "m&s", "ocado", "iceland",
            "whole foods", "costco"
        ),
        listOf("dining", "restaurant", "coffee", "eat") to listOf(
            "pret", "costa", "greggs", "nero", "caffe nero", "nando", "wagamama",
            "deliveroo", "just eat", "uber eats", "starbucks", "mcdonald",
            "leon", "gail", "cafe", "coffee", "pizza", "bistro", "pub"
        ),
        listOf("transport", "transit", "travel", "auto", "car", "petrol", "fuel") to listOf(
            "tfl", "oyster", "national rail", "trainline", "uber", "bolt",
            "shell", "bp", "esso", "texaco", "ringgo", "dart charge",
            "ulez", "congestion", "parking", "toll", "british airways", "easyjet", "ryanair"
        ),
        listOf("utilities", "bills", "internet", "electric", "energy", "water") to listOf(
            "octopus energy", "british gas", "edf", "e.on", "ovo", "thames water",
            "severn trent", "united utilities", "bt", "sky", "virgin media",
            "ee", "vodafone", "three", "o2", "giffgaff", "tv licence", "electric", "water"
        ),
        listOf("housing", "rent", "home", "mortgage", "council") to listOf(
            "rent", "mortgage", "council tax", "letting", "property", "b&q",
            "wickes", "screwfix", "homebase"
        ),
        listOf("entertainment", "stream", "media", "fun") to listOf(
            "netflix", "spotify", "disney", "odeon", "vue", "cineworld",
            "cinema", "steam", "playstation", "nintendo", "apple music"
        ),
        listOf("health", "medical", "pharmacy", "fitness") to listOf(
            "boots", "superdrug", "nhs", "pharmacy", "specsavers", "dental",
            "puregym", "the gym", "david lloyd", "nuffield", "clinic"
        ),
        listOf("shopping", "retail", "clothes") to listOf(
            "amazon", "argos", "john lewis", "currys", "next", "primark",
            "tk maxx", "dunelm", "apple", "uniqlo", "ikea", "nike", "asos"
        )
    )

    fun suggestCategoryId(
        merchant: String,
        hintCategory: String?,
        categories: List<BudgetCategory>
    ): String {
        if (categories.isEmpty()) return ""
        val hay = "${merchant.lowercase(Locale.UK)} ${hintCategory.orEmpty().lowercase(Locale.UK)}"

        for ((categoryKeywords, merchantKeywords) in rules) {
            if (merchantKeywords.any { hay.contains(it) } || categoryKeywords.any { hay.contains(it) }) {
                val match = categories.firstOrNull { cat ->
                    val catLower = cat.name.lowercase(Locale.UK)
                    categoryKeywords.any { catLower.contains(it) }
                }
                if (match != null) return match.id
            }
        }

        val directMatch = categories.firstOrNull { cat ->
            hay.contains(cat.name.lowercase(Locale.UK))
        }
        return directMatch?.id ?: categories.first().id
    }
}

object BankStatementParser {

    fun parse(fileName: String, content: String): List<ParsedBankPayment> {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return emptyList()

        val lowerName = fileName.lowercase(Locale.UK)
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
            val trnType = extractOfxTag(block, "TRNTYPE")?.uppercase(Locale.UK) ?: ""
            val isPayment = rawAmt < 0.0 || trnType == "DEBIT" || trnType == "PAYMENT" || trnType == "POS" || trnType == "DIRECTDEBIT"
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

        val header = splitCsvLine(lines.first()).map { it.lowercase(Locale.UK).trim() }
        val dateIdx = header.indexOfFirst { it.contains("date") || it == "created" }
        val descIdx = header.indexOfFirst {
            it.contains("description") || it.contains("counter party") || it.contains("merchant") ||
                it.contains("payee") || it.contains("name") || it.contains("details") ||
                it.contains("reference") || it.contains("memo")
        }
        val amountIdx = header.indexOfFirst {
            it == "amount" || it == "value" || it.contains("amount (") || it.contains("amount")
        }
        val debitIdx = header.indexOfFirst {
            it.contains("money out") || it.contains("paid out") || it.contains("debit") ||
                it.contains("outflow") || it.contains("withdrawal") || it == "out"
        }
        val creditIdx = header.indexOfFirst {
            it.contains("money in") || it.contains("paid in") || it.contains("credit") ||
                it.contains("inflow") || it.contains("deposit") || it == "in"
        }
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
                    val rowType = cols.getOrNull(typeIdx)?.lowercase(Locale.UK).orEmpty()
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

    fun parseAlertOrStatementText(
        rawText: String,
        bankHint: String? = null
    ): List<ParsedBankPayment> {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return emptyList()

        if (trimmed.contains("<OFX>", ignoreCase = true) || trimmed.contains("<STMTTRN>", ignoreCase = true)) {
            val ofxParsed = parseOfx(trimmed)
            if (ofxParsed.isNotEmpty()) return ofxParsed
        }

        val nonEmptyLines = trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (nonEmptyLines.size >= 2 && nonEmptyLines.first().contains(",")) {
            val csvParsed = parseCsv(trimmed)
            if (csvParsed.isNotEmpty()) return csvParsed
        }

        val lineMatches = nonEmptyLines.mapIndexedNotNull { idx, line ->
            parseBankAlertText(
                title = null,
                body = line,
                timestampMillis = System.currentTimeMillis() - idx * 1000L,
                bankHint = bankHint
            )
        }
        if (lineMatches.isNotEmpty()) return lineMatches

        return listOfNotNull(parseBankAlertText(title = null, body = trimmed, bankHint = bankHint))
    }

    fun parseBankAlertText(
        title: String?,
        body: String,
        timestampMillis: Long = System.currentTimeMillis(),
        packageName: String? = null,
        bankHint: String? = null
    ): ParsedBankPayment? {
        val cleanTitle = title?.trim().orEmpty()
        val cleanBody = body.trim()
        if (cleanBody.isEmpty()) return null

        val combined = if (cleanTitle.isNotEmpty()) "$cleanTitle: $cleanBody" else cleanBody
        val lower = combined.lowercase(Locale.UK)
        val profile = BankNotificationRules.resolveProfile(
            packageName = packageName,
            title = cleanTitle.ifEmpty { null },
            body = cleanBody,
            bankHint = bankHint
        )

        if (BankNotificationRules.shouldIgnoreNotification(lower, profile)) {
            return null
        }

        val balanceMarkers = listOf("available balance", "current balance", "account balance")
        val paymentActionVerbs = listOf(
            "spent", "paid", "sent", "charged", "debited", "purchase", "direct debit",
            "standing order", "received", "credit", "credited", "deposited", "refund", "refunded",
            "cashback", "faster payment", "bacs", "direct deposit", "deposit", "got paid",
            "incoming", "money in", "money out", "withdrawn", "withdrawal", "transfer",
            "payment of", "gone in", "into your", "in your account", "now in your"
        )
        if (balanceMarkers.any { lower.contains(it) } &&
            paymentActionVerbs.none { lower.contains(it) } &&
            !BankNotificationRules.hasAnyDirectionKeyword(lower, profile)
        ) {
            return null
        }

        // Strip trailing balance clause so the primary transaction amount is captured first
        val bodyForAmount = cleanBody.replace(
            Regex("""(?i)(?:new\s+|available\s+|current\s+|account\s+)?balance\s*(?:is|:)?\s*(?:[£$€]|GBP\s*)\s*[0-9,]+(?:\.[0-9]{2})?"""),
            ""
        ).trim().ifEmpty { cleanBody }

        val amountRegex = Regex("""([£$€]|(?i:GBP))\s*([0-9]{1,3}(?:,[0-9]{3})*|[0-9]+)(?:\.([0-9]{2}))?""")
        val amountMatch = amountRegex.find(bodyForAmount) ?: amountRegex.find(combined) ?: return null
        val wholePart = amountMatch.groupValues[2].replace(",", "")
        val centsPart = amountMatch.groupValues[3].ifEmpty { "00" }
        val amountDouble = "$wholePart.$centsPart".toDoubleOrNull() ?: return null
        val amountCents = (amountDouble * 100.0).roundToLong()
        if (amountCents !in 1L..1_000_000_000L) return null

        val direction = BankNotificationRules.scoreDirection(
            lowerCombined = lower,
            bodyForAmount = bodyForAmount,
            profile = profile
        )
        val cardMask = extractCardMask(combined)
        val fallbackLabel = if (direction == PaymentDirection.INCOMING) "Incoming Bank Payment" else "Bank Payment"
        val merchant = extractMerchantFromAlert(
            title = cleanTitle,
            body = bodyForAmount,
            amountToken = amountMatch.value,
            direction = direction,
            profile = profile
        ).ifBlank { fallbackLabel }.take(120)

        val timeBucket = timestampMillis / 60_000L
        val externalId = stableHash("alert_${direction.name}_${merchant.lowercase(Locale.UK)}_${amountCents}_${cardMask.orEmpty()}_$timeBucket")
            .take(160)

        return ParsedBankPayment(
            merchant = merchant,
            amountCents = amountCents,
            paymentDateMillis = timestampMillis,
            externalPaymentId = externalId,
            direction = direction,
            note = cleanBody.take(200),
            cardMask = cardMask,
            detectedBankName = profile?.institutionName
        )
    }

    fun extractCardMask(text: String): String? {
        val patterns = listOf(
            Regex("""(?i)(?:ending in|ends in|card ending|acct ending|account ending)\s*[:#*\s-]*(\d{4})\b"""),
            Regex("""(?i)(?:card|acct|account)\s*(?:number\s*)?(?:[*xX•]{2,}|\*)\s*(\d{4})\b"""),
            Regex("""[•*xX]{3,}\s*(\d{4})\b""")
        )
        for (regex in patterns) {
            val match = regex.find(text)
            if (match != null) return match.groupValues[1]
        }
        return null
    }

    private fun extractMerchantFromAlert(
        title: String,
        body: String,
        amountToken: String,
        direction: PaymentDirection,
        profile: BankNotificationRuleProfile?
    ): String {
        val isNoiseCandidate: (String) -> Boolean = { cand ->
            val l = cand.lowercase(Locale.UK)
            l.startsWith("card") ||
                l.startsWith("your ") ||
                l.startsWith("you account") ||
                l.startsWith("account") ||
                l.contains("ending in") ||
                l.contains("classic account") ||
                l.contains("club lloyds") ||
                l.contains("flexaccount") ||
                cand.matches(Regex("""^[*•xX\d\s-]{4,}$"""))
        }

        // 0. Bank-specific merchant / sender keyword patterns first
        if (profile != null) {
            for (rule in profile.merchantRules) {
                if (rule.direction != null && rule.direction != direction) continue
                val match = rule.pattern.find(body)?.groupValues?.getOrNull(1)?.trim()
                if (!match.isNullOrBlank() && !isNoiseCandidate(match)) {
                    val cleaned = cleanMerchantCandidate(match)
                    if (cleaned.isNotBlank()) return cleaned
                }
            }
        }

        val stopClause = """(?=\s+(?:on|for\s+(?:[£$€]|GBP\b)|using|with\s+(?:card|your)|from\s+(?:card|account|acct|(?:your|you|my|the)\s+(?:account|acct|card|classic|club|saver|isa)\b)|into\s+(?:your|you|account|acct)|to\s+(?:your|you|account|classic|club|saver|isa)\b|has\b|was\b|have\b|arrived\b|ending\s+in|on\s+\d|card\s+[*•xX]|••••|\*\*)|\.\s|$)"""

        // 1. Incoming peer-to-peer format: "Alex Smith sent you £45.00" or "Jamie paid you £12.50"
        if (direction == PaymentDirection.INCOMING) {
            val peerRegex = Regex("""(?i)(?:^|:\s*)([A-Za-z0-9&'.,\-\s]{2,50}?)\s+(?:sent|paid|transferred)\s+you\b""")
            val peerMatch = peerRegex.find(body)?.groupValues?.getOrNull(1)?.trim()
            if (!peerMatch.isNullOrBlank()) {
                val cleanedPeer = cleanMerchantCandidate(peerMatch)
                if (cleanedPeer.isNotBlank() && !cleanedPeer.equals("someone", ignoreCase = true)) {
                    return cleanedPeer
                }
            }
        }

        // 2. Preposition matching: for INCOMING look only for sender ("from <Name>" / "by <Name>");
        //    for OUTGOING match "at <Merchant>", "with <Merchant>", "to <Merchant>", "from <Merchant>".
        val prepositionRegex = if (direction == PaymentDirection.INCOMING) {
            Regex("""(?i)\b(?:from|by)\s+([A-Za-z0-9&'.,#*/*\-\s]{2,60}?)$stopClause""")
        } else {
            Regex("""(?i)\b(?:at|with|to|from|by)\s+([A-Za-z0-9&'.,#*/*\-\s]{2,60}?)$stopClause""")
        }
        val candidates = prepositionRegex.findAll(body).map { it.groupValues[1].trim() }.toList()
        val chosenPrep = candidates.firstOrNull { !isNoiseCandidate(it) }
        if (!chosenPrep.isNullOrBlank()) {
            return cleanMerchantCandidate(chosenPrep)
        }

        // 3. Title as merchant if title is not a generic UK bank/alert header
        val genericTitleMarkers = listOf(
            "alert", "notification", "transaction", "purchase", "payment", "faster payment", "direct debit",
            "money in", "money paid in", "paid in", "deposit", "salary", "refund", "credit",
            "monzo", "starling", "revolut", "chase", "barclays", "hsbc", "lloyds",
            "natwest", "halifax", "santander", "nationwide", "first direct", "tsb",
            "american express", "amex", "google wallet", "apple pay", "paypal"
        )
        if (title.isNotBlank() && genericTitleMarkers.none { title.lowercase(Locale.UK).contains(it) }) {
            return cleanMerchantCandidate(title)
        }

        // 4. Text before amount token if it looks like "Tesco Express: £24.50 charged..."
        val amountIndex = body.indexOf(amountToken)
        if (amountIndex > 2) {
            val before = body.substring(0, amountIndex).trim().trimEnd(':', '-', '—', '+', ' ')
            val beforeLower = before.lowercase(Locale.UK)
            val strippedPrefix = before
                .replace(
                    Regex(
                        """(?i)^(you\s+(?:spent|paid|sent|received|got\s+paid|made\s+a\s+purchase\s+of|were\s+charged)|you've\s+(?:received|had)|we've\s+(?:received|paid)|a\s+charge\s+of|purchase\s+of|payment\s+of|debit\s+of|credit\s+of|deposit\s+of|refund\s+of|bacs\s+credit\s+of|faster\s+payment\s+received|payment\s+received|money\s+paid\s+in|money\s+in|card\s+purchase\s+of|cashback\s+credited)\s*"""
                    ),
                    ""
                )
                .trim()
            if (strippedPrefix.isNotBlank() &&
                !beforeLower.endsWith("of") &&
                genericTitleMarkers.none { strippedPrefix.lowercase(Locale.UK).contains(it) }
            ) {
                return cleanMerchantCandidate(strippedPrefix)
            }
        }

        return ""
    }

    private fun cleanMerchantCandidate(raw: String): String {
        return raw.trim()
            .trimEnd('.', ',', ';', ':', '-')
            .replace(Regex("""\s+"""), " ")
    }

    private fun extractOfxTag(block: String, tag: String): String? {
        val regex = Regex("(?i)<$tag>([^<\\r\\n]+)")
        return regex.find(block)?.groupValues?.getOrNull(1)
    }

    private fun cleanAmount(raw: String): Double? {
        val normalized = raw.trim()
            .replace("£", "")
            .replace("$", "")
            .replace("€", "")
            .replace("GBP", "", ignoreCase = true)
            .replace(",", "")
            .trim()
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
                val fmt = SimpleDateFormat("yyyyMMdd", Locale.UK).apply { isLenient = false }
                return fmt.parse(ymd)?.time
            } catch (_: Exception) {
            }
        }

        val patterns = listOf(
            "dd/MM/yyyy",
            "d/M/yyyy",
            "dd-MM-yyyy",
            "dd MMM yyyy",
            "d MMM yyyy",
            "yyyy-MM-dd",
            "yyyy/MM/dd",
            "MM/dd/yyyy",
            "MMM d, yyyy"
        )
        for (pattern in patterns) {
            try {
                val fmt = SimpleDateFormat(pattern, Locale.UK).apply { isLenient = false }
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
