package com.receiptedit.jetbrains.actions

import com.intellij.ide.scratch.ScratchFileService
import com.intellij.ide.scratch.ScratchRootType
import com.intellij.lang.Language
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.fileTypes.PlainTextLanguage
import com.receiptedit.jetbrains.core.DocumentJson
import com.receiptedit.jetbrains.ide.JsonSource
import com.receiptedit.jetbrains.ide.Notifier
import java.time.LocalDate

/**
 * Puts a sample document into an empty JSON editor (or over the selection). Anywhere else it opens
 * the sample as a new scratch file, so existing code is never mixed with it.
 */
abstract class InsertSampleAction(private val kind: String, private val sample: (LocalDate) -> String) : ReceiptEditAction() {
    override fun update(e: AnActionEvent) {
        e.presentation.isEnabledAndVisible = e.project != null
    }

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val text = sample(LocalDate.now())
        val editor = e.getData(CommonDataKeys.EDITOR)
        val file = editor?.let { FileDocumentManager.getInstance().getFile(it.document) }
        if (editor != null && editor.document.isWritable && (file == null || JsonSource.isJsonFile(file))) {
            val selection = editor.selectionModel
            if (selection.hasSelection() || editor.document.text.isBlank()) {
                WriteCommandAction.runWriteCommandAction(project, "Insert Sample $kind JSON", null, {
                    if (selection.hasSelection()) {
                        editor.document.replaceString(selection.selectionStart, selection.selectionEnd, text)
                        selection.removeSelection()
                    } else {
                        editor.document.setText(text)
                    }
                })
                return
            }
        }
        val language = Language.findLanguageByID("JSON") ?: PlainTextLanguage.INSTANCE
        val scratch = ScratchRootType.getInstance().createScratchFile(
            project,
            "receiptedit-${kind.lowercase()}.json",
            language,
            text,
            ScratchFileService.Option.create_new_always,
        ) ?: return
        OpenFileDescriptor(project, scratch).navigate(true)
        Notifier.info(
            project,
            "Sample ${kind.lowercase()} opened as a scratch file. Edit it, then choose ReceiptEdit, Calculate Totals from JSON or Create PDF from JSON.",
        )
    }
}

class InsertSampleInvoiceAction : InsertSampleAction("Invoice", DocumentJson::sampleInvoice)

class InsertSampleReceiptAction : InsertSampleAction("Receipt", DocumentJson::sampleReceipt)
