package com.zafar.ichatai.ai

import android.net.Uri
import java.io.File

/** An attachment in the form the model receives it. */
sealed interface Attachment {
    data class Image(val dataUrl: String) : Attachment
    data class Pdf(val name: String, val dataUrl: String, val pages: Int) : Attachment
    data class Text(val name: String, val text: String) : Attachment

    /** Bytes counted against the server's limit; text travels as part of the message instead. */
    val uploadBytes: Long
        get() = when (this) {
            is Image -> dataUrl.length * 3L / 4
            is Pdf -> dataUrl.length * 3L / 4
            is Text -> 0
        }
}

enum class AttachmentKind { IMAGE, PDF, TEXT }

/** What may be sent right now, set on the server. */
data class AttachmentLimits(val images: Boolean, val files: Boolean, val maxBytes: Long)

/** Loads stored attachments. Implemented by AttachmentStore; faked in tests. */
interface AttachmentReader {
    val limits: AttachmentLimits

    /** Null when the attachment can no longer be read (e.g. a chat restored on another phone). */
    suspend fun read(uri: Uri): Attachment?

    /** Removes old copies that no message uses. */
    fun prune(inUse: Collection<Uri>)
}

/*
 * Attachments are stored as "<uuid>_<original name>.<jpg|pdf|txt>": the last extension is what the app stored,
 * so a text file that happens to be called "photo.jpg" can't be mistaken for an image.
 */
val Uri.attachmentKind: AttachmentKind
    get() = when {
        scheme != "file" -> AttachmentKind.IMAGE // older app versions stored links to pictures only
        path.orEmpty().endsWith(".pdf") -> AttachmentKind.PDF
        path.orEmpty().endsWith(".txt") -> AttachmentKind.TEXT
        else -> AttachmentKind.IMAGE
    }

val Uri.attachmentName: String
    get() = File(path.orEmpty()).name.substringAfter('_').substringBeforeLast('.')
