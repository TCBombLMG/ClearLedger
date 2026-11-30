package com.example

import com.example.data.model.BudgetCategory
import com.example.data.model.CategoryColor
import com.example.data.model.CategoryIcon
import com.example.data.parser.BankStatementParser
import com.example.data.parser.CategoryAutoMatcher
import com.example.data.parser.FormatUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BankStatementParserTest {

    @Test
    fun `formatCents renders GBP currency symbol and UK formatting`() {
        assertEquals("£54.20", FormatUtils.formatCents(5420L))
        assertEquals(1845L, FormatUtils.parseCurrencyToCents("£18.45"))
    }

    @Test
    fun `parseCsv handles UK Money Out Money In columns and dd-MM-yyyy dates`() {
        val csv = """
            Date,Description,Money Out,Money In
            28/11/2026,"TESCO STORES 2314",£48.90,
            27/11/2026,EMPLOYER SALARY,,£2500.00
            26/11/2026,PRET A MANGER,£6.75,
        """.trimIndent()

        val parsed = BankStatementParser.parse("barclays_nov.csv", csv)
        assertEquals(2, parsed.size)
        assertEquals("TESCO STORES 2314", parsed[0].merchant)
        assertEquals(4890L, parsed[0].amountCents)
        assertEquals("PRET A MANGER", parsed[1].merchant)
        assertEquals(675L, parsed[1].amountCents)
    }

    @Test
    fun `parseOfx extracts STMTTRN debit entries with FITID`() {
        val ofx = """
            <OFX>
            <BANKMSGSRSV1>
            <STMTTRNRS>
            <STMTRS>
            <BANKTRANLIST>
            <STMTTRN>
            <TRNTYPE>DEBIT
            <DTPOSTED>20261125120000
            <TRNAMT>-42.90
            <FITID>202611250001
            <NAME>TFL TRAVEL CHARGE
            <MEMO>Contactless Underground
            </STMTTRN>
            <STMTTRN>
            <TRNTYPE>CREDIT
            <DTPOSTED>20261124120000
            <TRNAMT>120.00
            <FITID>202611240002
            <NAME>REFUND
            </STMTTRN>
            </BANKTRANLIST>
            </STMTRS>
            </STMTTRNRS>
            </BANKMSGSRSV1>
            </OFX>
        """.trimIndent()

        val parsed = BankStatementParser.parse("natwest.qfx", ofx)
        assertEquals(1, parsed.size)
        assertEquals("TFL TRAVEL CHARGE", parsed[0].merchant)
        assertEquals(4290L, parsed[0].amountCents)
        assertEquals("202611250001", parsed[0].externalPaymentId)
        assertEquals("Contactless Underground", parsed[0].note)
    }

    @Test
    fun `autoMatcher matches UK merchants to user budget categories`() {
        val categories = listOf(
            BudgetCategory(id = "c1", name = "Groceries", iconKey = CategoryIcon.CART.name, colorKey = CategoryColor.EMERALD.name),
            BudgetCategory(id = "c2", name = "Dining", iconKey = CategoryIcon.RESTAURANT.name, colorKey = CategoryColor.TERRACOTTA.name),
            BudgetCategory(id = "c3", name = "Transport", iconKey = CategoryIcon.CAR.name, colorKey = CategoryColor.COBALT.name),
            BudgetCategory(id = "c4", name = "Utilities", iconKey = CategoryIcon.BOLT.name, colorKey = CategoryColor.TEAL.name),
            BudgetCategory(id = "c5", name = "Health", iconKey = CategoryIcon.HEART.name, colorKey = CategoryColor.ROSE.name)
        )

        assertEquals("c1", CategoryAutoMatcher.suggestCategoryId("Sainsburys Supermarket", null, categories))
        assertEquals("c2", CategoryAutoMatcher.suggestCategoryId("Pret A Manger", null, categories))
        assertEquals("c3", CategoryAutoMatcher.suggestCategoryId("TfL Travel Charge", null, categories))
        assertEquals("c4", CategoryAutoMatcher.suggestCategoryId("Octopus Energy", null, categories))
        assertEquals("c5", CategoryAutoMatcher.suggestCategoryId("Boots Pharmacy", null, categories))
        assertTrue(CategoryAutoMatcher.suggestCategoryId("Unknown Corner Shop", null, categories).isNotEmpty())
    }

    @Test
    fun `parseBankAlertText parses UK bank payment notifications and extracts card mask`() {
        val monzo = BankStatementParser.parseBankAlertText(
            title = "Monzo",
            body = "You spent £18.45 at PRET A MANGER on card ending in 4821",
            timestampMillis = 1_700_000_000_000L
        )
        assertEquals("PRET A MANGER", monzo?.merchant)
        assertEquals(1845L, monzo?.amountCents)
        assertEquals("4821", monzo?.cardMask)

        val lloyds = BankStatementParser.parseBankAlertText(
            title = "Lloyds Bank",
            body = "Card ending in 9104 used at M&S Simply Food for £19.25",
            timestampMillis = 1_700_000_060_000L
        )
        assertEquals("M&S Simply Food", lloyds?.merchant)
        assertEquals(1925L, lloyds?.amountCents)
        assertEquals("9104", lloyds?.cardMask)
    }

    @Test
    fun `parseBankAlertText ignores OTPs, balance alerts, and incoming UK Faster Payments`() {
        val otp = BankStatementParser.parseBankAlertText(
            title = "Barclays Security",
            body = "Your verification code is 482910. Never share it."
        )
        val balance = BankStatementParser.parseBankAlertText(
            title = "HSBC UK",
            body = "Your available balance is £1,240.50 as of today."
        )
        val fasterPaymentIn = BankStatementParser.parseBankAlertText(
            title = "Starling Bank",
            body = "Faster Payment received: £2,500.00 from Employer Ltd."
        )

        assertEquals(null, otp)
        assertEquals(null, balance)
        assertEquals(null, fasterPaymentIn)
    }

    @Test
    fun `parseAlertOrStatementText reads multi-line pasted UK alerts`() {
        val raw = """
            You paid £64.00 to Thames Water
            Your available balance is £950.00
            Starling Bank: £12.99 spent at Boots UK
        """.trimIndent()

        val parsed = BankStatementParser.parseAlertOrStatementText(raw)
        assertEquals(2, parsed.size)
        assertEquals("Thames Water", parsed[0].merchant)
        assertEquals(6400L, parsed[0].amountCents)
        assertEquals("Boots UK", parsed[1].merchant)
        assertEquals(1299L, parsed[1].amountCents)
    }
}
