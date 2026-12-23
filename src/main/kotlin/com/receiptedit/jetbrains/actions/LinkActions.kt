package com.receiptedit.jetbrains.actions

import com.intellij.ide.BrowserUtil
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.options.ShowSettingsUtil
import com.receiptedit.jetbrains.ReceiptEditLinks
import com.receiptedit.jetbrains.settings.ReceiptEditConfigurable

abstract class OpenLinkAction(private val url: String) : ReceiptEditAction() {
    override fun actionPerformed(e: AnActionEvent) {
        BrowserUtil.browse(url)
    }
}

class OpenReceiptMakerAction : OpenLinkAction(ReceiptEditLinks.RECEIPT_MAKER)

class OpenInvoiceGeneratorAction : OpenLinkAction(ReceiptEditLinks.INVOICE_GENERATOR)

class OpenApiDocsAction : OpenLinkAction(ReceiptEditLinks.DEVELOPERS)

class OpenSettingsAction : ReceiptEditAction() {
    override fun actionPerformed(e: AnActionEvent) {
        ShowSettingsUtil.getInstance().showSettingsDialog(e.project, ReceiptEditConfigurable::class.java)
    }
}
