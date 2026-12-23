package com.receiptedit.jetbrains

import com.receiptedit.jetbrains.api.DocumentKind
import com.receiptedit.jetbrains.api.ReceiptEditClient
import com.receiptedit.jetbrains.core.DocumentJson
import com.receiptedit.jetbrains.core.Format
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Four calls to the free, no-key endpoints of the live API, spaced out. Never makes a document and never sends a key.
 * Runs only with: ./gradlew test -Preceiptedit.live=true --tests '*LiveApiTest*'
 */
class LiveApiTest {
    private val client = ReceiptEditClient(apiKey = null)

    private fun pause() = Thread.sleep(3000)

    @Test
    fun freeEndpoints() {
        assumeTrue("set -Preceiptedit.live=true", System.getProperty("receiptedit.live") == "true")

        val zip = client.salesTaxByZip("98101")
        println("ZIP: " + Format.zipSummary(zip))
        assertEquals("WA", zip.get("state_code").asString)
        pause()

        val state = client.salesTaxByState("California")
        println("State: " + Format.stateSummary(state))
        assertEquals("CA", state.get("state_code").asString)
        assertEquals("7.25", Format.stateRate(state))
        pause()

        val invoice = DocumentJson.parse(DocumentJson.sampleInvoice(LocalDate.now()))
        val totals = client.totals(DocumentJson.detectKind(invoice), invoice)
        println("Totals: " + Format.totalsSummary(DocumentKind.INVOICE, totals))
        // 450 + 3 x 85 = 705, tax 10.55% = 74.38 (74.3775 rounded), total 779.38
        assertEquals("705.00", Format.number(totals.getAsJsonObject("totals"), "subtotal")!!.setScale(2).toPlainString())
        assertEquals("779.38", Format.totalValue(totals))
        pause()

        val layouts = client.layouts()
        println("Layouts: " + layouts.getAsJsonArray("invoice").joinToString { it.asJsonObject.get("id").asString })
        assertTrue(layouts.getAsJsonArray("receipt").any { it.asJsonObject.get("id").asString == "thermal" })
    }
}
