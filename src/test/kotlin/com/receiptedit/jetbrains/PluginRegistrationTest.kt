package com.receiptedit.jetbrains

import com.intellij.notification.NotificationGroupManager
import com.intellij.openapi.actionSystem.ActionGroup
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.actionSystem.impl.SimpleDataContext
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.options.ex.ConfigurableExtensionPointUtil
import com.intellij.testFramework.TestActionEvent
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.receiptedit.jetbrains.actions.CalculateTotalsAction
import com.receiptedit.jetbrains.actions.InsertSampleInvoiceAction
import com.receiptedit.jetbrains.core.DocumentJson
import com.receiptedit.jetbrains.settings.ReceiptEditConfigurable

/** Loads the plugin in a headless IDE (2024.1) and checks what plugin.xml registers. */
class PluginRegistrationTest : BasePlatformTestCase() {
    private val actionIds = listOf(
        "ReceiptEdit.SalesTaxByZip",
        "ReceiptEdit.SalesTaxByState",
        "ReceiptEdit.CalculateTotals",
        "ReceiptEdit.CreateDocument",
        "ReceiptEdit.InsertSampleInvoice",
        "ReceiptEdit.InsertSampleReceipt",
        "ReceiptEdit.OpenReceiptMaker",
        "ReceiptEdit.OpenInvoiceGenerator",
        "ReceiptEdit.OpenApiDocs",
        "ReceiptEdit.Settings",
    )

    fun testActionsAreRegisteredInToolsAndEditorMenus() {
        val manager = ActionManager.getInstance()
        val group = manager.getAction("ReceiptEdit.Menu") as ActionGroup
        val children = (group as DefaultActionGroup).childActionsOrStubs.mapNotNull { manager.getId(it) }
        assertEquals(actionIds, children)
        for (id in actionIds) assertNotNull(id, manager.getAction(id))
        for (parent in listOf("ToolsMenu", "EditorPopupMenu")) {
            val parentGroup = manager.getAction(parent) as DefaultActionGroup
            assertTrue("ReceiptEdit menu in $parent", parentGroup.childActionsOrStubs.any { manager.getId(it) == "ReceiptEdit.Menu" })
        }
    }

    fun testNotificationGroupAndSettingsPage() {
        assertNotNull(NotificationGroupManager.getInstance().getNotificationGroup("ReceiptEdit"))
        val configurables = ConfigurableExtensionPointUtil.getConfigurables(project, true, false)
        val page = configurables.firstOrNull { (it as? Configurable)?.displayName == "ReceiptEdit" }
        assertNotNull("settings page registered", page)
        val settings = ReceiptEditConfigurable()
        assertNotNull(settings.createComponent())
        assertFalse(settings.isModified)
        settings.disposeUIResources()
    }

    fun testInsertSampleInvoiceIntoEmptyJsonFile() {
        myFixture.configureByText("invoice.json", "")
        myFixture.testAction(InsertSampleInvoiceAction())
        val text = myFixture.editor.document.text
        assertTrue(text.contains("\"seller\""))
        assertNotNull(DocumentJson.parse(text))
    }

    fun testTotalsActionOnlyForJson() {
        myFixture.configureByText("invoice.json", DocumentJson.sampleInvoice(java.time.LocalDate.now()))
        assertTrue(totalsPresentation().isEnabledAndVisible)

        myFixture.configureByText("notes.txt", "hello")
        val other = totalsPresentation()
        assertFalse(other.isEnabled)
    }

    private fun totalsPresentation(): com.intellij.openapi.actionSystem.Presentation {
        val action = CalculateTotalsAction()
        val context = SimpleDataContext.builder()
            .add(CommonDataKeys.PROJECT, project)
            .add(CommonDataKeys.EDITOR, myFixture.editor)
            .add(CommonDataKeys.VIRTUAL_FILE, myFixture.file.virtualFile)
            .build()
        val event = TestActionEvent.createTestEvent(action, context)
        action.update(event)
        return event.presentation
    }

    fun testVersionMatchesBuild() {
        val expected = System.getProperty("receiptedit.pluginVersion") ?: return
        assertEquals(expected, ReceiptEditLinks.PLUGIN_VERSION)
    }
}
