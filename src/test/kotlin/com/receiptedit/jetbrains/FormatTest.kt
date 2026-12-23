package com.receiptedit.jetbrains

import com.google.gson.JsonParser
import com.receiptedit.jetbrains.api.DocumentKind
import com.receiptedit.jetbrains.core.Format
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatTest {
    private fun obj(text: String) = JsonParser.parseString(text).asJsonObject

    private val zip = obj(
        """{"zip":"98101","state":"Washington","state_code":"WA","rate_pct":10.55,"mixed":true,
           "rates":[{"combined_rate_pct":10.55,"state_rate_pct":6.5,"county_rate_pct":null,"city_rate_pct":4.05,
                     "special_rate_pct":null,"jurisdiction":"Seattle | King","share":0.9}],
           "accuracy_note":"From the state's ZIP file.","rates_as_of":"2026-10-01"}""",
    )

    @Test
    fun zipTexts() {
        assertEquals(
            "ZIP 98101, Washington: 10.55% combined sales tax (this ZIP covers more than one tax area, see details).",
            Format.zipSummary(zip),
        )
        assertEquals("10.55", Format.zipRate(zip))
        val md = Format.zipMarkdown(zip)
        assertTrue(md.startsWith("# 10.55% sales tax in ZIP 98101 (Washington, WA)"))
        assertTrue(md.contains("| Seattle / King | 10.55% | 6.5% | - | 4.05% | - | 90% |"))
        assertTrue(md.contains("Rates as of 2026-10-01."))
    }

    @Test
    fun stateTexts() {
        val state = obj("""{"state":"California","state_code":"CA","state_sales_tax_pct":7.25,"avg_combined_sales_tax_pct":8.85,"grocery_tax_status":"exempt"}""")
        assertEquals("California (CA): 7.25% state sales tax, 8.85% average combined with local taxes.", Format.stateSummary(state))
        assertEquals("7.25", Format.stateRate(state))
        assertTrue(Format.stateMarkdown(state).contains("- **Groceries:** exempt"))
        val noAvg = obj("""{"state":"Oregon","state_code":"OR","state_sales_tax_pct":0}""")
        assertEquals("Oregon (OR): 0% state sales tax.", Format.stateSummary(noAvg))
    }

    @Test
    fun totalsTexts() {
        val totals = obj(
            """{"document_type":"invoice","currency":"USD",
               "totals":{"subtotal":1380,"discount":0,"tax":113.85,"taxes":[{"label":"Sales tax","rate":8.25,"amount":113.85,"taxable_amount":1380}],
                         "shipping":0,"tip":0,"total":1493.85,"amount_paid":0,"balance_due":1493.85,"prices_include_tax":false},
               "lines":[{"description":"Website design","quantity":1,"unit_price":1200,"discount":0,"amount":1200,"taxes":[{"label":"Sales tax","rate":8.25}]}]}""",
        )
        assertEquals("Invoice total: 1493.85 USD (subtotal 1380.00, tax 113.85).", Format.totalsSummary(DocumentKind.INVOICE, totals))
        assertEquals("1493.85", Format.totalValue(totals))
        val md = Format.totalsMarkdown(DocumentKind.INVOICE, totals, "invoice.json")
        assertTrue(md.contains("| Website design | 1 | 1200.00 | 0.00 | 1200.00 | Sales tax 8.25% |"))
        assertTrue(md.contains("| Sales tax (8.25%) | 113.85 |"))
        assertTrue(md.contains("| **Total** | **1493.85** |"))
        assertFalse(md.contains("Balance due"))
    }

    @Test
    fun paidReceiptWithTipAndYen() {
        val totals = obj(
            """{"document_type":"receipt","currency":"JPY",
               "totals":{"subtotal":1200,"discount":100,"tax":110,"taxes":[],"shipping":0,"tip":50,"total":1260,"amount_paid":1000,"balance_due":260}}""",
        )
        assertEquals(
            "Receipt total: 1260 JPY (subtotal 1200, discount 100, tax 110, tip 50). Balance due: 260 JPY.",
            Format.totalsSummary(DocumentKind.RECEIPT, totals),
        )
    }

    @Test
    fun noDashesInUserTexts() {
        val texts = listOf(Format.zipMarkdown(zip), Format.zipSummary(zip))
        texts.forEach { assertFalse(it.contains('\u2014') || it.contains('\u2013')) }
    }
}
