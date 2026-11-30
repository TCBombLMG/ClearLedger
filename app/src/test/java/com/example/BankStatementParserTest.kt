package com.example

import com.example.data.model.BudgetCategory
import com.example.data.model.CategoryColor
import com.example.data.model.CategoryIcon
import com.example.data.parser.BankStatementParser
import com.example.data.parser.CategoryAutoMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BankStatementParserTest {

    @Test
    fun `parseCsv extracts outgoing debit payments and skips positive credits`() {
        val csv = """
            Date,Description,Amount
            2026-11-28,"TRADER JOE'S #104, CA",-64.25
            2026-11-27,PAYROLL DIRECT DEPOSIT,2500.00
            2026-11-26,STARBUCKS STORE 0421,-6.75
        """.trimIndent()

        val parsed = BankStatementParser.parse("chase_nov.csv", csv)
        assertEquals(2, parsed.size)
        assertEquals("TRADER JOE'S #104, CA", parsed[0].merchant)
        assertEquals(6425L, parsed[0].amountCents)
        assertEquals("STARBUCKS STORE 0421", parsed[1].merchant)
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
            <NAME>UBER TRIP
            <MEMO>Airport ride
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

        val parsed = BankStatementParser.parse("checking.qfx", ofx)
        assertEquals(1, parsed.size)
        assertEquals("UBER TRIP", parsed[0].merchant)
        assertEquals(4290L, parsed[0].amountCents)
        assertEquals("202611250001", parsed[0].externalPaymentId)
        assertEquals("Airport ride", parsed[0].note)
    }

    @Test
    fun `autoMatcher matches merchants to user budget categories`() {
        val categories = listOf(
            BudgetCategory(id = "c1", name = "Groceries", iconKey = CategoryIcon.CART.name, colorKey = CategoryColor.EMERALD.name),
            BudgetCategory(id = "c2", name = "Dining", iconKey = CategoryIcon.RESTAURANT.name, colorKey = CategoryColor.TERRACOTTA.name),
            BudgetCategory(id = "c3", name = "Transport", iconKey = CategoryIcon.CAR.name, colorKey = CategoryColor.COBALT.name)
        )

        assertEquals("c1", CategoryAutoMatcher.suggestCategoryId("Whole Foods Market", null, categories))
        assertEquals("c2", CategoryAutoMatcher.suggestCategoryId("Chipotle Mexican Grill", null, categories))
        assertEquals("c3", CategoryAutoMatcher.suggestCategoryId("Uber *Trip", null, categories))
        assertTrue(CategoryAutoMatcher.suggestCategoryId("Unknown Store", null, categories).isNotEmpty())
    }
}
