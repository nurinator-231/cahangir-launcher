package com.cahangir.asistan

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import com.cahangir.asistan.Screen.Button
import com.cahangir.asistan.Screen.Row
import com.cahangir.asistan.core.Chat
import com.cahangir.asistan.core.Command
import com.cahangir.asistan.core.Motion
import com.cahangir.asistan.core.Private
import java.io.File

/** "Cahangirdən soruş": words marked in any app, or a picture shared from it. Read on the phone, sent nowhere. */
class Asked(private val a: MainActivity, private val d: Doing) {
    private val close get() = Button("Bağla") { d.mind.hush(); a.home(false) }

    private fun think(title: String, note: String) { d.show(title, note, close); a.animate(180_000.0, { x -> a.ui.stage.show(9.0, Motion.Live(orbit = (x * 90) % 1.0)) }) }
    private fun needs(back: Button) = d.show("Bunun üçün telefondakı AI lazımdır", "Bir dəfə yüklənir, sonra internetsiz işləyir.", back, Button("AI-ni yüklə", true) { d.mindScreen() })
    private fun answer(title: String, text: String, back: Button) { a.rest(); d.show(title, text, back, Button("Kopyala", true) { d.copy(text); a.ui.title.text = "Kopyalandı" }); d.used(); a.speak(text.take(600)) }

    fun words(t: String) {
        val text = t.trim().take(5000); val back = Button("Geri") { words(t) }; val short = text.take(220) + if (text.length > 220) "…" else ""
        if (text.isEmpty()) { a.home(false); return }
        fun ask(title: String, system: String, q: String) { if (!d.mind.ready) { needs(back); return }; think(title, short); val mine = a.turn
            d.mind.ask(q, system) { r -> if (mine == a.turn) { val x = r?.let(Chat::tidy).orEmpty(); if (x.isEmpty()) { a.rest(); d.show("Alınmadı", short, back) } else answer(title, x, back) } } }
        d.show("Bununla nə edim?", "“$short”", close, rows = listOfNotNull(
            if (text.length > 200) Row("Qısalt", "iki-üç cümlə") { ask("Qısası", "Verilən mətnin əsas fikrini Azərbaycan dilində iki-üç qısa cümlə ilə yaz. Mətndə olmayanı əlavə etmə.", text) } else null,
            Row("Azərbaycancaya çevir") { ask("Tərcüməsi", "You translate any text into simple, correct Azerbaijani (Latin script). Answer with the translation only.", text) },
            Row("İngiliscəyə çevir") { d.english(text) },
            Row("Səhvlərini düzəlt") { ask("Düzəldilmiş", "Verilən Azərbaycan mətnindəki yazı səhvlərini düzəlt. Mənasını və sözlərini dəyişmə. Yalnız düzəldilmiş mətni yaz.", text) },
            Row("Oxu", "səslə") { a.speak(text.take(3000), force = true) },
            if (text.length <= 300 && !Private.holds(text)) Row("Yadda saxla") { d.remember(text) } else null,
            Row("İnternetdə axtar") { d.search(text.take(200)) }))
    }

    fun picture(u: Uri) {
        val back = Button("Geri") { picture(u) }
        if (!d.mind.ready) { needs(close); return }
        fun look(title: String, q: String) { think(title, "Şəkil telefondan çıxmır."); val mine = a.turn
            Thread {
                val f = File(a.cacheDir, "look.jpg")
                val ok = try { val b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(java.nio.ByteBuffer.wrap(a.contentResolver.openInputStream(u)!!.use { it.readBytes() }))) { x, i, _ -> x.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; val k = maxOf(i.size.width, i.size.height) / 1280f; if (k > 1) x.setTargetSize((i.size.width / k).toInt().coerceAtLeast(1), (i.size.height / k).toInt().coerceAtLeast(1)) }; f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) } } catch (e: Exception) { android.util.Log.w("asistan", "picture $u: $e"); false }
                a.main.post { if (mine != a.turn) return@post; if (!ok) { a.rest(); d.show("Şəkli aça bilmədim", "", close); return@post }
                    d.mind.look(f.path, q) { r -> f.delete(); if (mine == a.turn) { val x = r?.let(Chat::tidy).orEmpty(); if (x.isEmpty()) { a.rest(); d.show("Baxa bilmədim", "Yaddaş çatmadı və ya şəkil açılmadı.", back) } else answer(title, x, back) } } }
            }.start() }
        d.show("Şəkillə nə edim?", "Baxmaq bir az vaxt aparır. Şəkil telefondan çıxmır.", close, rows = listOfNotNull(
            Row("Yazını köçür", "kopyalamaq üçün") { look("Şəkildəki yazı", "Şəkildəki yazını olduğu kimi köçür.") }, Row("Nə görürsən?") { look("Gördüyüm", "Bu şəkildə nə var? Azərbaycan dilində iki cümlə ilə de.") },
            if (Pc.saved(a) != null) Row("Kompüterə göndər") { Pc(a, d).put(u) } else null))
    }
}
