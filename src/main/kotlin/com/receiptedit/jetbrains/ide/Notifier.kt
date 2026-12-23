package com.receiptedit.jetbrains.ide

import com.intellij.ide.BrowserUtil
import com.intellij.notification.Notification
import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.ide.CopyPasteManager
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.Project
import com.receiptedit.jetbrains.ReceiptEditLinks
import com.receiptedit.jetbrains.api.ReceiptEditException
import com.receiptedit.jetbrains.settings.ReceiptEditConfigurable
import java.awt.datatransfer.StringSelection

/** Balloon notifications in the "ReceiptEdit" group (see plugin.xml). */
object Notifier {
    const val GROUP_ID = "ReceiptEdit"
    private val LOG = logger<Notifier>()

    fun info(project: Project?, content: String, vararg actions: NotificationAction): Notification =
        show(project, content, NotificationType.INFORMATION, actions)

    fun warning(project: Project?, content: String, vararg actions: NotificationAction): Notification =
        show(project, content, NotificationType.WARNING, actions)

    fun error(project: Project?, content: String, vararg actions: NotificationAction): Notification =
        show(project, content, NotificationType.ERROR, actions)

    /** Shows any failure from an API call. A missing or wrong key gets buttons to fix it. */
    fun failure(project: Project?, error: Throwable) {
        if (error !is ReceiptEditException) {
            LOG.warn("ReceiptEdit request failed", error)
            error(project, "Something went wrong: ${error.message ?: error.javaClass.simpleName}")
            return
        }
        when {
            error.code == "CANCELLED" -> Unit
            error.code == "KEY_REQUIRED" || error.status == 401 || error.status == 403 ->
                error(project, error.describe(), openSettings(), getKey())
            error.code == "INVALID_JSON" || error.code == "INVALID_INPUT" -> warning(project, error.describe())
            else -> error(project, error.describe())
        }
    }

    fun copy(label: String, value: String): NotificationAction = NotificationAction.createSimple(label) {
        CopyPasteManager.getInstance().setContents(StringSelection(value))
    }

    fun openSettings(): NotificationAction = NotificationAction.createSimpleExpiring("Add API key") {
        ShowSettingsUtil.getInstance().showSettingsDialog(null, ReceiptEditConfigurable::class.java)
    }

    fun getKey(): NotificationAction = NotificationAction.createSimple("Get a free key") {
        BrowserUtil.browse(ReceiptEditLinks.API_KEY)
    }

    private fun show(project: Project?, content: String, type: NotificationType, actions: Array<out NotificationAction>): Notification {
        val notification = NotificationGroupManager.getInstance()
            .getNotificationGroup(GROUP_ID)
            .createNotification("ReceiptEdit", escape(content), type)
        actions.forEach { notification.addAction(it) }
        notification.notify(project)
        return notification
    }

    /** Notification content is HTML; API messages are plain text. */
    private fun escape(text: String): String = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>")
}
