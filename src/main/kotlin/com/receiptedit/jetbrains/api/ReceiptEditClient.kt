package com.receiptedit.jetbrains.api

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.receiptedit.jetbrains.ReceiptEditLinks
import java.io.IOException
import java.net.ProxySelector
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpTimeoutException
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/** Which document endpoint a JSON body goes to. */
enum class DocumentKind(val path: String, val label: String, val title: String) {
    INVOICE("/api/v1/invoices", "invoice", "Invoice"),
    RECEIPT("/api/v1/receipts", "receipt", "Receipt"),
}

/** A document file made by the API, with the facts from its response headers. */
class DocumentFile(
    val data: ByteArray,
    val contentType: String,
    val fileName: String?,
    val documentId: String?,
    val total: String?,
    val remainingMonth: Int?,
    val replayed: Boolean,
    val idempotencyKey: String,
)

/**
 * Small client for the ReceiptEdit REST API (https://receiptedit.com/developers).
 *
 * Same behavior as the official SDKs: up to [maxRetries] retries on 503 BUSY, 429 RATE_LIMITED and
 * 409 IDEMPOTENCY_IN_PROGRESS after waiting Retry-After seconds, retries on network errors, and one
 * Idempotency-Key per document call that every retry reuses, so a retry never makes a second document.
 * Sales tax, totals and layouts need no key. Documents need [apiKey].
 *
 * Calls block, so run them off the UI thread. [checkCanceled] is called before each attempt and while
 * waiting, so a progress indicator can stop the call.
 */
class ReceiptEditClient(
    baseUrl: String = DEFAULT_BASE_URL,
    private val apiKey: String? = null,
    private val maxRetries: Int = 2,
    private val maxRetryDelaySeconds: Long = 60,
    private val requestTimeout: Duration = Duration.ofSeconds(60),
    private val sleeper: (Long) -> Unit = { Thread.sleep(it) },
    private val checkCanceled: () -> Unit = {},
    private val httpClient: HttpClient = defaultHttpClient(),
) {
    val baseUrl: String = baseUrl.trimEnd('/')

    /** Combined state and local sales tax rate for a US ZIP code ("98101" or "98101-2034"). */
    fun salesTaxByZip(zip: String): JsonObject =
        jsonObject(send("GET", "/api/v1/sales-tax/zip/" + encode(normalizeZip(zip)), null, null, false))

    /** One state by slug ("new-york"), name ("New York") or code ("NY"). */
    fun salesTaxByState(state: String): JsonObject =
        jsonObject(send("GET", "/api/v1/sales-tax/" + encode(normalizeState(state)), null, null, false))

    /** Invoice and receipt layouts, document types and label languages. */
    fun layouts(): JsonObject = jsonObject(send("GET", "/api/v1/layouts", null, null, false))

    /** Subtotal, discounts, each tax line and the total, without making a file. Free and not counted. */
    fun totals(kind: DocumentKind, body: JsonObject): JsonObject {
        val payload = body.deepCopy()
        payload.remove("output")
        return jsonObject(send("POST", kind.path + "/totals", payload.toString(), null, false))
    }

    /** Makes the document and returns the file (PDF, PNG, or XML for XML e-invoice formats). Needs a key. */
    fun createDocument(kind: DocumentKind, body: JsonObject, idempotencyKey: String = UUID.randomUUID().toString()): DocumentFile {
        if (apiKey.isNullOrBlank()) {
            throw ReceiptEditException(
                "An API key is needed to make documents. Get a free key at ${ReceiptEditLinks.API_KEY} and add it in Settings, Tools, ReceiptEdit.",
                status = 401,
                code = "KEY_REQUIRED",
            )
        }
        val payload = body.deepCopy()
        payload.addProperty("output", "file")
        val response = send("POST", kind.path, payload.toString(), idempotencyKey, true)
        val headers = response.headers()
        val disposition = headers.firstValue("content-disposition").orElse("")
        val fileName = Regex("filename=\"([^\"]+)\"").find(disposition)?.groupValues?.get(1)
        return DocumentFile(
            data = response.body(),
            contentType = headers.firstValue("content-type").orElse("application/octet-stream"),
            fileName = fileName,
            documentId = headers.firstValue("x-receiptedit-document-id").orElse(null),
            total = headers.firstValue("x-receiptedit-total").orElse(null),
            remainingMonth = headers.firstValue("x-ratelimit-remaining-month").orElse(null)?.trim()?.toIntOrNull(),
            replayed = headers.firstValue("idempotent-replayed").orElse("") == "true",
            idempotencyKey = idempotencyKey,
        )
    }

    private fun send(method: String, path: String, body: String?, idempotencyKey: String?, auth: Boolean): HttpResponse<ByteArray> {
        val uri = URI.create(baseUrl + path)
        var attempt = 0
        while (true) {
            checkCanceled()
            val builder = HttpRequest.newBuilder(uri)
                .timeout(requestTimeout)
                .header("Accept", "application/json, application/pdf, image/png, application/xml")
                .header("User-Agent", ReceiptEditLinks.USER_AGENT)
            if (body != null) {
                builder.header("Content-Type", "application/json")
                builder.method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
            } else {
                builder.method(method, HttpRequest.BodyPublishers.noBody())
            }
            if (auth) builder.header("Authorization", "Bearer " + apiKey!!.trim())
            if (idempotencyKey != null) builder.header("Idempotency-Key", idempotencyKey)

            val response: HttpResponse<ByteArray>
            try {
                response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray())
            } catch (error: IOException) {
                if (attempt < maxRetries) {
                    pause(minOf(1000L shl attempt, maxRetryDelaySeconds * 1000))
                    attempt += 1
                    continue
                }
                throw networkError(error)
            } catch (error: InterruptedException) {
                Thread.currentThread().interrupt()
                throw ReceiptEditException("The request was stopped.", code = "CANCELLED", cause = error)
            }
            if (response.statusCode() in 200..299) return response

            val error = errorFromResponse(response.statusCode(), response.body(), response.headers().firstValue("retry-after").orElse(null))
            val wait = error.retryAfterSeconds ?: 1.0
            if (attempt < maxRetries && "${error.status}:${error.code}" in RETRYABLE && wait <= maxRetryDelaySeconds) {
                pause((wait * 1000).toLong())
                attempt += 1
                continue
            }
            throw error
        }
    }

    private fun pause(millis: Long) {
        var left = millis
        while (left > 0) {
            checkCanceled()
            val step = minOf(left, 200L)
            try {
                sleeper(step)
            } catch (error: InterruptedException) {
                Thread.currentThread().interrupt()
                throw ReceiptEditException("The request was stopped.", code = "CANCELLED", cause = error)
            }
            left -= step
        }
    }

    private fun jsonObject(response: HttpResponse<ByteArray>): JsonObject {
        val text = String(response.body(), StandardCharsets.UTF_8)
        val element = try {
            JsonParser.parseString(text)
        } catch (error: RuntimeException) {
            null
        }
        if (element == null || !element.isJsonObject) {
            throw ReceiptEditException(
                "The ReceiptEdit API sent an answer this plugin does not understand.",
                status = response.statusCode(),
                code = "BAD_RESPONSE",
            )
        }
        return element.asJsonObject
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://receiptedit.com"

        /** Status and code pairs that are safe to retry after waiting Retry-After seconds. */
        val RETRYABLE = setOf("503:BUSY", "429:RATE_LIMITED", "409:IDEMPOTENCY_IN_PROGRESS")

        private val ZIP = Regex("^\\d{5}(-?\\d{4})?$")
        private val KEY = Regex("^[A-Za-z0-9_.\\-]{8,200}$")

        /** Uses the IDE's proxy settings: the IDE installs its own default ProxySelector. */
        fun defaultHttpClient(): HttpClient {
            val builder = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(20))
                .followRedirects(HttpClient.Redirect.NORMAL)
            ProxySelector.getDefault()?.let { builder.proxy(it) }
            return builder.build()
        }

        fun isValidZip(value: String): Boolean = ZIP.matches(value.trim())

        fun isValidApiKey(value: String): Boolean = KEY.matches(value.trim())

        fun normalizeZip(zip: String): String {
            val value = zip.trim()
            if (!ZIP.matches(value)) {
                throw ReceiptEditException(
                    "Enter a 5-digit US ZIP code, like 98101 or 98101-2034.",
                    code = "INVALID_INPUT",
                    field = "zip",
                )
            }
            return value
        }

        /** "New York" and "new_york" become "new-york"; "TX" becomes "tx". */
        fun normalizeState(state: String): String {
            val value = state.trim().lowercase().replace(Regex("[\\s_]+"), "-")
            if (value.isEmpty()) {
                throw ReceiptEditException(
                    "Enter a US state name, slug or two-letter code, like California, new-york or TX.",
                    code = "INVALID_INPUT",
                    field = "state",
                )
            }
            return value
        }

        private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20")

        /** Seconds from a Retry-After header: a number or an HTTP date. */
        fun parseRetryAfter(value: String?): Double? {
            val text = value?.trim().orEmpty()
            if (text.isEmpty()) return null
            text.toDoubleOrNull()?.let { return if (it.isFinite()) maxOf(0.0, it) else null }
            return try {
                val date = ZonedDateTime.parse(text, DateTimeFormatter.RFC_1123_DATE_TIME)
                maxOf(0.0, (date.toInstant().toEpochMilli() - System.currentTimeMillis()) / 1000.0)
            } catch (error: RuntimeException) {
                null
            }
        }

        /**
         * Maps an error answer to [ReceiptEditException]. Two shapes exist:
         * {"error":{"code","message","field","details"}} and, for the sales tax 404s,
         * {"error":"zip_not_found","message":"..."} which becomes code ZIP_NOT_FOUND.
         */
        fun errorFromResponse(status: Int, body: ByteArray, retryAfter: String?): ReceiptEditException {
            var code = "HTTP_$status"
            var message = "The ReceiptEdit API answered with HTTP $status."
            var field: String? = null
            var details: List<String> = emptyList()
            val element: JsonElement? = try {
                JsonParser.parseString(String(body, StandardCharsets.UTF_8))
            } catch (error: RuntimeException) {
                null
            }
            if (element != null && element.isJsonObject) {
                val json = element.asJsonObject
                val error = json.get("error")
                if (error != null && error.isJsonObject) {
                    val obj = error.asJsonObject
                    stringOf(obj.get("code"))?.let { code = it }
                    stringOf(obj.get("message"))?.let { message = it }
                    field = stringOf(obj.get("field"))
                    val list = obj.get("details")
                    if (list != null && list.isJsonArray) details = list.asJsonArray.mapNotNull(::detailText)
                } else if (error != null && error.isJsonPrimitive) {
                    stringOf(error)?.let { code = it.uppercase() }
                    stringOf(json.get("message"))?.let { message = it }
                } else {
                    stringOf(json.get("message"))?.let { message = it }
                }
            }
            if (status == 429 && code == "HTTP_429") code = "RATE_LIMITED"
            return ReceiptEditException(message, status, code, field, details, parseRetryAfter(retryAfter))
        }

        private fun stringOf(element: JsonElement?): String? =
            if (element != null && element.isJsonPrimitive) element.asString.takeIf { it.isNotBlank() } else null

        private fun detailText(element: JsonElement): String? {
            if (element.isJsonPrimitive) return element.asString
            if (!element.isJsonObject) return null
            val obj = element.asJsonObject
            val text = stringOf(obj.get("message")) ?: return null
            val rule = stringOf(obj.get("rule"))
            return if (rule != null) "$rule: $text" else text
        }

        private fun networkError(error: IOException): ReceiptEditException =
            if (error is HttpTimeoutException) {
                ReceiptEditException("The ReceiptEdit API did not answer in time. Please try again.", code = "TIMEOUT", cause = error)
            } else {
                val reason = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
                ReceiptEditException(
                    "Could not reach receiptedit.com ($reason). Check your internet connection or the IDE proxy settings.",
                    code = "NETWORK_ERROR",
                    cause = error,
                )
            }
    }
}
