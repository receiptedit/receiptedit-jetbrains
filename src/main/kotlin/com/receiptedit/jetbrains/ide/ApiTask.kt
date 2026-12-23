package com.receiptedit.jetbrains.ide

import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.receiptedit.jetbrains.api.ReceiptEditClient

/** Runs one API call in a cancelable background task and hands the result to the UI thread. */
object ApiTask {
    fun <T : Any> run(
        project: Project?,
        title: String,
        apiKey: String? = null,
        call: (ReceiptEditClient) -> T,
        onSuccess: (T) -> Unit,
    ) {
        object : Task.Backgroundable(project, title, true) {
            private var result: T? = null

            override fun run(indicator: ProgressIndicator) {
                indicator.isIndeterminate = true
                val client = ReceiptEditClient(apiKey = apiKey, checkCanceled = { indicator.checkCanceled() })
                result = call(client)
            }

            override fun onSuccess() {
                result?.let(onSuccess)
            }

            override fun onThrowable(error: Throwable) {
                Notifier.failure(project, error)
            }
        }.queue()
    }
}
