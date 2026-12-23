package com.receiptedit.jetbrains.actions

import com.intellij.ide.actions.RevealFileAction
import com.intellij.notification.NotificationAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.fileChooser.FileChooserFactory
import com.intellij.openapi.fileChooser.FileSaverDescriptor
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import com.receiptedit.jetbrains.api.ReceiptEditException
import com.receiptedit.jetbrains.core.DocumentJson
import com.receiptedit.jetbrains.core.Format
import com.receiptedit.jetbrains.ide.ApiKeyStore
import com.receiptedit.jetbrains.ide.ApiTask
import com.receiptedit.jetbrains.ide.Details
import com.receiptedit.jetbrains.ide.JsonInput
import com.receiptedit.jetbrains.ide.JsonSource
import com.receiptedit.jetbrains.ide.Notifier
import java.io.File
import java.nio.file.Files

/** Base for actions that read invoice or receipt JSON. Hidden in context menus of other files. */
abstract class JsonDocumentAction : ReceiptEditAction() {
    override fun update(e: AnActionEvent) {
        val available = e.project != null && JsonSource.isAvailable(e)
        e.presentation.isEnabled = available
        // Context menus (editor, project view) hide it for other files; the Tools menu shows it disabled.
        e.presentation.isVisible = available || !e.place.contains("popup", ignoreCase = true)
    }

    /** Reads and checks the JSON, or shows why it cannot be used. */
    protected fun readDocument(e: AnActionEvent): Pair<JsonInput, com.google.gson.JsonObject>? {
        val project = e.project
        val input = JsonSource.read(e)
        if (input == null) {
            Notifier.warning(project, "Open an invoice or receipt JSON file first, or insert a sample with ReceiptEdit, Insert Sample Invoice JSON.")
            return null
        }
        return try {
            input to DocumentJson.parse(input.text)
        } catch (error: ReceiptEditException) {
            Notifier.failure(project, error)
            null
        }
    }
}

/** Subtotal, discounts, taxes and total from the JSON, with the free totals endpoint. No document is made. */
class CalculateTotalsAction : JsonDocumentAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project
        val (input, body) = readDocument(e) ?: return
        val kind = DocumentJson.detectKind(body)
        ApiTask.run(project, "Calculating ${kind.label} totals", call = { it.totals(kind, body) }) { data ->
            Notifier.info(
                project,
                Format.totalsSummary(kind, data),
                Notifier.copy("Copy total", Format.totalValue(data)),
                Details.action(project, "${kind.title} totals.md", Format.totalsMarkdown(kind, data, input.fileName)),
            )
        }
    }
}

/** Makes the invoice or receipt file with the user's API key and saves it where the user picks. */
class CreateDocumentAction : JsonDocumentAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project
        val (input, body) = readDocument(e) ?: return
        // The password safe can be slow (system keychain), so read the key off the UI thread.
        ApplicationManager.getApplication().executeOnPooledThread {
            val key = ApiKeyStore.get()
            ApplicationManager.getApplication().invokeLater({
                if (project != null && project.isDisposed) return@invokeLater
                if (key == null) {
                    Notifier.failure(project, ReceiptEditException(
                        "Add your free ReceiptEdit API key to create PDFs (300 documents a month). Sales tax lookups and totals work without a key.",
                        status = 401,
                        code = "KEY_REQUIRED",
                    ))
                } else {
                    saveAndCreate(project, input, body, key)
                }
            }, ModalityState.nonModal())
        }
    }

    private fun saveAndCreate(project: Project?, input: JsonInput, body: com.google.gson.JsonObject, key: String) {
        val kind = DocumentJson.detectKind(body)
        val extension = DocumentJson.fileExtension(body)
        val descriptor = FileSaverDescriptor(
            "Save ${kind.title}",
            "ReceiptEdit makes the ${kind.label} from the JSON and saves it here.",
            extension,
        )
        val target = FileChooserFactory.getInstance().createSaveFileDialog(descriptor, project)
            .save(input.directory?.takeIf { it.isInLocalFileSystem }?.toNioPath(), DocumentJson.suggestedFileName(body, kind, input.fileName))
            ?.file ?: return

        ApiTask.run(project, "Creating ${kind.label} with ReceiptEdit", key, call = { client ->
            val document = client.createDocument(kind, body)
            Files.write(target.toPath(), document.data)
            LocalFileSystem.getInstance().refreshAndFindFileByNioFile(target.toPath())
            document
        }) { document ->
            val facts = mutableListOf("${kind.title} saved to ${target.name}.")
            document.total?.let { facts.add("Total: $it.") }
            document.remainingMonth?.let { facts.add("$it documents left this month.") }
            Notifier.info(project, facts.joinToString(" "), openFile(target), showInFolder(target))
        }
    }

    private fun openFile(file: File): NotificationAction = NotificationAction.createSimple("Open file") {
        RevealFileAction.openFile(file)
    }

    private fun showInFolder(file: File): NotificationAction = NotificationAction.createSimple(RevealFileAction.getActionName()) {
        RevealFileAction.openDirectory(file.parentFile)
    }
}
