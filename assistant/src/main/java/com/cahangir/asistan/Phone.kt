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
import com.cahangir.asistan.core.Person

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
