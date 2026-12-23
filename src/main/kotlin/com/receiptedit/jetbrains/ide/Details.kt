package com.receiptedit.jetbrains.ide

import com.intellij.notification.NotificationAction
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.fileTypes.FileTypeManager
import com.intellij.openapi.fileTypes.PlainTextFileType
import com.intellij.openapi.fileTypes.UnknownFileType
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.testFramework.LightVirtualFile

/** Opens a read-only Markdown page (rendered when the Markdown plugin is on, plain text otherwise). */
object Details {
    fun open(project: Project?, fileName: String, markdown: String) {
        if (project == null || project.isDisposed) {
            Messages.showInfoMessage(markdown, "ReceiptEdit")
            return
        }
        var type = FileTypeManager.getInstance().getFileTypeByFileName(fileName)
        if (type is UnknownFileType) type = PlainTextFileType.INSTANCE
        val file = LightVirtualFile(fileName, type, markdown)
        file.isWritable = false
        OpenFileDescriptor(project, file).navigate(true)
    }

    fun action(project: Project?, fileName: String, markdown: String): NotificationAction =
        NotificationAction.createSimple("Show details") { open(project, fileName, markdown) }
}
