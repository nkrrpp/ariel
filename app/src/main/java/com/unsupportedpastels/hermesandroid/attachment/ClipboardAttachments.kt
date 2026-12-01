package com.unsupportedpastels.hermesandroid.attachment

import android.content.Context
import android.net.Uri

/**
 * First image on the clipboard, if any.
 *
 * Text paste already works in the composer's text field; an image has no such
 * path, so the attachment menu reads the clipboard itself and hands the URI to the
 * same staging pipeline a picked file uses. Android only exposes the clipboard to
 * a focused app, and this runs from a tap.
 */
internal fun clipboardImageUri(context: Context): Uri? {
    val manager = context.getSystemService(android.content.ClipboardManager::class.java) ?: return null
    val clip = manager.primaryClip ?: return null
    for (index in 0 until clip.itemCount) {
        val uri = clip.getItemAt(index).uri ?: continue
        val mimeType = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        if (mimeType?.startsWith("image/") == true) return uri
    }
    return null
}
