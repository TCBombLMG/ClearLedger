package com.example.data.parser

import com.example.data.model.PaymentDirection
import java.util.Locale

data class WeightedKeywordRule(
    val pattern: Regex,
    val weight: Int = 3
)

data class BankMerchantRule(
    val direction: PaymentDirection?,
    val pattern: Regex
)

data class BankNotificationRuleProfile(
    val institutionName: String,
    val packageIds: List<String>,
    val detectionKeywords: List<String>,
    val ignoreKeywords: List<Regex> = emptyList(),
    val incomingRules: List<WeightedKeywordRule> = emptyList(),
    val outgoingRules: List<WeightedKeywordRule> = emptyList(),
    val merchantRules: List<BankMerchantRule> = emptyList()
)

object BankNotificationRules {

    private val sharedIgnorePatterns: List<Regex> = listOf(
        Regex("""\b(?:verification|security|one[- ]time|passcode)\s+code\b"""),
        Regex("""\b(?:otp|2fa)\b"""),
        Regex("""\bapprove\s+(?:login|sign[- ]in|this\s+request)\b"""),
        Regex("""\bstatement\s+(?:is\s+ready|available)\b"""),
        Regex("""\bnew\s+statement\b"""),
        Regex("""\b(?:payment|transaction|card)\s+(?:was\s+)?declined\b"""),
        Regex("""\bdeclined\b"""),
        Regex("""\binsufficient\s+funds\b"""),
        Regex("""\bactive\s+card\s+check\b"""),
        Regex("""\bcard\s+(?:is\s+)?(?:frozen|locked)\b"""),
        Regex("""\bnew\s+payee\s+(?:added|set\s+up)\b"""),
        Regex("""\bpin\s+reminder\b""")
    )

    private val sharedIncomingRules: List<WeightedKeywordRule> = listOf(
        WeightedKeywordRule(Regex("""\bpaid\s+in\b(?!\s+(?:store|shop|person|cash)\b)"""), weight = 4),
        WeightedKeywordRule(Regex("""\bpaid\s+into\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\bpaid\s+(?:to|into)\s+(?:your|you|the)\s+(?:account|classic|club|saver|isa|card|pot)\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\bgone\s+in(?:to)?\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\b(?:is\s+now|now|has\s+arrived|arrived|landed|settled)\s+(?:in|into)\s+(?:your|you|the)\s+(?:account|classic|club|saver|isa|pot)\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\bpayment\s+of\b.*?\bis\s+(?:now\s+)?(?:in|into)\s+(?:your|you|the)\s+(?:account|classic|club|saver|isa|pot)\b"""), weight = 4),
        WeightedKeywordRule(Regex("""(?:[£$€]|gbp\s*)[0-9,]+(?:\.[0-9]{2})?\s+(?:is\s+(?:now\s+)?|has\s+been\s+)?(?:in|into|added\s+to)\s+(?:your|you|the)\s+(?:account|classic|club|saver|isa|pot)\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\b(?:in\s*to|into)\s+(?:your|you|the)\s+(?:account|classic|club|saver|isa|pot)\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\bpayment\s+in\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\breceived\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\bcredit(?:ed)?\b(?!\s*(?:card|limit|score)\b)"""), weight = 4),
        WeightedKeywordRule(Regex("""\brefund(?:ed)?\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\bcashback\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\bdeposit(?:ed)?\b"""), weight = 3),
        WeightedKeywordRule(Regex("""\bbacs\s+(?:credit|payment)\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\bsalary\b"""), weight = 3),
        WeightedKeywordRule(Regex("""\bmoney\s+in\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\bincoming\b"""), weight = 3),
        WeightedKeywordRule(Regex("""\bgot\s+paid\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\b(?:sent|paid|transferred)\s+you\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\btransfer\s+from\b"""), weight = 3),
        WeightedKeywordRule(Regex("""\btransferred\s+(?:in|into)\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\badded\s+to\s+(?:your|the)\s+account\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\binterest\s+paid\b"""), weight = 4),
        WeightedKeywordRule(Regex("""(?:[£$€]|gbp\s*)\s*[0-9,]+(?:\.[0-9]{2})?\s*\(?cr\)?(?:\b|$)"""), weight = 3)
    )

    private val sharedOutgoingRules: List<WeightedKeywordRule> = listOf(
        WeightedKeywordRule(Regex("""\byou\s+spent\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\byou\s+paid\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\byou\s+sent\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\bpaid\s+out\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\bmoney\s+out\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\bleft\s+your\s+account\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\bpaid\s+in\s+(?:store|shop|person)\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\bcard\s+(?:purchase|payment|used)\b"""), weight = 3),
        WeightedKeywordRule(Regex("""\bused\s+at\b"""), weight = 3),
        WeightedKeywordRule(Regex("""\bcontactless\b"""), weight = 2),
        WeightedKeywordRule(Regex("""\bdirect\s+debit\b"""), weight = 3),
        WeightedKeywordRule(Regex("""\bstanding\s+order\b"""), weight = 3),
        WeightedKeywordRule(Regex("""\bdebited\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\bwere\s+charged\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\bcharged\s+(?:at|for|by)\b"""), weight = 3),
        WeightedKeywordRule(Regex("""\b(?:payment|paid|sent)\s+to\s+(?!your\b|you\b|the\s+(?:account|classic|club|saver|isa)\b)"""), weight = 3),
        WeightedKeywordRule(Regex("""\b(?:sent|paid)\s+(?:a\s+)?payment\b.*?\bto\s+(?!your\b|you\b|the\s+(?:account|classic|club|saver|isa)\b)"""), weight = 4),
        WeightedKeywordRule(Regex("""\bspent\s+at\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\bwithdrawn\b|\bwithdrawal\b"""), weight = 3),
        WeightedKeywordRule(Regex("""\bpurchase\s+of\b"""), weight = 3),
        WeightedKeywordRule(Regex("""\bspend\s+alert\b"""), weight = 4),
        WeightedKeywordRule(Regex("""\bcard\s+ending\b"""), weight = 1)
    )

    val profiles: List<BankNotificationRuleProfile> = listOf(
        BankNotificationRuleProfile(
            institutionName = "Lloyds Bank",
            packageIds = listOf("com.grppl.android.shell.CMBlloydsTSB73"),
            detectionKeywords = listOf("lloyds", "lloyds bank", "classic account", "club lloyds"),
            ignoreKeywords = listOf(
                Regex("""\bminimum\s+payment\s+due\b"""),
                Regex("""\bupcoming\s+(?:direct\s+debit|standing\s+order)\b""")
            ),
            incomingRules = listOf(
                WeightedKeywordRule(Regex("""\bpaid\s+in\b(?!\s+(?:store|shop|person|cash)\b)"""), 4),
                WeightedKeywordRule(Regex("""\b(?:is\s+now\s+in|in\s*to|into)\s+(?:your|you|the)?\s*(?:classic|club\s+lloyds|platinum|silver|saver|isa|account)\b"""), 4),
                WeightedKeywordRule(Regex("""\byou'?ve\s+had\s+a\s+payment\b"""), 4),
                WeightedKeywordRule(Regex("""\bwe'?ve\s+paid\b"""), 3),
                WeightedKeywordRule(Regex("""\bcredit(?:ed)?\b(?!\s*card\b)"""), 4),
                WeightedKeywordRule(Regex("""\bmoney\s+in\b"""), 4)
            ),
            outgoingRules = listOf(
                WeightedKeywordRule(Regex("""\bused\s+at\b"""), 4),
                WeightedKeywordRule(Regex("""\bpaid\s+out\b"""), 4),
                WeightedKeywordRule(Regex("""\bdebit\s+card\b"""), 3),
                WeightedKeywordRule(Regex("""\bdirect\s+debit\b"""), 3)
            ),
            merchantRules = listOf(
                BankMerchantRule(
                    direction = PaymentDirection.OUTGOING,
                    pattern = Regex("""(?i)\bused\s+at\s+([A-Za-z0-9&'.,#*/*\-\s]{2,60}?)(?=\s+(?:for\s+(?:[£$€]|GBP\b)|on\s+|ending\s+in)|\.\s|$)""")
                ),
                BankMerchantRule(
                    direction = PaymentDirection.INCOMING,
                    pattern = Regex("""(?i)\bfrom\s+([A-Za-z0-9&'.,#*/*\-\s]{2,60}?)(?=\s+(?:has\b|was\b|into\b|to\s+(?:your|account|classic|club)|on\s+\d|ending\s+in)|\.\s|$)""")
                )
            )
        ),
        BankNotificationRuleProfile(
            institutionName = "Halifax",
            packageIds = listOf("com.grppl.android.shell.halifax"),
            detectionKeywords = listOf("halifax", "reward account", "clarity card"),
            ignoreKeywords = listOf(Regex("""\bminimum\s+payment\s+due\b""")),
            incomingRules = listOf(
                WeightedKeywordRule(Regex("""\bpaid\s+in\b(?!\s+(?:store|shop|person|cash)\b)"""), 4),
                WeightedKeywordRule(Regex("""\b(?:in\s*to|into)\s+(?:your|the)?\s*(?:reward|ultimate|saver|account)\b"""), 4),
                WeightedKeywordRule(Regex("""\bcredit(?:ed)?\b(?!\s*card\b)"""), 4),
                WeightedKeywordRule(Regex("""\bwe'?ve\s+paid\b"""), 3)
            ),
            outgoingRules = listOf(
                WeightedKeywordRule(Regex("""\bused\s+at\b"""), 4),
                WeightedKeywordRule(Regex("""\bpaid\s+out\b"""), 4)
            ),
            merchantRules = listOf(
                BankMerchantRule(
                    direction = PaymentDirection.OUTGOING,
                    pattern = Regex("""(?i)\bused\s+at\s+([A-Za-z0-9&'.,#*/*\-\s]{2,60}?)(?=\s+(?:for\s+(?:[£$€]|GBP\b)|on\s+|ending\s+in)|\.\s|$)""")
                )
            )
        ),
        BankNotificationRuleProfile(
            institutionName = "Monzo",
            packageIds = listOf("co.uk.getmondo"),
            detectionKeywords = listOf("monzo"),
            ignoreKeywords = listOf(
                Regex("""\bexchange\s+rate\b"""),
                Regex("""\bwelcome\s+to\b""")
            ),
            incomingRules = listOf(
                WeightedKeywordRule(Regex("""\bsent\s+you\b|\bpaid\s+you\b"""), 4),
                WeightedKeywordRule(Regex("""\bgot\s+paid\b"""), 4),
                WeightedKeywordRule(Regex("""\brefund\s+from\b"""), 4),
                WeightedKeywordRule(Regex("""\breceived\b"""), 4)
            ),
            outgoingRules = listOf(
                WeightedKeywordRule(Regex("""\byou\s+spent\b"""), 4),
                WeightedKeywordRule(Regex("""\byou\s+paid\b"""), 4),
                WeightedKeywordRule(Regex("""\bdirect\s+debit\b"""), 3)
            ),
            merchantRules = listOf(
                BankMerchantRule(
                    direction = PaymentDirection.OUTGOING,
                    pattern = Regex("""(?i)\b(?:spent|paid)\s+(?:[£$€]|GBP\s*)[0-9,]+(?:\.[0-9]{2})?\s+(?:at|to)\s+([A-Za-z0-9&'.,#*/*\-\s]{2,60}?)(?=\s+(?:on\s+card|using|ending\s+in)|\.\s|$)""")
                ),
                BankMerchantRule(
                    direction = PaymentDirection.INCOMING,
                    pattern = Regex("""(?i)(?:^|:\s*)([A-Za-z0-9&'.,\-\s]{2,50}?)\s+(?:sent|paid)\s+you\b""")
                )
            )
        ),
        BankNotificationRuleProfile(
            institutionName = "Starling Bank",
            packageIds = listOf("com.starlingbank.android"),
            detectionKeywords = listOf("starling", "starling bank"),
            incomingRules = listOf(
                WeightedKeywordRule(Regex("""\bpayment\s+from\b"""), 4),
                WeightedKeywordRule(Regex("""\bfaster\s+payment\s+received\b"""), 4),
                WeightedKeywordRule(Regex("""\byou\s+received\b"""), 4)
            ),
            outgoingRules = listOf(
                WeightedKeywordRule(Regex("""\byou\s+paid\b"""), 4),
                WeightedKeywordRule(Regex("""\bcard\s+payment\b"""), 3),
                WeightedKeywordRule(Regex("""\bspent\s+at\b"""), 4)
            ),
            merchantRules = listOf(
                BankMerchantRule(
                    direction = PaymentDirection.OUTGOING,
                    pattern = Regex("""(?i)\byou\s+paid\s+(?!to\s+)(?!in\s+(?:store|shop|person|cash)\b)(?!(?:[£$€]|GBP\b))([A-Za-z0-9&'.,#*/*\-\s]{2,60}?)\s+(?:[£$€]|GBP\b)""")
                ),
                BankMerchantRule(
                    direction = PaymentDirection.INCOMING,
                    pattern = Regex("""(?i)\bpayment\s+from\s+([A-Za-z0-9&'.,#*/*\-\s]{2,60}?)(?=\s+(?:for\s+)?(?:[£$€]|GBP\b)|\.\s|$)""")
                )
            )
        ),
        BankNotificationRuleProfile(
            institutionName = "Chase UK",
            packageIds = listOf("com.chase.uk"),
            detectionKeywords = listOf("chase", "chase uk"),
            incomingRules = listOf(
                WeightedKeywordRule(Regex("""\byou\s+received\b"""), 4),
                WeightedKeywordRule(Regex("""\bcashback\b"""), 4),
                WeightedKeywordRule(Regex("""\binterest\s+paid\b"""), 4),
                WeightedKeywordRule(Regex("""\brefund\b"""), 4)
            ),
            outgoingRules = listOf(
                WeightedKeywordRule(Regex("""\byou\s+spent\b"""), 4),
                WeightedKeywordRule(Regex("""\byou\s+paid\b"""), 4)
            ),
            merchantRules = listOf(
                BankMerchantRule(
                    direction = PaymentDirection.OUTGOING,
                    pattern = Regex("""(?i)\bspent\s+(?:[£$€]|GBP\s*)[0-9,]+(?:\.[0-9]{2})?\s+at\s+([A-Za-z0-9&'.,#*/*\-\s]{2,60}?)(?=\s+(?:on|using|with|ending)|\.\s|$)""")
                )
            )
        ),
        BankNotificationRuleProfile(
            institutionName = "Revolut",
            packageIds = listOf("com.revolut.revolut"),
            detectionKeywords = listOf("revolut"),
            ignoreKeywords = listOf(
                Regex("""\bexchange\s+rate\b"""),
                Regex("""\bprice\s+alert\b"""),
                Regex("""\breverted\b""")
            ),
            incomingRules = listOf(
                WeightedKeywordRule(Regex("""\breceived\b"""), 4),
                WeightedKeywordRule(Regex("""\bsent\s+you\b"""), 4),
                WeightedKeywordRule(Regex("""\brefund(?:ed)?\b"""), 4),
                WeightedKeywordRule(Regex("""\btopped\s+up\b"""), 3)
            ),
            outgoingRules = listOf(
                WeightedKeywordRule(Regex("""^(?:revolut:\s*)?paid\s+(?:[£$€]|GBP\b)"""), 4),
                WeightedKeywordRule(Regex("""\bpaid\s+(?:[£$€]|GBP\s*)[0-9,]+(?:\.[0-9]{2})?\s+(?:at|to)\b"""), 4),
                WeightedKeywordRule(Regex("""\bcard\s+payment\b"""), 3),
                WeightedKeywordRule(Regex("""\bsent\s+(?:[£$€]|GBP\s*)[0-9,]+(?:\.[0-9]{2})?\s+to\b"""), 4)
            ),
            merchantRules = listOf(
                BankMerchantRule(
                    direction = PaymentDirection.OUTGOING,
                    pattern = Regex("""(?i)\b(?:paid|sent|card\s+payment(?:\s+of)?)\s+(?:[£$€]|GBP\s*)[0-9,]+(?:\.[0-9]{2})?\s+(?:at|to)\s+([A-Za-z0-9&'.,#*/*\-\s]{2,60}?)(?=\s+(?:on|using|with|ending)|\.\s|$)""")
                ),
                BankMerchantRule(
                    direction = PaymentDirection.INCOMING,
                    pattern = Regex("""(?i)\breceived\s+(?:[£$€]|GBP\s*)[0-9,]+(?:\.[0-9]{2})?\s+from\s+([A-Za-z0-9&'.,#*/*\-\s]{2,60}?)(?=\s+(?:on|into)|\.\s|$)""")
                )
            )
        ),
        BankNotificationRuleProfile(
            institutionName = "Barclays",
            packageIds = listOf("com.barclays.android.barclaysmobilebanking"),
            detectionKeywords = listOf("barclays", "barclaycard"),
            incomingRules = listOf(
                WeightedKeywordRule(Regex("""\bcredit\s+of\b"""), 4),
                WeightedKeywordRule(Regex("""\byou(?:'ve|\s+have)?\s+received\b"""), 4),
                WeightedKeywordRule(Regex("""\bpaid\s+into\b"""), 4),
                WeightedKeywordRule(Regex("""\brefund\b"""), 4)
            ),
            outgoingRules = listOf(
                WeightedKeywordRule(Regex("""\byou\s+spent\b"""), 4),
                WeightedKeywordRule(Regex("""\bspent\s+(?:[£$€]|GBP\b)"""), 4),
                WeightedKeywordRule(Regex("""\bpayment\s+to\b"""), 3)
            )
        ),
        BankNotificationRuleProfile(
            institutionName = "HSBC UK",
            packageIds = listOf("uk.co.hsbc.hsbcukmobilebanking"),
            detectionKeywords = listOf("hsbc", "hsbc uk"),
            incomingRules = listOf(
                WeightedKeywordRule(Regex("""\byou\s+have\s+received\b|\bmoney\s+received\b"""), 4),
                WeightedKeywordRule(Regex("""\bpaid\s+in(?:to)?\b(?!\s+(?:store|shop|person|cash)\b)"""), 4),
                WeightedKeywordRule(Regex("""\bcredit(?:ed)?\b(?!\s*card\b)"""), 4)
            ),
            outgoingRules = listOf(
                WeightedKeywordRule(Regex("""\bpurchase\s+of\b"""), 4),
                WeightedKeywordRule(Regex("""\bdebit\s+card\s+purchase\b"""), 4),
                WeightedKeywordRule(Regex("""\bspent\b"""), 4)
            )
        ),
        BankNotificationRuleProfile(
            institutionName = "NatWest",
            packageIds = listOf("com.rbs.mobile.android.natwest", "com.rbs.mobile.android.rbs"),
            detectionKeywords = listOf("natwest", "royal bank of scotland", "rbs"),
            incomingRules = listOf(
                WeightedKeywordRule(Regex("""\bfaster\s+payment\b.*?\breceived\b"""), 4),
                WeightedKeywordRule(Regex("""\bpaid\s+in(?:to)?\b(?!\s+(?:store|shop|person|cash)\b)"""), 4),
                WeightedKeywordRule(Regex("""\bcredited\b|\bcredit\s+of\b"""), 4)
            ),
            outgoingRules = listOf(
                WeightedKeywordRule(Regex("""\bdebit\s+card\s+payment\b"""), 4),
                WeightedKeywordRule(Regex("""\byou\s+spent\b"""), 4),
                WeightedKeywordRule(Regex("""\bpayment\s+to\b"""), 3)
            )
        ),
        BankNotificationRuleProfile(
            institutionName = "Santander UK",
            packageIds = listOf("uk.co.santander.santanderUK"),
            detectionKeywords = listOf("santander", "santander uk"),
            incomingRules = listOf(
                WeightedKeywordRule(Regex("""\bcredit\s+alert\b"""), 4),
                WeightedKeywordRule(Regex("""\breceived\s+into\b"""), 4),
                WeightedKeywordRule(Regex("""\bpaid\s+in(?:to)?\b(?!\s+(?:store|shop|person|cash)\b)"""), 4)
            ),
            outgoingRules = listOf(
                WeightedKeywordRule(Regex("""\bspend\s+alert\b"""), 4),
                WeightedKeywordRule(Regex("""\bpaid\s+from\b"""), 4),
                WeightedKeywordRule(Regex("""\bspent\s+at\b"""), 4)
            )
        ),
        BankNotificationRuleProfile(
            institutionName = "Nationwide",
            packageIds = listOf("co.uk.Nationwide.Mobile"),
            detectionKeywords = listOf("nationwide", "flexaccount", "flexdirect", "flexplus"),
            incomingRules = listOf(
                WeightedKeywordRule(Regex("""\bpaid\s+in\b(?!\s+(?:store|shop|person|cash)\b)"""), 4),
                WeightedKeywordRule(Regex("""\breceived\b"""), 4),
                WeightedKeywordRule(Regex("""\bcredited\b"""), 4)
            ),
            outgoingRules = listOf(
                WeightedKeywordRule(Regex("""\bpaid\s+out\b"""), 4),
                WeightedKeywordRule(Regex("""\bcard\s+payment\b"""), 3),
                WeightedKeywordRule(Regex("""\bspent\b"""), 4)
            )
        ),
        BankNotificationRuleProfile(
            institutionName = "First Direct",
            packageIds = listOf("com.firstdirect.bankingonthego"),
            detectionKeywords = listOf("first direct"),
            incomingRules = listOf(
                WeightedKeywordRule(Regex("""\bpaid\s+in(?:to)?\b(?!\s+(?:store|shop|person|cash)\b)"""), 4),
                WeightedKeywordRule(Regex("""\byou\s+have\s+received\b|\breceived\b"""), 4),
                WeightedKeywordRule(Regex("""\bcredit(?:ed)?\b(?!\s*card\b)"""), 4)
            ),
            outgoingRules = listOf(
                WeightedKeywordRule(Regex("""\bspent\b|\bpurchase\s+of\b"""), 4),
                WeightedKeywordRule(Regex("""\bpaid\s+to\b"""), 3)
            )
        ),
        BankNotificationRuleProfile(
            institutionName = "TSB",
            packageIds = listOf("uk.co.tsb.mobilebank"),
            detectionKeywords = listOf("tsb"),
            incomingRules = listOf(
                WeightedKeywordRule(Regex("""\bcredit\s+alert\b"""), 4),
                WeightedKeywordRule(Regex("""\bpaid\s+in(?:to)?\b(?!\s+(?:store|shop|person|cash)\b)"""), 4),
                WeightedKeywordRule(Regex("""\breceived\b"""), 4)
            ),
            outgoingRules = listOf(
                WeightedKeywordRule(Regex("""\bspend\s+alert\b"""), 4),
                WeightedKeywordRule(Regex("""\bspent\b|\bpaid\s+out\b"""), 4)
            )
        ),
        BankNotificationRuleProfile(
            institutionName = "American Express",
            packageIds = listOf("com.americanexpress.android.acctsvcs.uk"),
            detectionKeywords = listOf("american express", "amex"),
            incomingRules = listOf(
                WeightedKeywordRule(Regex("""\brefund(?:ed)?\b|\bcredit\s+of\b"""), 4),
                WeightedKeywordRule(Regex("""\bpayment\s+received\b"""), 4)
            ),
            outgoingRules = listOf(
                WeightedKeywordRule(Regex("""\bmade\s+a\s+purchase\b|\bpurchase\s+of\b"""), 4),
                WeightedKeywordRule(Regex("""\blarge\s+purchase\b|\bcharged\b"""), 4)
            )
        ),
        BankNotificationRuleProfile(
            institutionName = "Google Wallet",
            packageIds = listOf("com.google.android.apps.walletnfcrel"),
            detectionKeywords = listOf("google wallet", "google pay"),
            incomingRules = listOf(
                WeightedKeywordRule(Regex("""\brefund(?:ed)?\b"""), 4)
            ),
            outgoingRules = listOf(
                WeightedKeywordRule(Regex("""\b(?:visa|mastercard|amex|maestro)\b"""), 2),
                WeightedKeywordRule(Regex("""\bcontactless\b|\bpaid\s+with\b"""), 3)
            ),
            merchantRules = listOf(
                BankMerchantRule(
                    direction = PaymentDirection.OUTGOING,
                    pattern = Regex("""(?i)^([A-Za-z0-9&'.,/*\-\s]{2,60}?)\s*[•|\-—]\s*(?:[£$€]|GBP\b)""")
                )
            )
        ),
        BankNotificationRuleProfile(
            institutionName = "PayPal",
            packageIds = listOf("com.paypal.android.p2pmobile"),
            detectionKeywords = listOf("paypal"),
            incomingRules = listOf(
                WeightedKeywordRule(Regex("""\byou\s+received\b|\bsent\s+you\b|\brefund\s+from\b"""), 4),
                WeightedKeywordRule(Regex("""\bpayment\s+from\b"""), 4)
            ),
            outgoingRules = listOf(
                WeightedKeywordRule(Regex("""\byou\s+paid\b|\byou\s+sent\b"""), 4),
                WeightedKeywordRule(Regex("""\bpurchase\b"""), 3)
            ),
            merchantRules = listOf(
                BankMerchantRule(
                    direction = PaymentDirection.OUTGOING,
                    pattern = Regex("""(?i)\byou\s+(?:paid|sent\s+a\s+payment\s+of)\s+(?:[£$€]|GBP\s*)[0-9,]+(?:\.[0-9]{2})?(?:\s*GBP)?\s+to\s+([A-Za-z0-9&'.,#*/*\-\s]{2,60}?)(?=\s+(?:on|for|using)|\.\s|$)""")
                ),
                BankMerchantRule(
                    direction = PaymentDirection.INCOMING,
                    pattern = Regex("""(?i)\byou\s+received\s+(?:[£$€]|GBP\s*)[0-9,]+(?:\.[0-9]{2})?(?:\s*GBP)?\s+from\s+([A-Za-z0-9&'.,#*/*\-\s]{2,60}?)(?=\s+(?:on|for|into)|\.\s|$)""")
                )
            )
        )
    )

    fun resolveProfile(
        packageName: String? = null,
        title: String? = null,
        body: String = "",
        bankHint: String? = null
    ): BankNotificationRuleProfile? {
        val hint = bankHint?.trim().orEmpty()
        if (hint.isNotEmpty()) {
            profiles.firstOrNull { profile ->
                profile.institutionName.equals(hint, ignoreCase = true) ||
                    profile.detectionKeywords.any { hint.lowercase(Locale.UK).contains(it) }
            }?.let { return it }
        }

        val pkg = packageName?.trim().orEmpty()
        if (pkg.isNotEmpty()) {
            profiles.firstOrNull { profile ->
                profile.packageIds.any { it.equals(pkg, ignoreCase = true) }
            }?.let { return it }
        }

        val titleLower = title?.trim()?.lowercase(Locale.UK).orEmpty()
        if (titleLower.isNotEmpty()) {
            profiles.firstOrNull { profile ->
                profile.detectionKeywords.any { titleLower.contains(it) }
            }?.let { return it }
        }

        val bodyLower = body.lowercase(Locale.UK)
        if (bodyLower.isNotEmpty()) {
            profiles.firstOrNull { profile ->
                profile.detectionKeywords.any { bodyLower.contains(it) }
            }?.let { return it }
        }

        return null
    }

    fun shouldIgnoreNotification(
        lowerCombined: String,
        profile: BankNotificationRuleProfile?
    ): Boolean {
        if (sharedIgnorePatterns.any { it.containsMatchIn(lowerCombined) }) return true
        if (profile != null && profile.ignoreKeywords.any { it.containsMatchIn(lowerCombined) }) return true
        return false
    }

    fun scoreDirection(
        lowerCombined: String,
        bodyForAmount: String,
        profile: BankNotificationRuleProfile?
    ): PaymentDirection {
        var incomingScore = 0
        var outgoingScore = 0

        if (profile != null) {
            for (rule in profile.incomingRules) {
                if (rule.pattern.containsMatchIn(lowerCombined)) {
                    incomingScore += rule.weight
                }
            }
            for (rule in profile.outgoingRules) {
                if (rule.pattern.containsMatchIn(lowerCombined)) {
                    outgoingScore += rule.weight
                }
            }
        }

        for (rule in sharedIncomingRules) {
            if (rule.pattern.containsMatchIn(lowerCombined)) {
                incomingScore += rule.weight
            }
        }
        for (rule in sharedOutgoingRules) {
            if (rule.pattern.containsMatchIn(lowerCombined)) {
                outgoingScore += rule.weight
            }
        }

        val hasPlusAmount = Regex("""\+\s*(?:[£$€]|GBP\s*)[0-9]""", RegexOption.IGNORE_CASE)
            .containsMatchIn(bodyForAmount)
        val hasMinusAmount = Regex("""(?:^|\s)-\s*(?:[£$€]|GBP\s*)[0-9]""", RegexOption.IGNORE_CASE)
            .containsMatchIn(bodyForAmount)

        if (hasPlusAmount) incomingScore += 3
        if (hasMinusAmount) outgoingScore += 3

        return when {
            incomingScore > outgoingScore -> PaymentDirection.INCOMING
            outgoingScore > incomingScore -> PaymentDirection.OUTGOING
            hasPlusAmount && !hasMinusAmount -> PaymentDirection.INCOMING
            else -> PaymentDirection.OUTGOING
        }
    }

    fun hasAnyDirectionKeyword(
        lowerCombined: String,
        profile: BankNotificationRuleProfile?
    ): Boolean {
        if (profile != null) {
            if (profile.incomingRules.any { it.pattern.containsMatchIn(lowerCombined) }) return true
            if (profile.outgoingRules.any { it.pattern.containsMatchIn(lowerCombined) }) return true
        }
        return sharedIncomingRules.any { it.pattern.containsMatchIn(lowerCombined) } ||
            sharedOutgoingRules.any { it.pattern.containsMatchIn(lowerCombined) }
    }
}
