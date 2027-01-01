import com.cahangir.asistan.core.Wire
import java.io.File
import java.net.*

fun field(j: String, k: String) = Regex("\"$k\":(\"((?:[^\"\\\\]|\\\\.)*)\"|[^,}\\]]+)").find(j)?.let { m -> m.groupValues[2].ifEmpty { m.groupValues[1] }.trim('"') }.orEmpty()
var wrong = 0
fun expect(ok: Boolean, what: String) { println((if (ok) "ok    " else "WRONG ") + what); if (!ok) wrong++ }

/** args: code, folder served, file waiting in the outbox */
fun main(a: Array<String>) {
    val key = Wire.key(Wire.code(a[0].chunked(4).joinToString("-").lowercase())!!)
    fun call(k: ByteArray = key) = Wire.call("127.0.0.1", Wire.PORT, k, 4000)
    val w = (1..40).firstNotNullOfOrNull { try { call() } catch (e: Exception) { Thread.sleep(500); null } }!!
    w.send("{\"do\":\"hello\"}"); val h = w.takeText(); println(h); expect("\"ips\"" in h, "says who it is")
    w.send("{\"do\":\"find\",\"q\":\"Fizika\"}"); val f = w.takeText(); println(f); expect("fizika" in f.lowercase(), "finds the file")
    fun get(id: String): ByteArray? { w.send("{\"do\":\"get\",\"id\":\"$id\"}"); val r = w.takeText(); if ("error" in r) return null; val o = java.io.ByteArrayOutputStream(); while (true) { val b = w.take(); if (b.isEmpty()) break; o.write(b) }; return o.toByteArray() }
    val id = field(f, "id"); expect(get(id).contentEquals(File(id.replace("\\\\", "\\")).readBytes()), "the file arrives whole")
    expect(get("C:\\\\Windows\\\\win.ini") == null, "a file that was not offered is refused")
    w.send("{\"do\":\"outbox\"}"); val o = w.takeText(); println(o); expect(File(a[2]).name in o, "what was sent to the phone waits"); expect(get(field(o, "id")).contentEquals(File(a[2]).readBytes()), "and arrives"); w.send("{\"do\":\"outbox\"}"); expect("[]" in w.takeText(), "once")
    val data = ByteArray(3_000_000) { (it * 31).toByte() }
    w.send("{\"do\":\"put\",\"name\":\"..\\\\..\\\\şəkil ə.bin\",\"size\":${data.size}}"); expect(w.takeText() == "ok", "takes a file"); for (i in data.indices step 262144) w.send(data.copyOfRange(i, minOf(data.size, i + 262144))); w.send(ByteArray(0))
    val place = field(w.takeText(), "place").replace("\\\\", "\\").replace(Regex("\\\\u([0-9a-f]{4})")) { it.groupValues[1].toInt(16).toChar().toString() }; println(place); expect("Telefondan" in place && File(place).readBytes().contentEquals(data), "into its own folder, whole"); w.close()
    expect(try { call(Wire.key("AAAABBBBCCCCDDDD")).close(); false } catch (e: Exception) { true }, "another code is refused")
    DatagramSocket().use { s -> s.soTimeout = 3000; val q = "CAHANGIR1?".toByteArray(); s.send(DatagramPacket(q, q.size, InetAddress.getLoopbackAddress(), Wire.PORT)); val r = DatagramPacket(ByteArray(64), 64); s.receive(r); expect(String(r.data, 0, r.length) == "CAHANGIR1!", "answers when looked for") }
    println("$wrong wrong"); System.exit(if (wrong == 0) 0 else 1)
}
