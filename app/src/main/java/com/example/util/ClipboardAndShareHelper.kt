package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.example.R
import com.example.ocr.PowerToysTextFormatter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ClipboardAndShareHelper {

    fun copyText(
        context: Context,
        text: String,
        showToast: Boolean = true,
        toastMessage: String = context.getString(R.string.toast_text_copied)
    ) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("LumaText Extracted", text))
        if (showToast) {
            Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
        }
    }

    fun copyWithoutLineBreaks(context: Context, text: String) {
        val flattened = PowerToysTextFormatter.flattenLineBreaks(text)
        copyText(
            context = context,
            text = flattened,
            showToast = true,
            toastMessage = context.getString(R.string.toast_text_copied_no_breaks)
        )
    }

    fun shareText(context: Context, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "Share extracted text").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun formatDateTime(timestampMillis: Long): String {
        val formatter = SimpleDateFormat("MMM dd, yyyy · HH:mm", Locale.getDefault())
        return formatter.format(Date(timestampMillis))
    }

    fun formatTimeOnly(timestampMillis: Long): String {
        val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
        return formatter.format(Date(timestampMillis))
    }

    fun formatDateOnly(timestampMillis: Long): String {
        val formatter = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
        return formatter.format(Date(timestampMillis))
    }
}
