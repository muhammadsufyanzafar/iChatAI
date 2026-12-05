package com.zafar.ichatai.utils

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

object SafeIntentHelper {

    fun openSecureUrl(
        context: Context,
        url: String,
        fallbackErrorMessage: String = "Unable to open link."
    ) {
        val trimmed = url.trim()
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull()
        if (uri == null || !uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrBlank()) {
            Toast.makeText(context, fallbackErrorMessage, Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, fallbackErrorMessage, Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(context, fallbackErrorMessage, Toast.LENGTH_SHORT).show()
        }
    }

    fun sendEmail(
        context: Context,
        recipient: String,
        subject: String,
        body: String,
        chooserTitle: String,
        fallbackErrorMessage: String = "No email app found."
    ) {
        try {
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:${Uri.encode(recipient)}")
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, body)
            }
            context.startActivity(Intent.createChooser(intent, chooserTitle))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, fallbackErrorMessage, Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(context, fallbackErrorMessage, Toast.LENGTH_SHORT).show()
        }
    }
}
