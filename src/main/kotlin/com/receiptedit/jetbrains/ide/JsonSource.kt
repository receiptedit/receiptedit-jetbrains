package com.receiptedit.jetbrains.ide

import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile

/** The JSON a document action works on: the editor selection, the editor's text, or a selected .json file. */
class JsonInput(val text: String, val fileName: String?, val directory: VirtualFile?)

object JsonSource {
    private val JSON_EXTENSIONS = setOf("json", "jsonc", "json5")

    fun isJsonFile(file: VirtualFile?): Boolean =
        file != null && !file.isDirectory &&
            (file.extension?.lowercase() in JSON_EXTENSIONS || file.fileType.name.contains("JSON", ignoreCase = true))

    /** True when the action has JSON to read. Called from update() on a background thread with read access. */
    fun isAvailable(e: AnActionEvent): Boolean {
        val editor = e.getData(CommonDataKeys.EDITOR)
        if (editor != null) {
            return isJsonFile(editorFile(editor, e)) || editor.selectionModel.hasSelection()
        }
        return isJsonFile(e.getData(CommonDataKeys.VIRTUAL_FILE))
    }

    /** Reads the JSON on the UI thread when the action runs. */
    fun read(e: AnActionEvent): JsonInput? {
        val editor = e.getData(CommonDataKeys.EDITOR)
        if (editor != null) {
            val file = editorFile(editor, e)
            val selected = editor.selectionModel.selectedText
            val text = if (!selected.isNullOrBlank()) selected else editor.document.text
            return JsonInput(text, file?.name, file?.parent)
        }
        val file = e.getData(CommonDataKeys.VIRTUAL_FILE)
        if (!isJsonFile(file) || file == null) return null
        val text = FileDocumentManager.getInstance().getDocument(file)?.text ?: VfsUtilCore.loadText(file)
        return JsonInput(text, file.name, file.parent)
    }

    private fun editorFile(editor: Editor, e: AnActionEvent): VirtualFile? =
        FileDocumentManager.getInstance().getFile(editor.document) ?: e.getData(CommonDataKeys.VIRTUAL_FILE)
}
