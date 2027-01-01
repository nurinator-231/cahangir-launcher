package com.cahangir.asistan

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.cahangir.asistan.Screen.Button
import com.cahangir.asistan.Screen.Row
import com.cahangir.asistan.core.Az

/**
 * Presses WhatsApp's send button for a message the user has just approved. Off until the user allows it twice: here, and once
 * from a computer or Termux. The accessibility service exists only for those seconds: it is switched on for one message and off
 * again right after it, after 15 s in any case, by an alarm if the app is gone, and after every restart. Banking apps that
 * refuse accessibility services therefore find none.
 */
class Sender(private val c: Context) {
    private val can get() = c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
    val on get() = Memory(c).selfSend && can

    /** [launch]: opened by the service itself, when nothing of ours is on the screen. */
    class Job(val app: String, val name: String, val digits: String, val text: String, val until: Long, val launch: Intent?, val failed: () -> Unit)

    fun expect(app: String, name: String, digits: String, text: String, launch: Intent? = null, failed: () -> Unit = {}) {
        job = Job(app, name, digits, text, SystemClock.elapsedRealtime() + 15_000, launch, failed)
        // First the way off, then on.
        c.getSystemService(AlarmManager::class.java).let { am -> try { am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 25_000, off(c, true)!!) } catch (_: Exception) {} }
        val r = c.contentResolver; val all = services(c)
        if (me(c) !in all) Settings.Secure.putString(r, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, (all + me(c)).joinToString(":"))
        Settings.Secure.putInt(r, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
    }

    fun screen(show: (String, String, Array<out Button>, List<Row>) -> Unit, back: Button) {
        val m = Memory(c)
        val risk = "WhatsApp-ın qaydaları avtomatik mesajı qadağan edir, ona görə hesabın məhdudlaşması riski var, az olsa da. Yalnız sənin dediyin mesaj gedir: ad və mətn ekranda eyni deyilsə, göndərmirəm. " +
            "Köməkçi xidmət yalnız o bir neçə saniyə yanır, sonra sönür. O anda Birbank açıq olsa, etiraz edə bilər."
        if (!can) show("WhatsApp mesajı özü getsin", "$risk\n\nBir dəfə Termux-da bu əmr lazımdır.", arrayOf(back, Button("Əmri kopyala", true) {
            c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("əmr", "adb shell pm grant ${c.packageName} ${Manifest.permission.WRITE_SECURE_SETTINGS}"))
        }), emptyList())
        else show("WhatsApp mesajı özü getsin", risk, arrayOf(back, Button(if (m.selfSend) "Söndür" else "Yandır", true) { m.selfSend = !m.selfSend; off(c); screen(show, back) }), emptyList())
    }

    companion object {
        @Volatile var job: Job? = null
        private fun me(c: Context) = ComponentName(c, SenderService::class.java).flattenToString()
        private fun services(c: Context) = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().split(':').filter { it.isNotBlank() }

        private fun off(c: Context, make: Boolean) = PendingIntent.getBroadcast(c, 0, Intent(c, Bell::class.java).setAction(Bell.OFF), PendingIntent.FLAG_IMMUTABLE or if (make) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE)

        /** Takes our service off the list and leaves the others as they are. */
        fun off(c: Context) {
            if (c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED) return
            val all = services(c); val mine = ComponentName(c, SenderService::class.java)
            val rest = all.filter { ComponentName.unflattenFromString(it) != mine }
            if (rest.size == all.size) return
            Settings.Secure.putString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, rest.joinToString(":"))
            if (rest.isEmpty()) Settings.Secure.putInt(c.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
        }
    }
}

class SenderService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private val late = Runnable { end(Sender.job) }

    override fun onServiceConnected() {
        val j = Sender.job
        if (j == null) { end(null); return }
        main.postDelayed(late, (j.until - SystemClock.elapsedRealtime()).coerceAtLeast(0))
        j.launch?.let { try { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {} }
        look()
    }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) = look()
    override fun onInterrupt() {}

    /** Presses only when WhatsApp shows this very person and this very text, and never twice: the job is gone before the press. */
    private fun look() {
        val j = Sender.job ?: return
        if (SystemClock.elapsedRealtime() > j.until) { end(j); return }
        val root = rootInActiveWindow ?: return
        if (root.packageName != j.app) return
        fun one(id: String): AccessibilityNodeInfo? = root.findAccessibilityNodeInfosByViewId("${j.app}:id/$id").singleOrNull()
        val text = one("entry")?.text?.toString() ?: return
        val who = one("conversation_contact_name")?.text?.toString() ?: return
        val same = Az.fold(who) == Az.fold(j.name) || who.filter(Char::isDigit).let { it.length >= 9 && j.digits.endsWith(it.takeLast(9)) }
        if (text.trim() != j.text.trim() || !same) return
        val send = one("send")?.takeIf { it.isEnabled && it.isClickable } ?: return
        Sender.job = null
        val pressed = send.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        main.removeCallbacks(late)
        if (!pressed) j.failed()
        main.postDelayed({ end(null) }, 400)
    }

    private fun end(j: Sender.Job?) {
        main.removeCallbacks(late)
        if (j != null && Sender.job === j) { Sender.job = null; j.failed() }
        Sender.off(this); try { disableSelf() } catch (_: Exception) {}
    }
}
