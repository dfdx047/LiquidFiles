package com.dfdx047.liquidfiles.data.backend.saf

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns

data class SafRoot(val id: String, val uri: String, val displayName: String)

/** Persistência das pastas montadas via SAF (SharedPreferences). */
object SafStore {

    private const val PREFS = "liquidfiles_saf"
    private const val KEY_ROOTS = "saf_roots"
    private const val SEP = "\u0001"

    fun roots(context: Context): List<SafRoot> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getStringSet(KEY_ROOTS, emptySet()) ?: emptySet()
        return raw.mapNotNull { entry ->
            val parts = entry.split(SEP)
            if (parts.size < 3) null
            else SafRoot(id = parts[0], uri = parts[1], displayName = parts[2])
        }.sortedBy { it.displayName }
    }

    fun add(context: Context, uri: Uri, displayName: String?) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getStringSet(KEY_ROOTS, emptySet())?.toMutableSet() ?: mutableSetOf()
        val id = uri.toString()
        val name = displayName?.ifBlank { null } ?: queryDisplayName(context, uri) ?: fallbackName(uri)
        raw.removeIf { it.startsWith(id + SEP) }
        raw.add(id + SEP + uri.toString() + SEP + name)
        prefs.edit().putStringSet(KEY_ROOTS, raw).apply()
    }

    fun remove(context: Context, id: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getStringSet(KEY_ROOTS, emptySet())?.toMutableSet() ?: return
        raw.removeIf { it.startsWith(id + SEP) }
        prefs.edit().putStringSet(KEY_ROOTS, raw).apply()
    }

    fun find(context: Context, id: String): SafRoot? = roots(context).firstOrNull { it.id == id }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        }
    }.getOrNull()

    private fun fallbackName(uri: Uri): String =
        uri.lastPathSegment?.substringAfterLast('/') ?: "Pasta SAF"
}