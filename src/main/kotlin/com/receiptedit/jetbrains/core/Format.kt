package com.receiptedit.jetbrains.core

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.receiptedit.jetbrains.ReceiptEditLinks
import com.receiptedit.jetbrains.api.DocumentKind
import java.math.BigDecimal
import java.math.RoundingMode

/** Text for notifications and the Markdown detail pages. No IDE classes here. */
object Format {
    private val ZERO_DECIMAL_CURRENCIES = setOf(
        "BIF", "CLP", "DJF", "GNF", "ISK", "JPY", "KMF", "KRW", "PYG", "RWF", "UGX", "VND", "VUV", "XAF", "XOF", "XPF",
    )

    // ZIP sales tax

    fun zipSummary(data: JsonObject): String {
        val mixed = if (bool(data, "mixed")) " (this ZIP covers more than one tax area, see details)" else ""
        return "ZIP ${str(data, "zip")}, ${str(data, "state")}: ${pct(data, "rate_pct")} combined sales tax$mixed."
    }

    fun zipRate(data: JsonObject): String = number(data, "rate_pct")?.toPlainString() ?: ""

    fun zipMarkdown(data: JsonObject): String {
        val lines = mutableListOf(
            "# ${pct(data, "rate_pct")} sales tax in ZIP ${str(data, "zip")} (${str(data, "state")}, ${str(data, "state_code")})",
            "",
        )
        val rates = data.get("rates")
        if (rates != null && rates.isJsonArray && rates.asJsonArray.size() > 0) {
            lines.add("| Area | Combined | State | County | City | Special | Share of ZIP |")
            lines.add("|---|---:|---:|---:|---:|---:|---:|")
            for (element in rates.asJsonArray) {
                if (!element.isJsonObject) continue
                val rate = element.asJsonObject
                val share = number(rate, "share")?.let { it.multiply(BigDecimal(100)).setScale(0, RoundingMode.HALF_UP).toPlainString() + "%" } ?: "-"
                lines.add(
                    "| ${cell(str(rate, "jurisdiction"))} | ${pct(rate, "combined_rate_pct")} | ${pct(rate, "state_rate_pct")} | " +
                        "${pct(rate, "county_rate_pct")} | ${pct(rate, "city_rate_pct")} | ${pct(rate, "special_rate_pct")} | $share |",
                )
            }
            lines.add("")
        }
        for (key in listOf("note", "accuracy_note")) {
            str(data, key).takeIf { it.isNotEmpty() }?.let { lines.add(it); lines.add("") }
        }
        str(data, "rates_as_of").takeIf { it.isNotEmpty() }?.let { lines.add("Rates as of $it."); lines.add("") }
        lines.add(attribution())
        return lines.joinToString("\n") + "\n"
    }

    // State sales tax

    fun stateSummary(data: JsonObject): String {
        val name = str(data, "state")
        val code = str(data, "state_code")
        val head = if (code.isNotEmpty()) "$name ($code)" else name
        val base = "$head: ${pct(data, "state_sales_tax_pct")} state sales tax"
        val avg = number(data, "avg_combined_sales_tax_pct")
        return if (avg != null) "$base, ${avg.toPlainString()}% average combined with local taxes." else "$base."
    }

    fun stateRate(data: JsonObject): String = number(data, "state_sales_tax_pct")?.toPlainString() ?: ""

    fun stateMarkdown(data: JsonObject): String {
        val lines = mutableListOf("# Sales tax in ${str(data, "state")} (${str(data, "state_code")})", "")
        lines.add("| | Rate |")
        lines.add("|---|---:|")
        lines.add("| State sales tax | ${pct(data, "state_sales_tax_pct")} |")
        lines.add("| Average combined rate with local taxes | ${pct(data, "avg_combined_sales_tax_pct")} |")
        lines.add("")
        val facts = listOf(
            "rate_label" to "Rate",
            "rate_note" to "Note",
            "average_rate_note" to "Average rate",
            "grocery_tax_status" to "Groceries",
            "grocery_tax_note" to "Grocery note",
            "lodging_tax_note" to "Lodging",
            "rates_as_of" to "Rates as of",
            "official_source" to "Official source",
        )
        for ((key, label) in facts) {
            str(data, key).takeIf { it.isNotEmpty() }?.let { lines.add("- **$label:** ${it.replace(Regex("\\r?\\n"), " ")}") }
        }
        lines.add("")
        lines.add(attribution())
        return lines.joinToString("\n") + "\n"
    }

    // Totals

    fun totalsSummary(kind: DocumentKind, data: JsonObject): String {
        val currency = currencyOf(data)
        val totals = obj(data, "totals") ?: return "${kind.title} totals calculated."
        val parts = mutableListOf("subtotal ${money(totals, "subtotal", currency)}")
        if (nonZero(totals, "discount")) parts.add("discount ${money(totals, "discount", currency)}")
        parts.add("tax ${money(totals, "tax", currency)}")
        if (nonZero(totals, "shipping")) parts.add("shipping ${money(totals, "shipping", currency)}")
        if (nonZero(totals, "tip")) parts.add("tip ${money(totals, "tip", currency)}")
        var text = "${kind.title} total: ${money(totals, "total", currency)} $currency (${parts.joinToString(", ")})."
        if (nonZero(totals, "amount_paid")) text += " Balance due: ${money(totals, "balance_due", currency)} $currency."
        return text
    }

    fun totalValue(data: JsonObject): String = obj(data, "totals")?.let { money(it, "total", currencyOf(data)) } ?: ""

    fun totalsMarkdown(kind: DocumentKind, data: JsonObject, source: String?): String {
        val currency = currencyOf(data)
        val totals = obj(data, "totals") ?: JsonObject()
        val type = str(data, "document_type").ifEmpty { kind.label }.replace('_', ' ')
        val lines = mutableListOf("# ${type.replaceFirstChar { it.uppercaseChar() }} totals ($currency)", "")
        if (source != null) {
            lines.add("From `${source.replace("`", "'")}`.")
            lines.add("")
        }
        val items = data.get("lines")
        if (items != null && items.isJsonArray && items.asJsonArray.size() > 0) {
            lines.add("| Item | Qty | Unit price | Discount | Amount | Tax |")
            lines.add("|---|---:|---:|---:|---:|---|")
            for (element in items.asJsonArray) {
                if (!element.isJsonObject) continue
                val line = element.asJsonObject
                val taxes = line.get("taxes")?.takeIf { it.isJsonArray }?.asJsonArray
                    ?.mapNotNull { it.takeIf(JsonElement::isJsonObject)?.asJsonObject }
                    ?.joinToString(", ") { "${str(it, "label")} ${pct(it, "rate")}".trim() }
                    .orEmpty()
                lines.add(
                    "| ${cell(str(line, "description"))} | ${num(line, "quantity")} | ${money(line, "unit_price", currency)} | " +
                        "${money(line, "discount", currency)} | ${money(line, "amount", currency)} | ${cell(taxes.ifEmpty { "-" })} |",
                )
            }
            lines.add("")
        }
        lines.add("| | $currency |")
        lines.add("|---|---:|")
        lines.add("| Subtotal | ${money(totals, "subtotal", currency)} |")
        if (nonZero(totals, "discount")) lines.add("| Discount | ${money(totals, "discount", currency)} |")
        val taxes = totals.get("taxes")
        if (taxes != null && taxes.isJsonArray && taxes.asJsonArray.size() > 0) {
            for (element in taxes.asJsonArray) {
                if (!element.isJsonObject) continue
                val tax = element.asJsonObject
                lines.add("| ${cell(str(tax, "label").ifEmpty { "Tax" })} (${pct(tax, "rate")}) | ${money(tax, "amount", currency)} |")
            }
        } else {
            lines.add("| Tax | ${money(totals, "tax", currency)} |")
        }
        if (nonZero(totals, "shipping")) lines.add("| Shipping | ${money(totals, "shipping", currency)} |")
        if (nonZero(totals, "tip")) lines.add("| Tip | ${money(totals, "tip", currency)} |")
        lines.add("| **Total** | **${money(totals, "total", currency)}** |")
        if (nonZero(totals, "amount_paid")) {
            lines.add("| Paid | ${money(totals, "amount_paid", currency)} |")
            lines.add("| Balance due | ${money(totals, "balance_due", currency)} |")
        }
        if (bool(totals, "prices_include_tax")) {
            lines.add("")
            lines.add("Prices include tax.")
        }
        lines.add("")
        lines.add("Calculated by [ReceiptEdit](${ReceiptEditLinks.SITE}) with the free totals API. No document was made.")
        return lines.joinToString("\n") + "\n"
    }

    // Helpers

    private fun attribution() = "Data by [ReceiptEdit](${ReceiptEditLinks.SITE}), from the free [sales tax API](${ReceiptEditLinks.DEVELOPERS})."

    private fun currencyOf(data: JsonObject): String =
        str(data, "currency").ifEmpty { obj(data, "totals")?.let { str(it, "currency") }.orEmpty() }.ifEmpty { "USD" }.uppercase()

    private fun obj(data: JsonObject, key: String): JsonObject? = data.get(key)?.takeIf { it.isJsonObject }?.asJsonObject

    private fun str(data: JsonObject, key: String): String {
        val value = data.get(key) ?: return ""
        return if (value.isJsonPrimitive) value.asString.trim() else ""
    }

    private fun bool(data: JsonObject, key: String): Boolean {
        val value = data.get(key) ?: return false
        return value.isJsonPrimitive && value.asJsonPrimitive.isBoolean && value.asBoolean
    }

    fun number(data: JsonObject, key: String): BigDecimal? {
        val value = data.get(key) ?: return null
        if (!value.isJsonPrimitive || !value.asJsonPrimitive.isNumber) return null
        return try {
            value.asBigDecimal.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }
        } catch (error: NumberFormatException) {
            null
        }
    }

    private fun nonZero(data: JsonObject, key: String): Boolean = number(data, key)?.let { it.signum() != 0 } ?: false

    private fun pct(data: JsonObject, key: String): String = number(data, key)?.let { it.toPlainString() + "%" } ?: "-"

    private fun num(data: JsonObject, key: String): String = number(data, key)?.toPlainString() ?: "-"

    private fun money(data: JsonObject, key: String, currency: String): String {
        val value = number(data, key) ?: return "-"
        val scale = if (currency in ZERO_DECIMAL_CURRENCIES) 0 else maxOf(2, value.scale())
        return value.setScale(scale, RoundingMode.HALF_UP).toPlainString()
    }

    private fun cell(text: String): String = text.replace("|", "/").replace(Regex("\\r?\\n"), " ")
}
