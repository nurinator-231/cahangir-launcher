package com.cahangir.asistan

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract.CommonDataKinds.Phone as Book
import com.cahangir.asistan.core.People
import com.cahangir.asistan.core.Person
import com.cahangir.asistan.core.Way
import com.cahangir.asistan.core.Ways

/** Android's emulator, where the walk speaks and writes through pretend apps. */
val emulator get() = android.os.Build.HARDWARE == "ranchu" || android.os.Build.HARDWARE == "goldfish"

/** Everything asked of Android: apps, contacts, calls, WhatsApp, clock, torch. */
class Phone(private val c: Context) {
    fun can(permission: String) = c.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private val roles = c.getSystemService(RoleManager::class.java)
    val numberPossible get() = roles?.isRoleAvailable(RoleManager.ROLE_CALL_REDIRECTION) == true
    val numberOn get() = roles?.isRoleHeld(RoleManager.ROLE_CALL_REDIRECTION) == true
    fun askNumber(): Intent = roles.createRequestRoleIntent(RoleManager.ROLE_CALL_REDIRECTION)

    /** Every app with an icon: launch intent and visible name. */
    fun apps(): List<Pair<Intent, String>> {
        val pm = c.packageManager
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.ResolveInfoFlags.of(0))
            .filter { it.activityInfo.packageName != c.packageName }
            .map {
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(it.activityInfo.packageName, it.activityInfo.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED) to it.loadLabel(pm).toString()
            }
    }

    /** One number per contact: the one marked as default, then a mobile one, then the first. */
    fun contacts(): List<Person> {
        if (!can(Manifest.permission.READ_CONTACTS)) return emptyList()
        val best = LinkedHashMap<Long, Pair<Int, Person>>()
        c.contentResolver.query(Book.CONTENT_URI, arrayOf(Book.CONTACT_ID, Book.DISPLAY_NAME, Book.NUMBER, Book.TYPE, Book.IS_SUPER_PRIMARY), null, null, null)?.use { q ->
            while (q.moveToNext()) {
                val id = q.getLong(0); val name = q.getString(1) ?: continue; val number = q.getString(2) ?: continue
                val rank = if (q.getInt(4) != 0) 2 else if (q.getInt(3) == Book.TYPE_MOBILE) 1 else 0
                if ((best[id]?.first ?: -1) < rank) best[id] = rank to Person(id, name, number)
            }
        }
        return best.values.map { it.second }
    }

    val pick: Intent get() = Intent(Intent.ACTION_PICK, Book.CONTENT_URI)
    fun picked(uri: Uri): Person? = try {
        c.contentResolver.query(uri, arrayOf(Book.CONTACT_ID, Book.DISPLAY_NAME, Book.NUMBER), null, null, null)?.use { q ->
            if (q.moveToFirst() && q.getString(2) != null) Person(q.getLong(0), q.getString(1) ?: q.getString(2), q.getString(2)) else null
        }
    } catch (_: Exception) { null }

    fun call(number: String): Intent {
        val to = Uri.fromParts("tel", number, null)
        return Intent(if (can(Manifest.permission.CALL_PHONE)) Intent.ACTION_CALL else Intent.ACTION_DIAL, to).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun has(pkg: String) = try { c.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0)); true } catch (_: Exception) { false }
    val whatsApp: String? get() = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull(::has)
    fun chat(pkg: String, digits: String, text: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send").buildUpon().appendQueryParameter("phone", digits).appendQueryParameter("text", text).build())
            .setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** The installed app of this kind, if there is one. */
    fun pkg(w: Way): String? = w.packages.firstOrNull(::has)
    fun installed(): List<Way> = Ways.all.filter { it.packages.any(::has) || it.name == Ways.SMS || it.name == Ways.MAIL }

    /** In which of these apps [p] is known: they write it into the phone's own contacts themselves. With the row that opens the chat. */
    fun reach(p: Person): Map<Way, Uri> {
        if (!can(Manifest.permission.READ_CONTACTS)) return emptyMap()
        val out = LinkedHashMap<Way, Uri>()
        try {
            val id = if (p.id > 1) p.id else c.contentResolver.query(Uri.withAppendedPath(android.provider.ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(p.number)), arrayOf(android.provider.ContactsContract.PhoneLookup.CONTACT_ID), null, null, null)?.use { if (it.moveToFirst()) it.getLong(0) else null } ?: return out
            c.contentResolver.query(android.provider.ContactsContract.Data.CONTENT_URI, arrayOf("_id", "mimetype"), "contact_id=?", arrayOf("$id"), null)?.use { q -> while (q.moveToNext()) {
                val m = q.getString(1) ?: continue; val w = Ways.all.firstOrNull { it.row.isNotEmpty() && m.endsWith(it.row) } ?: continue
                if (pkg(w) != null) out.putIfAbsent(w, android.content.ContentUris.withAppendedId(android.provider.ContactsContract.Data.CONTENT_URI, q.getLong(0)))
            } }
        } catch (_: Exception) {}
        return out
    }
    private fun mail(p: Person): String? = try { c.contentResolver.query(android.provider.ContactsContract.CommonDataKinds.Email.CONTENT_URI, arrayOf(android.provider.ContactsContract.CommonDataKinds.Email.ADDRESS), "contact_id=?", arrayOf("${p.id}"), null)?.use { if (it.moveToFirst()) it.getString(0) else null } } catch (_: Exception) { null }

    /** How far the app lets us go by itself. */
    enum class Far { /** The words stand ready in the chat with that person. */ READY, /** The chat is open, the words are copied. */ COPIED, /** The app asks to whom, the words are in it. */ PICK }

    /** The way into [w] with [text] for [p]; null when there is none. */
    fun way(w: Way, p: Person, text: String): Pair<Intent, Far>? {
        fun view(u: String, pkg: String?) = Intent(Intent.ACTION_VIEW, Uri.parse(u)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        fun able(i: Intent) = c.packageManager.resolveActivity(i, PackageManager.ResolveInfoFlags.of(0)) != null
        val pkg = pkg(w); val digits = People.whatsApp(p.number)
        when (w.name) {
            Ways.WHATSAPP -> if (pkg != null && digits != null) return chat(pkg, digits, text) to Far.READY
            Ways.TELEGRAM -> if (pkg != null && digits != null) return view("tg://resolve?phone=$digits&text=" + Uri.encode(text), pkg) to Far.READY
            Ways.SMS -> return Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", p.number, null)).putExtra("sms_body", text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).takeIf(::able)?.let { it to Far.READY }
            Ways.MAIL -> return mail(p)?.let { Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(it) + "?body=" + Uri.encode(text))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }?.takeIf(::able)?.let { it to Far.READY }
        }
        if (pkg == null) return null
        reach(p)[w]?.let { u -> val i = Intent(Intent.ACTION_VIEW, u).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); if (able(i)) return i to Far.COPIED }
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (able(share)) return share to Far.PICK
        return c.packageManager.getLaunchIntentForPackage(pkg)?.let { it to Far.PICK }
    }

    /** A page in its own app where there is one, else in the browser. */
    fun page(a: com.cahangir.asistan.core.Account): Intent { val s = com.cahangir.asistan.core.Sites.of(a.site)
        val u = Uri.parse(if (s == null) "https://" + a.name else if (a.site == com.cahangir.asistan.core.Sites.YOUTUBE && a.name.startsWith("UC") && a.name.length == 24) "https://www.youtube.com/channel/" + a.name else s.page(a.name))
        val own = s?.packages?.firstOrNull(::has)?.let { Intent(Intent.ACTION_VIEW, u).setPackage(it).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return own?.takeIf { c.packageManager.resolveActivity(it, PackageManager.ResolveInfoFlags.of(0)) != null } ?: Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

    val gemini: Intent? get() = c.packageManager.getLaunchIntentForPackage("com.google.android.apps.bard")

    fun alarm(h: Int, m: Int): Intent = Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, h).putExtra(AlarmClock.EXTRA_MINUTES, m)
        .putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    fun timer(seconds: Int): Intent = Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, seconds)
        .putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun torch(on: Boolean): Boolean = try {
        val m = c.getSystemService(CameraManager::class.java)
        val id = m.cameraIdList.first { m.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        m.setTorchMode(id, on); true
    } catch (_: Exception) { false }
}
