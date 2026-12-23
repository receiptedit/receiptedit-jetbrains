package com.receiptedit.jetbrains.settings

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.options.ConfigurationException
import com.intellij.ui.components.JBPasswordField
import com.intellij.ui.dsl.builder.COLUMNS_LARGE
import com.intellij.ui.dsl.builder.columns
import com.intellij.ui.dsl.builder.panel
import com.receiptedit.jetbrains.ReceiptEditLinks
import com.receiptedit.jetbrains.api.ReceiptEditClient
import com.receiptedit.jetbrains.ide.ApiKeyStore
import javax.swing.JComponent

/** Settings, Tools, ReceiptEdit: the optional free API key, stored in the IDE password safe. */
class ReceiptEditConfigurable : Configurable {
    private val keyField = JBPasswordField()

    /** The saved key once it has been read from the password safe; null until then. */
    @Volatile
    private var savedKey: String? = null

    override fun getDisplayName(): String = "ReceiptEdit"

    override fun createComponent(): JComponent {
        loadKey()
        return panel {
            row("API key:") {
                cell(keyField)
                    .columns(COLUMNS_LARGE)
                    .comment(
                        "Needed only to create invoice and receipt PDFs (free, 300 documents a month). " +
                            "Sales tax lookups and totals work without a key. " +
                            "<a href=\"${ReceiptEditLinks.API_KEY}\">Get a free key</a>",
                    )
            }
            row {
                comment(
                    "The key is kept in the IDE password safe, not in settings files, and is sent only to receiptedit.com. " +
                        "Leave the field empty and click Apply to remove it.",
                )
            }
            row {
                browserLink("API docs", ReceiptEditLinks.DEVELOPERS)
                browserLink("Receipt maker", ReceiptEditLinks.RECEIPT_MAKER)
                browserLink("Invoice generator", ReceiptEditLinks.INVOICE_GENERATOR)
                browserLink("Privacy policy", ReceiptEditLinks.PRIVACY)
            }
        }
    }

    private fun loadKey() {
        ApplicationManager.getApplication().executeOnPooledThread {
            val key = ApiKeyStore.get().orEmpty()
            ApplicationManager.getApplication().invokeLater({
                savedKey = key
                keyField.text = key
            }, ModalityState.any())
        }
    }

    private fun enteredKey(): String = String(keyField.password).trim()

    override fun isModified(): Boolean {
        val saved = savedKey ?: return false
        return enteredKey() != saved
    }

    override fun apply() {
        val key = enteredKey()
        if (key.isNotEmpty() && !ReceiptEditClient.isValidApiKey(key)) {
            throw ConfigurationException("Paste the free API key from ${ReceiptEditLinks.API_KEY}. It starts with re_live_.")
        }
        savedKey = key
        ApplicationManager.getApplication().executeOnPooledThread { ApiKeyStore.set(key) }
    }

    override fun reset() {
        savedKey?.let { keyField.text = it }
    }
}
