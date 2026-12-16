package com.cahangir.launcher.data.search

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A contact found by search: tapping opens it in the Contacts app. */
data class ContactHit(val name: String, val uri: Uri, val photo: Uri?)

/** Contacts by name, read on demand while the user types (only with the contacts permission the user granted). */
object ContactsSearch {
    fun allowed(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    suspend fun find(context: Context, query: String, limit: Int = 3): List<ContactHit> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 2 || !allowed(context)) return@withContext emptyList()
        val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_FILTER_URI, Uri.encode(q))
        val projection = arrayOf(
            ContactsContract.Contacts._ID,
            ContactsContract.Contacts.LOOKUP_KEY,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            ContactsContract.Contacts.PHOTO_THUMBNAIL_URI,
        )
        runCatching {
            context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
                val out = ArrayList<ContactHit>(limit)
                while (c.moveToNext() && out.size < limit) {
                    val name = c.getString(2) ?: continue
                    val lookup = ContactsContract.Contacts.getLookupUri(c.getLong(0), c.getString(1) ?: continue) ?: continue
                    out += ContactHit(name, lookup, c.getString(3)?.let(Uri::parse))
                }
                out
            }.orEmpty()
        }.getOrDefault(emptyList())
    }
}
