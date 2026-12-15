package com.yilai.stuff.core

import android.content.Context
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher

/**
 * Opens the system file picker, or says so when the phone has none.
 *
 * Some phones ship without DocumentsUI, so OpenDocument/CreateDocument has no handler.
 * launch() throws ActivityNotFoundException synchronously in that case, which ends the
 * whole process before the user sees anything. Returns false and shows a toast instead.
 */
fun <I> ActivityResultLauncher<I>.launchFilePicker(context: Context, input: I): Boolean {
    val started = runCatching { launch(input) }.isSuccess
    if (!started) {
        Toast.makeText(context, "No file picker on this phone", Toast.LENGTH_SHORT).show()
    }
    return started
}