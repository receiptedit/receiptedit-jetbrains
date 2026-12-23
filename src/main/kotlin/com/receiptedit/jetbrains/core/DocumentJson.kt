package com.receiptedit.jetbrains.core

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.receiptedit.jetbrains.api.DocumentKind
import com.receiptedit.jetbrains.api.ReceiptEditException
import java.time.LocalDate

/** Reading invoice and receipt JSON from the editor, and the sample documents. No IDE classes here. */
object DocumentJson {
    val RECEIPT_TYPES = setOf("receipt", "donation_receipt", "rent_receipt")
    val INVOICE_TYPES = setOf("invoice", "quote", "estimate", "proforma", "credit_note", "purchase_order", "packing_slip")
    private val RECEIPT_LAYOUTS = setOf("thermal", "simple")
    private val INVOICE_LAYOUTS = setOf("classic", "modern")
    private val RECEIPT_FIELDS = listOf("tip", "payment_method", "time")
    private val INVOICE_FIELDS = listOf("due_date", "terms", "ship_to", "payment_details", "einvoice", "valid_until")
    private val XML_EINVOICE_FORMATS = setOf("xrechnung", "xrechnung_cii", "peppol")

    private val pretty = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    /** Parses the text and checks the parts every document needs (seller and items). */
    fun parse(text: String): JsonObject {
        if (text.isBlank()) {
            throw ReceiptEditException(
                "The file is empty. Use ReceiptEdit, Insert Sample Invoice JSON to start from an example.",
                code = "INVALID_JSON",
            )
        }
        val element: JsonElement = try {
            JsonParser.parseString(text)
        } catch (error: RuntimeException) {
            val reason = error.message?.substringAfterLast("Exception: ")?.takeIf { it.isNotBlank() } ?: "syntax error"
            throw ReceiptEditException("This is not valid JSON: $reason", code = "INVALID_JSON", cause = error)
        }
        if (!element.isJsonObject) {
            throw ReceiptEditException(
                "The JSON must be one object with \"seller\" and \"items\", like the sample invoice.",
                code = "INVALID_JSON",
            )
        }
        val body = element.asJsonObject
        val seller = body.get("seller")
        if (seller == null || !seller.isJsonObject) {
            throw ReceiptEditException(
                "The JSON needs a \"seller\" object with your business name, for example \"seller\": {\"name\": \"Your Business\"}.",
                code = "INVALID_INPUT",
                field = "seller",
            )
        }
        val items = body.get("items")
        if (items == null || !items.isJsonArray || items.asJsonArray.size() == 0) {
            throw ReceiptEditException(
                "The JSON needs an \"items\" list with at least one line, for example {\"description\": \"Design\", \"quantity\": 2, \"unit_price\": 50}.",
                code = "INVALID_INPUT",
                field = "items",
            )
        }
        return body
    }

    /**
     * Receipt when document_type is a receipt type, the layout is thermal or simple, or receipt-only
     * fields (tip, payment_method, time) are used. Invoice otherwise.
     */
    fun detectKind(body: JsonObject): DocumentKind {
        val type = text(body, "document_type")?.lowercase()
        if (type in RECEIPT_TYPES) return DocumentKind.RECEIPT
        if (type in INVOICE_TYPES) return DocumentKind.INVOICE
        val layout = text(body, "layout")?.lowercase()
        if (layout in RECEIPT_LAYOUTS) return DocumentKind.RECEIPT
        if (layout in INVOICE_LAYOUTS) return DocumentKind.INVOICE
        if (INVOICE_FIELDS.any { body.has(it) }) return DocumentKind.INVOICE
        if (RECEIPT_FIELDS.any { body.has(it) }) return DocumentKind.RECEIPT
        return DocumentKind.INVOICE
    }

    /** File extension the API will send back: xml for XML e-invoices, png when asked, pdf otherwise. */
    fun fileExtension(body: JsonObject): String {
        val einvoice = body.get("einvoice")
        if (einvoice != null && einvoice.isJsonObject) {
            val format = text(einvoice.asJsonObject, "format")?.lowercase()
            if (format in XML_EINVOICE_FORMATS) return "xml"
            if (format != null) return "pdf"
        }
        return if (text(body, "format")?.lowercase() == "png") "png" else "pdf"
    }

    /** "INV-1001.pdf", or the JSON file's name, or "invoice.pdf". Safe on every file system. */
    fun suggestedFileName(body: JsonObject, kind: DocumentKind, sourceFileName: String?): String {
        val number = text(body, "number")
        val base = when {
            number != null -> number
            sourceFileName != null -> sourceFileName.substringBeforeLast('.')
            else -> kind.label
        }
        val clean = base.replace(Regex("[^A-Za-z0-9._ -]+"), "-").trim('-', '.', ' ').take(80)
        return (clean.ifEmpty { kind.label }) + "." + fileExtension(body)
    }

    fun sampleInvoice(today: LocalDate): String {
        val body = JsonObject()
        body.addProperty("document_type", "invoice")
        body.addProperty("layout", "classic")
        body.addProperty("number", "INV-1001")
        body.addProperty("date", today.toString())
        body.addProperty("due_date", today.plusDays(30).toString())
        body.addProperty("currency", "USD")
        body.add("seller", party("Maple Lane Design Studio", "120 Maple Lane\nPortland, OR 97205", "billing@maplelane.example"))
        body.add("buyer", party("Harbor View Dental", "88 Harbor Road\nSeattle, WA 98101", "accounts@harborview.example"))
        val items = JsonArray()
        items.add(item("Logo design", 1, null, 450))
        items.add(item("Website updates", 3, "hour", 85))
        body.add("items", items)
        body.addProperty("tax_rate", 10.55)
        body.addProperty("tax_label", "Sales tax")
        body.addProperty("notes", "Thank you for your business.")
        body.addProperty("terms", "Payment due within 30 days.")
        return pretty.toJson(body) + "\n"
    }

    fun sampleReceipt(today: LocalDate): String {
        val body = JsonObject()
        body.addProperty("document_type", "receipt")
        body.addProperty("layout", "thermal")
        body.addProperty("number", "R-2041")
        body.addProperty("date", today.toString())
        body.addProperty("time", "14:05")
        body.addProperty("currency", "USD")
        body.add("seller", party("Corner Street Coffee", "41 Corner Street\nAustin, TX 78701", null))
        val items = JsonArray()
        items.add(item("Cappuccino", 2, null, 4.5))
        items.add(item("Blueberry muffin", 1, null, 3.25))
        body.add("items", items)
        body.addProperty("tax_rate", 8.25)
        body.addProperty("tip", 2)
        body.addProperty("payment_method", "Card")
        body.addProperty("notes", "Thanks for visiting!")
        return pretty.toJson(body) + "\n"
    }

    private fun party(name: String, address: String, email: String?): JsonObject {
        val party = JsonObject()
        party.addProperty("name", name)
        party.addProperty("address", address)
        if (email != null) party.addProperty("email", email)
        return party
    }

    private fun item(description: String, quantity: Int, unit: String?, unitPrice: Number): JsonObject {
        val item = JsonObject()
        item.addProperty("description", description)
        item.addProperty("quantity", quantity)
        if (unit != null) item.addProperty("unit", unit)
        item.addProperty("unit_price", unitPrice)
        return item
    }

    private fun text(obj: JsonObject, key: String): String? {
        val value = obj.get(key) ?: return null
        return if (value.isJsonPrimitive) value.asString.trim().takeIf { it.isNotEmpty() } else null
    }
}
