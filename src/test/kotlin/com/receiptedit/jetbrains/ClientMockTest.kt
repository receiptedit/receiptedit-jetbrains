package com.receiptedit.jetbrains

import com.google.gson.JsonParser
import com.receiptedit.jetbrains.api.DocumentKind
import com.receiptedit.jetbrains.api.ReceiptEditClient
import com.receiptedit.jetbrains.api.ReceiptEditException
import com.receiptedit.jetbrains.core.DocumentJson
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

class ClientMockTest {
    private lateinit var api: MockApi
    private val sleeps = mutableListOf<Long>()

    @Before
    fun start() {
        api = MockApi()
        sleeps.clear()
    }

    @After
    fun stop() {
        api.close()
    }

    private fun client(key: String? = null) =
        ReceiptEditClient(baseUrl = api.baseUrl + "/", apiKey = key, sleeper = { sleeps.add(it) })

    private fun expectError(block: () -> Unit): ReceiptEditException {
        try {
            block()
        } catch (error: ReceiptEditException) {
            return error
        }
        fail("Expected ReceiptEditException")
        throw AssertionError()
    }

    private val invoice = DocumentJson.parse(DocumentJson.sampleInvoice(LocalDate.of(2026, 12, 23)))

    @Test
    fun zipLookupSendsGetWithUserAgentAndNoKey() {
        api.json(200, """{"zip":"98101","state":"Washington","state_code":"WA","rate_pct":10.55,"mixed":false}""")
        val data = client("re_live_secret123").salesTaxByZip(" 98101 ")
        assertEquals("Washington", data.get("state").asString)
        val seen = api.requests.single()
        assertEquals("GET", seen.method)
        assertEquals("/api/v1/sales-tax/zip/98101", seen.path)
        assertEquals(ReceiptEditLinks.USER_AGENT, seen.headers["user-agent"])
        assertNull("free lookups never send the key", seen.headers["authorization"])
    }

    @Test
    fun badZipFailsLocallyWithoutARequest() {
        val error = expectError { client().salesTaxByZip("9810") }
        assertEquals("INVALID_INPUT", error.code)
        assertEquals("zip", error.field)
        assertTrue(api.requests.isEmpty())
    }

    @Test
    fun zipNotFoundBecomesCode() {
        api.json(404, """{"error":"zip_not_found","message":"No sales tax data for ZIP 00000."}""")
        val error = expectError { client().salesTaxByZip("00000") }
        assertEquals(404, error.status)
        assertEquals("ZIP_NOT_FOUND", error.code)
        assertEquals("No sales tax data for ZIP 00000.", error.message)
    }

    @Test
    fun stateNamesBecomeSlugs() {
        api.json(200, """{"state":"New York","state_code":"NY","state_sales_tax_pct":4}""")
        api.json(200, """{"state":"Texas","state_code":"TX","state_sales_tax_pct":6.25}""")
        client().salesTaxByState("New York")
        client().salesTaxByState(" TX ")
        assertEquals("/api/v1/sales-tax/new-york", api.requests[0].path)
        assertEquals("/api/v1/sales-tax/tx", api.requests[1].path)
        assertEquals("INVALID_INPUT", expectError { client().salesTaxByState("  ") }.code)
    }

    @Test
    fun totalsPostsJsonWithoutKeyAndDropsOutput() {
        api.json(200, """{"document_type":"invoice","currency":"USD","totals":{"total":745.97}}""")
        val body = invoice.deepCopy().apply { addProperty("output", "link") }
        client("re_live_secret123").totals(DocumentKind.INVOICE, body)
        val seen = api.requests.single()
        assertEquals("POST", seen.method)
        assertEquals("/api/v1/invoices/totals", seen.path)
        assertEquals("application/json", seen.headers["content-type"])
        assertNull(seen.headers["authorization"])
        assertNull(seen.headers["idempotency-key"])
        val sent = JsonParser.parseString(seen.body).asJsonObject
        assertFalse(sent.has("output"))
        assertEquals("Maple Lane Design Studio", sent.getAsJsonObject("seller").get("name").asString)
        assertEquals(2, sent.getAsJsonArray("items").size())
    }

    @Test
    fun receiptTotalsUseReceiptPath() {
        api.json(200, """{"document_type":"receipt","currency":"USD","totals":{"total":1}}""")
        val receipt = DocumentJson.parse(DocumentJson.sampleReceipt(LocalDate.of(2026, 12, 23)))
        client().totals(DocumentJson.detectKind(receipt), receipt)
        assertEquals("/api/v1/receipts/totals", api.requests.single().path)
    }

    @Test
    fun createNeedsKeyAndSendsNothingWithout() {
        val error = expectError { client(null).createDocument(DocumentKind.INVOICE, invoice) }
        assertEquals("KEY_REQUIRED", error.code)
        assertEquals(401, error.status)
        assertTrue(api.requests.isEmpty())
        assertEquals("KEY_REQUIRED", expectError { client("  ").createDocument(DocumentKind.INVOICE, invoice) }.code)
    }

    @Test
    fun createRetriesBusyWithTheSameIdempotencyKey() {
        val pdf = "%PDF-1.7 test".toByteArray()
        api.json(503, """{"error":{"code":"BUSY","message":"Busy, try again."}}""", mapOf("Retry-After" to "2"))
        api.bytes(
            200,
            pdf,
            mapOf(
                "Content-Type" to "application/pdf",
                "Content-Disposition" to "attachment; filename=\"INV-1001.pdf\"",
                "X-ReceiptEdit-Document-Id" to "doc_123",
                "X-ReceiptEdit-Total" to "745.97 USD",
                "X-RateLimit-Remaining-Month" to "299",
            ),
        )
        val file = client("re_live_secret123").createDocument(DocumentKind.INVOICE, invoice)
        assertArrayEquals(pdf, file.data)
        assertEquals("application/pdf", file.contentType)
        assertEquals("INV-1001.pdf", file.fileName)
        assertEquals("doc_123", file.documentId)
        assertEquals("745.97 USD", file.total)
        assertEquals(299, file.remainingMonth)
        assertFalse(file.replayed)

        assertEquals(2, api.requests.size)
        val keys = api.requests.map { it.headers["idempotency-key"] }
        assertEquals(file.idempotencyKey, keys[0])
        assertEquals("every retry reuses the key", keys[0], keys[1])
        api.requests.forEach {
            assertEquals("/api/v1/invoices", it.path)
            assertEquals("Bearer re_live_secret123", it.headers["authorization"])
            assertEquals("file", JsonParser.parseString(it.body).asJsonObject.get("output").asString)
        }
        assertEquals("waited Retry-After seconds", 2000L, sleeps.sum())
    }

    @Test
    fun rateLimitIsRetriedTwiceThenReported() {
        repeat(3) { api.json(429, """{"error":{"code":"RATE_LIMITED","message":"Too many requests."}}""", mapOf("Retry-After" to "1")) }
        val error = expectError { client().salesTaxByZip("98101") }
        assertEquals("RATE_LIMITED", error.code)
        assertEquals(3, api.requests.size)
        assertEquals(1.0, error.retryAfterSeconds!!, 0.0)
    }

    @Test
    fun monthlyLimitIsNotRetried() {
        api.json(429, """{"error":{"code":"MONTHLY_LIMIT","message":"Monthly limit reached."}}""", mapOf("Retry-After" to "1"))
        val error = expectError { client("re_live_secret123").createDocument(DocumentKind.INVOICE, invoice) }
        assertEquals("MONTHLY_LIMIT", error.code)
        assertEquals(1, api.requests.size)
    }

    @Test
    fun longRetryAfterIsNotWaitedFor() {
        api.json(503, """{"error":{"code":"BUSY","message":"Busy."}}""", mapOf("Retry-After" to "600"))
        assertEquals("BUSY", expectError { client().layouts() }.code)
        assertEquals(1, api.requests.size)
        assertTrue(sleeps.isEmpty())
    }

    @Test
    fun inputErrorsKeepFieldAndDetails() {
        api.json(
            422,
            """{"error":{"code":"EINVOICE_RULES_FAILED","message":"The e-invoice breaks 2 rules.","field":"seller.country",
               "details":[{"rule":"BR-DE-1","message":"Payment instructions are missing."},"Seller country is required."]}}""",
        )
        val error = expectError { client().totals(DocumentKind.INVOICE, invoice) }
        assertEquals(422, error.status)
        assertEquals("EINVOICE_RULES_FAILED", error.code)
        assertEquals("seller.country", error.field)
        assertEquals(listOf("BR-DE-1: Payment instructions are missing.", "Seller country is required."), error.details)
        assertTrue(error.describe().contains("Field: seller.country."))
        assertTrue(error.describe().contains("BR-DE-1"))
    }

    @Test
    fun wrongKeyIsReported() {
        api.json(401, """{"error":{"code":"INVALID_KEY","message":"This API key is not valid."}}""")
        val error = expectError { client("re_live_wrongwrong").createDocument(DocumentKind.RECEIPT, invoice) }
        assertEquals(401, error.status)
        assertEquals("INVALID_KEY", error.code)
        assertEquals("/api/v1/receipts", api.requests.single().path)
    }

    @Test
    fun nonJsonErrorKeepsStatus() {
        api.bytes(502, "<html>Bad gateway</html>".toByteArray(), mapOf("Content-Type" to "text/html"))
        val error = expectError { client().salesTaxByZip("98101") }
        assertEquals(502, error.status)
        assertEquals("HTTP_502", error.code)
    }

    @Test
    fun networkErrorsAreRetriedThenReported() {
        val closed = MockApi()
        val url = closed.baseUrl
        closed.close()
        val offline = ReceiptEditClient(baseUrl = url, sleeper = { sleeps.add(it) })
        val error = expectError { offline.salesTaxByZip("98101") }
        assertEquals("NETWORK_ERROR", error.code)
        assertEquals(0, error.status)
        assertEquals("backoff 1 s then 2 s", 3000L, sleeps.sum())
    }

    @Test
    fun retryAfterParsing() {
        assertEquals(5.0, ReceiptEditClient.parseRetryAfter("5")!!, 0.0)
        assertEquals(0.0, ReceiptEditClient.parseRetryAfter("-3")!!, 0.0)
        assertNull(ReceiptEditClient.parseRetryAfter(""))
        assertNull(ReceiptEditClient.parseRetryAfter("soon"))
        assertEquals(0.0, ReceiptEditClient.parseRetryAfter("Wed, 21 Oct 2015 07:28:00 GMT")!!, 0.0)
    }

    @Test
    fun keyFormat() {
        assertTrue(ReceiptEditClient.isValidApiKey("re_live_abcdefgh12345678"))
        assertFalse(ReceiptEditClient.isValidApiKey("short"))
        assertFalse(ReceiptEditClient.isValidApiKey("has spaces in it"))
    }
}
