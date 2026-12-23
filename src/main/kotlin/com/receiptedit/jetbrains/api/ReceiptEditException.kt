package com.receiptedit.jetbrains.api

/**
 * An error from the ReceiptEdit API, a local input check, or the network (status 0).
 *
 * [code] is the API code (for example INVALID_INPUT, RATE_LIMITED, ZIP_NOT_FOUND) or one made here
 * (KEY_REQUIRED, INVALID_JSON, NETWORK_ERROR, TIMEOUT).
 */
class ReceiptEditException(
    message: String,
    val status: Int = 0,
    val code: String = "ERROR",
    val field: String? = null,
    val details: List<String> = emptyList(),
    val retryAfterSeconds: Double? = null,
    cause: Throwable? = null,
) : RuntimeException(message, cause) {

    /** The message plus the field and the failed rules, for a notification. */
    fun describe(): String {
        val parts = mutableListOf(message ?: "The ReceiptEdit API call failed.")
        if (field != null && !parts[0].contains(field)) parts.add("Field: $field.")
        if (details.isNotEmpty()) parts.add(details.take(5).joinToString(separator = " ") { "- $it" })
        return parts.joinToString(" ")
    }
}
