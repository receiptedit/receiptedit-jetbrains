package com.receiptedit.jetbrains.actions

import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.ui.InputValidatorEx
import com.intellij.openapi.ui.Messages
import com.receiptedit.jetbrains.api.ReceiptEditClient
import com.receiptedit.jetbrains.core.Format
import com.receiptedit.jetbrains.ide.ApiTask
import com.receiptedit.jetbrains.ide.Details
import com.receiptedit.jetbrains.ide.Notifier

/** Base for every ReceiptEdit action: works while indexing, updates on a background thread. */
abstract class ReceiptEditAction : DumbAwareAction() {
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    /** Selected text in the editor, trimmed, if any. */
    protected fun selectedText(e: AnActionEvent): String? =
        e.getData(CommonDataKeys.EDITOR)?.selectionModel?.selectedText?.trim()?.takeIf { it.isNotEmpty() && it.length < 60 }
}

/** Free lookup of the combined state and local rate for a US ZIP code. */
class SalesTaxByZipAction : ReceiptEditAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project
        val initial = selectedText(e)?.takeIf { ReceiptEditClient.isValidZip(it) } ?: ""
        val zip = Messages.showInputDialog(
            project,
            "US ZIP code. Free lookup from the states' official rate files, no API key needed.",
            "ReceiptEdit: Sales Tax by ZIP Code",
            null,
            initial,
            object : InputValidatorEx {
                override fun getErrorText(inputString: String): String? =
                    if (ReceiptEditClient.isValidZip(inputString)) null else "Enter a 5-digit US ZIP code, like 98101 or 98101-2034."
            },
        )?.trim() ?: return

        ApiTask.run(project, "Looking up sales tax for $zip", call = { it.salesTaxByZip(zip) }) { data ->
            Notifier.info(
                project,
                Format.zipSummary(data),
                Notifier.copy("Copy rate", Format.zipRate(data)),
                Details.action(project, "Sales tax ${zip}.md", Format.zipMarkdown(data)),
            )
        }
    }
}

/** Free lookup of one state's sales tax by name, slug or two-letter code. */
class SalesTaxByStateAction : ReceiptEditAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project
        val initial = selectedText(e)?.takeIf { it.length <= 30 && it.all { c -> c.isLetter() || c == ' ' || c == '-' } } ?: ""
        val state = Messages.showInputDialog(
            project,
            "US state name, slug or two-letter code, like California, new-york or TX. Free, no API key needed.",
            "ReceiptEdit: Sales Tax by State",
            null,
            initial,
            object : InputValidatorEx {
                override fun getErrorText(inputString: String): String? =
                    if (inputString.isNotBlank()) null else "Enter a US state, like California or TX."
            },
        )?.trim() ?: return

        ApiTask.run(project, "Looking up sales tax for $state", call = { it.salesTaxByState(state) }) { data ->
            val code = data.get("state_code")?.takeIf { it.isJsonPrimitive }?.asString ?: state
            Notifier.info(
                project,
                Format.stateSummary(data),
                Notifier.copy("Copy state rate", Format.stateRate(data)),
                Details.action(project, "Sales tax $code.md", Format.stateMarkdown(data)),
            )
        }
    }
}
