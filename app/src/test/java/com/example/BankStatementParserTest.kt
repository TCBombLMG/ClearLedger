package com.example

import com.example.data.model.BudgetCategory
import com.example.data.model.CategoryColor
import com.example.data.model.CategoryIcon
import com.example.data.model.PaymentDirection
import com.example.data.parser.BankStatementParser
import com.example.data.parser.CategoryAutoMatcher
import com.example.data.parser.FormatUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        assertEquals(PaymentDirection.OUTGOING, monzo?.direction)

        val lloyds = BankStatementParser.parseBankAlertText(
            title = "Lloyds Bank",
            body = "Card ending in 9104 used at M&S Simply Food for £19.25",
            timestampMillis = 1_700_000_060_000L
        )
        assertEquals("M&S Simply Food", lloyds?.merchant)
        assertEquals(1925L, lloyds?.amountCents)
        assertEquals("9104", lloyds?.cardMask)
        assertEquals(PaymentDirection.OUTGOING, lloyds?.direction)
    }

    @Test
    fun `parseBankAlertText reads incoming UK bank payments and ignores OTPs or balance-only notices`() {
        val otp = BankStatementParser.parseBankAlertText(
            title = "Barclays Security",
            body = "Your verification code is 482910. Never share it."
        )
        val balance = BankStatementParser.parseBankAlertText(
            title = "HSBC UK",
            body = "Your available balance is £1,240.50 as of today."
        )
        assertNull(otp)
        assertNull(balance)

        val fasterPaymentIn = BankStatementParser.parseBankAlertText(
            title = "Starling Bank",
            body = "Faster Payment received: £2,500.00 from Employer Ltd."
        )
        assertEquals("Employer Ltd", fasterPaymentIn?.merchant)
        assertEquals(250000L, fasterPaymentIn?.amountCents)
        assertEquals(PaymentDirection.INCOMING, fasterPaymentIn?.direction)

        val peerTransferIn = BankStatementParser.parseBankAlertText(
            title = "Monzo",
            body = "Alex Smith sent you £45.00"
        )
        assertEquals("Alex Smith", peerTransferIn?.merchant)
        assertEquals(4500L, peerTransferIn?.amountCents)
        assertEquals(PaymentDirection.INCOMING, peerTransferIn?.direction)

        val withTrailingBalance = BankStatementParser.parseBankAlertText(
            title = "NatWest",
            body = "You received £50.00 from Sam. Available balance: £500.00"
        )
        assertEquals("Sam", withTrailingBalance?.merchant)
        assertEquals(5000L, withTrailingBalance?.amountCents)
        assertEquals(PaymentDirection.INCOMING, withTrailingBalance?.direction)

        val refundIn = BankStatementParser.parseBankAlertText(
            title = "Chase UK",
            body = "Refund of £24.99 from Amazon UK"
        )
        assertEquals("Amazon UK", refundIn?.merchant)
        assertEquals(2499L, refundIn?.amountCents)
        assertEquals(PaymentDirection.INCOMING, refundIn?.direction)

        val lloydsPaidIn = BankStatementParser.parseBankAlertText(
            title = "Lloyds Bank",
            body = "£150.00 paid in to your Classic account from ALEX SMITH"
        )
        assertEquals("ALEX SMITH", lloydsPaidIn?.merchant)
        assertEquals(15000L, lloydsPaidIn?.amountCents)
        assertEquals(PaymentDirection.INCOMING, lloydsPaidIn?.direction)

        val lloydsShortPaidIn = BankStatementParser.parseBankAlertText(
            title = "Lloyds Bank",
            body = "£85.00 was paid in"
        )
        assertEquals("Incoming Bank Payment", lloydsShortPaidIn?.merchant)
        assertEquals(8500L, lloydsShortPaidIn?.amountCents)
        assertEquals(PaymentDirection.INCOMING, lloydsShortPaidIn?.direction)

        val lloydsCredited = BankStatementParser.parseBankAlertText(
            title = "Lloyds Bank",
            body = "Account ending in 1234 credited with £420.50"
        )
        assertEquals("Incoming Bank Payment", lloydsCredited?.merchant)
        assertEquals(42050L, lloydsCredited?.amountCents)
        assertEquals("1234", lloydsCredited?.cardMask)
        assertEquals(PaymentDirection.INCOMING, lloydsCredited?.direction)

        val lloydsGoneInto = BankStatementParser.parseBankAlertText(
            title = "Lloyds Bank",
            body = "A payment of £210.00 from JANE DOE has gone into your Classic account"
        )
        assertEquals("JANE DOE", lloydsGoneInto?.merchant)
        assertEquals(21000L, lloydsGoneInto?.amountCents)
        assertEquals(PaymentDirection.INCOMING, lloydsGoneInto?.direction)

        val lloydsPaidIntoWithAmountBetween = BankStatementParser.parseBankAlertText(
            title = "Lloyds Bank",
            body = "We've paid £25.00 into your account. Balance is £900.00"
        )
        assertEquals("Incoming Bank Payment", lloydsPaidIntoWithAmountBetween?.merchant)
        assertEquals(2500L, lloydsPaidIntoWithAmountBetween?.amountCents)
        assertEquals(PaymentDirection.INCOMING, lloydsPaidIntoWithAmountBetween?.direction)

        val paidInStore = BankStatementParser.parseBankAlertText(
            title = "Lloyds Bank",
            body = "You paid in store £14.20 at Tesco Express"
        )
        assertEquals("Tesco Express", paidInStore?.merchant)
        assertEquals(1420L, paidInStore?.amountCents)
        assertEquals(PaymentDirection.OUTGOING, paidInStore?.direction)
    }

    @Test
    fun `parseAlertOrStatementText reads multi-line pasted UK alerts`() {
        val raw = """
            You paid £64.00 to Thames Water
            Your available balance is £950.00
            Starling Bank: £12.99 spent at Boots UK
            Monzo: +£12.50 from Jamie
        """.trimIndent()

        val parsed = BankStatementParser.parseAlertOrStatementText(raw)
        assertEquals(3, parsed.size)
        assertEquals("Thames Water", parsed[0].merchant)
        assertEquals(6400L, parsed[0].amountCents)
        assertEquals(PaymentDirection.OUTGOING, parsed[0].direction)
        assertEquals("Boots UK", parsed[1].merchant)
        assertEquals(1299L, parsed[1].amountCents)
        assertEquals(PaymentDirection.OUTGOING, parsed[1].direction)
        assertEquals("Jamie", parsed[2].merchant)
        assertEquals(1250L, parsed[2].amountCents)
        assertEquals(PaymentDirection.INCOMING, parsed[2].direction)
    }

    @Test
    fun `bank-specific keyword rules accurately parse notifications across UK banks and ignore non-completed notices`() {
        val starlingOut = BankStatementParser.parseBankAlertText(
            title = null,
            body = "You paid Pret A Manger £4.50",
            packageName = "com.starlingbank.android"
        )
        assertEquals("Starling Bank", starlingOut?.detectedBankName)
        assertEquals("Pret A Manger", starlingOut?.merchant)
        assertEquals(450L, starlingOut?.amountCents)
        assertEquals(PaymentDirection.OUTGOING, starlingOut?.direction)

        val starlingIn = BankStatementParser.parseBankAlertText(
            title = null,
            body = "Payment from Acme Ltd for £1,250.00",
            packageName = "com.starlingbank.android"
        )
        assertEquals("Starling Bank", starlingIn?.detectedBankName)
        assertEquals("Acme Ltd", starlingIn?.merchant)
        assertEquals(125000L, starlingIn?.amountCents)
        assertEquals(PaymentDirection.INCOMING, starlingIn?.direction)

        val revolutOut = BankStatementParser.parseBankAlertText(
            title = "Revolut",
            body = "Paid £12.80 at Uber"
        )
        assertEquals("Revolut", revolutOut?.detectedBankName)
        assertEquals("Uber", revolutOut?.merchant)
        assertEquals(1280L, revolutOut?.amountCents)
        assertEquals(PaymentDirection.OUTGOING, revolutOut?.direction)

        val santanderIn = BankStatementParser.parseBankAlertText(
            title = "Santander UK",
            body = "Credit alert: £75.00 received into your account from HMRC"
        )
        assertEquals("Santander UK", santanderIn?.detectedBankName)
        assertEquals("HMRC", santanderIn?.merchant)
        assertEquals(7500L, santanderIn?.amountCents)
        assertEquals(PaymentDirection.INCOMING, santanderIn?.direction)

        val googleWallet = BankStatementParser.parseBankAlertText(
            title = "Costa Coffee",
            body = "£3.65 • Mastercard •••• 7712",
            packageName = "com.google.android.apps.walletnfcrel"
        )
        assertEquals("Google Wallet", googleWallet?.detectedBankName)
        assertEquals("Costa Coffee", googleWallet?.merchant)
        assertEquals(365L, googleWallet?.amountCents)
        assertEquals("7712", googleWallet?.cardMask)
        assertEquals(PaymentDirection.OUTGOING, googleWallet?.direction)

        val lloydsCardRefund = BankStatementParser.parseBankAlertText(
            title = null,
            body = "Card ending in 9104 credited with £32.50",
            bankHint = "Lloyds Bank"
        )
        assertEquals("Lloyds Bank", lloydsCardRefund?.detectedBankName)
        assertEquals(3250L, lloydsCardRefund?.amountCents)
        assertEquals("9104", lloydsCardRefund?.cardMask)
        assertEquals(PaymentDirection.INCOMING, lloydsCardRefund?.direction)

        val declined = BankStatementParser.parseBankAlertText(
            title = "Monzo",
            body = "Transaction declined: £48.00 at Argos"
        )
        assertNull(declined)

        val minimumDue = BankStatementParser.parseBankAlertText(
            title = "Lloyds Bank",
            body = "Minimum payment due of £25.00 on 15 Dec"
        )
        assertNull(minimumDue)

        val nowInAccount = BankStatementParser.parseBankAlertText(
            title = "Lloyds Bank",
            body = "a payment of $2 is now in your account"
        )
        assertEquals(200L, nowInAccount?.amountCents)
        assertEquals(PaymentDirection.INCOMING, nowInAccount?.direction)
        assertEquals("Incoming Bank Payment", nowInAccount?.merchant)

        val sentToRoblox = BankStatementParser.parseBankAlertText(
            title = "Lloyds Bank",
            body = "you sent a payment of $0.03 to Roblox from you account"
        )
        assertEquals(3L, sentToRoblox?.amountCents)
        assertEquals(PaymentDirection.OUTGOING, sentToRoblox?.direction)
        assertEquals("Roblox", sentToRoblox?.merchant)
    }
}
