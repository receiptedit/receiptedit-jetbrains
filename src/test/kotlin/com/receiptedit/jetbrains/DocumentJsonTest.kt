package com.receiptedit.jetbrains

import com.google.gson.JsonParser
import com.receiptedit.jetbrains.api.DocumentKind
import com.receiptedit.jetbrains.api.ReceiptEditException
import com.receiptedit.jetbrains.core.DocumentJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

class DocumentJsonTest {
    private val today = LocalDate.of(2026, 12, 23)

    private fun obj(text: String) = JsonParser.parseString(text).asJsonObject

    private fun parseError(text: String): ReceiptEditException {
        try {
            DocumentJson.parse(text)
        } catch (error: ReceiptEditException) {
            return error
        }
        fail("Expected a parse error for: $text")
        throw AssertionError()
    }

    @Test
    fun samplesParseAndAreDetected() {
        val invoice = DocumentJson.parse(DocumentJson.sampleInvoice(today))
        assertEquals(DocumentKind.INVOICE, DocumentJson.detectKind(invoice))
        assertEquals("2026-12-23", invoice.get("date").asString)
        assertEquals("2027-01-22", invoice.get("due_date").asString)
        val receipt = DocumentJson.parse(DocumentJson.sampleReceipt(today))
        assertEquals(DocumentKind.RECEIPT, DocumentJson.detectKind(receipt))
    }

    @Test
    fun samplesAreReadable() {
        val text = DocumentJson.sampleInvoice(today)
        assertTrue(text.startsWith("{\n  \"document_type\": \"invoice\""))
        assertTrue("no HTML escaping", text.contains("\\n") && !text.contains("\\u003d"))
        assertTrue(text.endsWith("}\n"))
    }

    @Test
    fun kindDetection() {
        val base = """"seller":{"name":"A"},"items":[{"description":"x","unit_price":1}]"""
        assertEquals(DocumentKind.INVOICE, DocumentJson.detectKind(obj("{$base}")))
        assertEquals(DocumentKind.RECEIPT, DocumentJson.detectKind(obj("""{"document_type":"Rent_Receipt",$base}""")))
        assertEquals(DocumentKind.INVOICE, DocumentJson.detectKind(obj("""{"document_type":"quote",$base}""")))
        assertEquals(DocumentKind.INVOICE, DocumentJson.detectKind(obj("""{"document_type":"packing_slip","tip":1,$base}""")))
        assertEquals(DocumentKind.RECEIPT, DocumentJson.detectKind(obj("""{"layout":"thermal",$base}""")))
        assertEquals(DocumentKind.INVOICE, DocumentJson.detectKind(obj("""{"layout":"modern","tip":2,$base}""")))
        assertEquals(DocumentKind.RECEIPT, DocumentJson.detectKind(obj("""{"payment_method":"Cash",$base}""")))
        assertEquals(DocumentKind.INVOICE, DocumentJson.detectKind(obj("""{"due_date":"2027-01-01","time":"10:00",$base}""")))
    }

    @Test
    fun invalidJsonIsExplained() {
        assertEquals("INVALID_JSON", parseError("   ").code)
        val syntax = parseError("{\"seller\": {\"name\": \"A\"},, }")
        assertEquals("INVALID_JSON", syntax.code)
        assertTrue(syntax.message!!.startsWith("This is not valid JSON"))
        assertEquals("INVALID_JSON", parseError("[1, 2]").code)
        assertEquals("seller", parseError("{\"items\": [{\"description\": \"x\"}]}").field)
        assertEquals("items", parseError("{\"seller\": {\"name\": \"A\"}, \"items\": []}").field)
        assertEquals("items", parseError("{\"seller\": {\"name\": \"A\"}}").field)
    }

    @Test
    fun fileExtensions() {
        val base = """"seller":{"name":"A"},"items":[]"""
        assertEquals("pdf", DocumentJson.fileExtension(obj("{$base}")))
        assertEquals("png", DocumentJson.fileExtension(obj("""{"format":"PNG",$base}""")))
        assertEquals("xml", DocumentJson.fileExtension(obj("""{"einvoice":{"format":"xrechnung"},$base}""")))
        assertEquals("xml", DocumentJson.fileExtension(obj("""{"einvoice":{"format":"peppol"},"format":"png",$base}""")))
        assertEquals("pdf", DocumentJson.fileExtension(obj("""{"einvoice":{"format":"facturx"},"format":"png",$base}""")))
    }

    @Test
    fun suggestedNamesAreSafe() {
        val numbered = obj("""{"number":"INV/2026:07","seller":{"name":"A"},"items":[]}""")
        assertEquals("INV-2026-07.pdf", DocumentJson.suggestedFileName(numbered, DocumentKind.INVOICE, "data.json"))
        val plain = obj("""{"seller":{"name":"A"},"items":[],"format":"png"}""")
        assertEquals("lunch.png", DocumentJson.suggestedFileName(plain, DocumentKind.RECEIPT, "lunch.json"))
        assertEquals("receipt.png", DocumentJson.suggestedFileName(plain, DocumentKind.RECEIPT, null))
        val weird = obj("""{"number":"///","seller":{"name":"A"},"items":[]}""")
        assertEquals("invoice.pdf", DocumentJson.suggestedFileName(weird, DocumentKind.INVOICE, null))
    }

    @Test
    fun commentsAreAccepted() {
        val body = DocumentJson.parse("{\n // my invoice\n \"seller\": {\"name\": \"A\"}, \"items\": [{\"description\": \"x\", \"unit_price\": 1}]\n}")
        assertFalse(body.has("output"))
    }
}
