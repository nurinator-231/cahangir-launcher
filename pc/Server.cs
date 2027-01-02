using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;
using System.Threading;
using System.Web.Script.Serialization;

namespace Cahangir {
    /// <summary>The computer's end of the phone's core/Wire.kt: AES-256-CBC, then HMAC-SHA256 over counter, iv and body, with keys made for each connection.</summary>
    sealed class Wire : IDisposable {
        public const int Most = (1 << 20) + 64;
        sealed class Keys { public byte[] Enc, Mac; public long N; }
        readonly TcpClient tcp; readonly Stream s; readonly Keys send, take;
        static readonly RandomNumberGenerator Rnd = RandomNumberGenerator.Create();
        Wire(TcpClient t, Keys a, Keys b) { tcp = t; s = new BufferedStream(t.GetStream(), 1 << 16); send = a; take = b; }

        static void Full(Stream s, byte[] b) { int n = 0; while (n < b.Length) { int k = s.Read(b, n, b.Length - n); if (k <= 0) throw new EndOfStreamException(); n += k; } }
        static byte[] Sign(Keys k, byte[] iv, byte[] body) {
            var all = new byte[24 + body.Length]; long n = k.N++; for (int i = 0; i < 8; i++) all[i] = (byte)(n >> (56 - 8 * i));
            Buffer.BlockCopy(iv, 0, all, 8, 16); Buffer.BlockCopy(body, 0, all, 24, body.Length); using (var h = new HMACSHA256(k.Mac)) return h.ComputeHash(all);
        }
        static Aes Cipher(byte[] key, byte[] iv) { var a = Aes.Create(); a.KeySize = 256; a.Mode = CipherMode.CBC; a.Padding = PaddingMode.PKCS7; a.Key = key; a.IV = iv; return a; }

        public void Send(byte[] data, int count) {
            var iv = new byte[16]; Rnd.GetBytes(iv); byte[] body; using (var a = Cipher(send.Enc, iv)) using (var t = a.CreateEncryptor()) body = t.TransformFinalBlock(data, 0, count);
            var mac = Sign(send, iv, body); int n = body.Length;
            s.Write(new[] { (byte)(n >> 24), (byte)(n >> 16), (byte)(n >> 8), (byte)n }, 0, 4); s.Write(iv, 0, 16); s.Write(body, 0, n); s.Write(mac, 0, 32); s.Flush();
        }
        public void Send(string t) { var b = Encoding.UTF8.GetBytes(t); Send(b, b.Length); }
        public byte[] Take() {
            var l = new byte[4]; Full(s, l); int n = (l[0] << 24) | (l[1] << 16) | (l[2] << 8) | l[3]; if (n < 16 || n > Most) throw new IOException("bad length");
            var iv = new byte[16]; Full(s, iv); var body = new byte[n]; Full(s, body); var mac = new byte[32]; Full(s, mac);
            var want = Sign(take, iv, body); int d = 0; for (int i = 0; i < 32; i++) d |= want[i] ^ mac[i]; if (d != 0) throw new IOException("bad signature");
            using (var a = Cipher(take.Enc, iv)) using (var t = a.CreateDecryptor()) return t.TransformFinalBlock(body, 0, n);
        }
        public string TakeText() { return Encoding.UTF8.GetString(Take()); }
        public void Dispose() { try { tcp.Close(); } catch (Exception) { } }

        static byte[] Make(byte[] key, byte[] a, byte[] b, string what) { using (var h = new HMACSHA256(key)) return h.ComputeHash(a.Concat(b).Concat(Encoding.UTF8.GetBytes(what)).ToArray()); }
        static Keys KeysOf(byte[] key, byte[] a, byte[] b, string way) { return new Keys { Enc = Make(key, a, b, way + "-enc"), Mac = Make(key, a, b, way + "-mac") }; }

        /// <summary>Answers a caller; throws when it doesn't know the code.</summary>
        public static Wire Answer(TcpClient t, byte[] key) {
            t.NoDelay = true; t.ReceiveTimeout = 5000; t.SendTimeout = 30000; var s = t.GetStream();
            var hello = new byte[9]; Full(s, hello); if (Encoding.ASCII.GetString(hello) != "CAHANGIR1") throw new IOException("not ours");
            var a = new byte[16]; Full(s, a); var b = new byte[16]; Rnd.GetBytes(b); s.Write(b, 0, 16);
            var w = new Wire(t, KeysOf(key, a, b, "pc"), KeysOf(key, a, b, "phone"));
            if (w.TakeText() != "hello") throw new IOException("not ours"); w.Send("hello"); t.ReceiveTimeout = 30000; return w;
        }
    }

    /// <summary>Waits for the user's phone. Gives out only files that the search knows or that the user has sent, takes files into "Telefondan".</summary>
    sealed class Server {
        public const int Port = 22426;
        readonly Func<byte[]> key; TcpListener tcp; UdpClient udp;
        public event Action<string> Happened; public event Action Joined;
        static readonly JavaScriptSerializer Json = new JavaScriptSerializer { MaxJsonLength = 1 << 20 };
        public Server(Func<byte[]> key) { this.key = key; }
        public string Problem;

        public void Start() {
            try {
                tcp = new TcpListener(IPAddress.Any, Port); tcp.Start(8); var t = new Thread(Calls) { IsBackground = true }; t.Start();
                udp = new UdpClient(new IPEndPoint(IPAddress.Any, Port)); var u = new Thread(Around) { IsBackground = true }; u.Start();
            } catch (SocketException e) { Problem = e.Message; }
        }
        void Around() {
            while (true) try { var from = new IPEndPoint(IPAddress.Any, 0); var b = udp.Receive(ref from); if (key() != null && Encoding.ASCII.GetString(b) == "CAHANGIR1?") { var a = Encoding.ASCII.GetBytes("CAHANGIR1!"); udp.Send(a, a.Length, from); } } catch (SocketException) { Thread.Sleep(50); } catch (ObjectDisposedException) { return; }
        }
        int wrong; DateTime rest = DateTime.MinValue;
        void Calls() {
            while (true) {
                TcpClient c; try { c = tcp.AcceptTcpClient(); } catch (Exception) { return; }
                var k = key(); if (k == null || DateTime.UtcNow < rest) { c.Close(); continue; }
                new Thread(() => {
                    try { using (var w = Wire.Answer(c, k)) { wrong = 0; var j = Joined; if (j != null) j(); while (true) Do(w, Json.Deserialize<Dictionary<string, object>>(w.TakeText())); } }
                    catch (IOException e) { if (e.Message == "bad signature" && ++wrong >= 10) { wrong = 0; rest = DateTime.UtcNow.AddMinutes(1); } }
                    catch (Exception) { } finally { c.Close(); }
                }) { IsBackground = true }.Start();
            }
        }

        static string S(Dictionary<string, object> q, string k) { object v; return q.TryGetValue(k, out v) ? Convert.ToString(v) : ""; }
        static object Row(Item f, bool sure) { return new { id = f.Path, name = f.Name, size = f.Size, place = f.Place, sure }; }
        void Say(string s) { var h = Happened; if (h != null) h(s); }

        void Do(Wire w, Dictionary<string, object> q) {
            switch (S(q, "do")) {
                case "hello": w.Send(Json.Serialize(new { name = Environment.MachineName, ips = Ips(), outbox = Outbox.Count })); break;
                case "find": { Finder.Refresh(wait: Finder.Count == 0); bool sure; var r = Finder.ForPhone(S(q, "q"), out sure); w.Send(Json.Serialize(new { files = r.Select((f, i) => Row(f, sure && i == 0)) })); break; }
                case "outbox": w.Send(Json.Serialize(new { files = Outbox.All().Where(File.Exists).Select(p => { var f = new FileInfo(p); return Row(new Item { Path = p, Name = f.Name, Size = f.Length, Place = "" }, false); }) })); break;
                case "get": {
                    var p = S(q, "id"); bool sent = Outbox.Has(p);
                    if (!sent && !Finder.Known(p)) { w.Send(Json.Serialize(new { error = "Bu fayl verilmir." })); break; }
                    FileStream f; try { f = new FileStream(p, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete); } catch (Exception) { w.Send(Json.Serialize(new { error = "Fayl açılmadı." })); break; }
                    using (f) { long size = f.Length, left = size; w.Send(Json.Serialize(new { size })); var b = new byte[1 << 18]; while (left > 0) { int n = f.Read(b, 0, (int)Math.Min(b.Length, left)); if (n <= 0) break; w.Send(b, n); left -= n; } w.Send(b, 0); }
                    if (sent) Outbox.Remove(p); Say(Path.GetFileName(p) + " telefona getdi"); break; }
                case "put": {
                    var dir = Path.Combine(Settings.Home, "Telefondan"); var name = Clean(S(q, "name")); long size = Convert.ToInt64(q["size"]);
                    string path, part; FileStream f; try { Directory.CreateDirectory(dir); path = Free(dir, name); part = path + ".gelir"; f = new FileStream(part, FileMode.CreateNew); } catch (Exception) { w.Send("no"); break; }
                    try { using (f) { w.Send("ok"); while (true) { var b = w.Take(); if (b.Length == 0) break; f.Write(b, 0, b.Length); } if (size > 0 && f.Length != size) throw new IOException("short"); } File.Move(part, path); } catch (Exception) { try { File.Delete(part); } catch (Exception) { } throw; }
                    w.Send(Json.Serialize(new { place = path })); Say(Path.GetFileName(path) + " telefondan gəldi"); Finder.Refresh(true); break; }
                case "order": { string said; bool ok = Acts.Do(S(q, "what"), S(q, "arg"), out said); w.Send(ok ? Json.Serialize(new { ok = said }) : Json.Serialize(new { error = said })); if (ok && S(q, "what") == "off") Say(said); break; }
                default: w.Send("{\"error\":\"?\"}"); break;
            }
        }
        static string Clean(string n) { n = Path.GetFileName(n.Replace('/', '_').Replace('\\', '_')); foreach (var c in Path.GetInvalidFileNameChars()) n = n.Replace(c, '_'); n = n.Trim(' ', '.'); return n.Length == 0 ? "fayl" : n.Length > 120 ? n.Substring(n.Length - 120) : n; }
        static string Free(string dir, string n) { var p = Path.Combine(dir, n); for (int i = 2; File.Exists(p); i++) p = Path.Combine(dir, Path.GetFileNameWithoutExtension(n) + " (" + i + ")" + Path.GetExtension(n)); return p; }

        /// <summary>This computer's addresses, the home network's and Tailscale's.</summary>
        static List<string> Ips() { return NetworkInterface.GetAllNetworkInterfaces().Where(n => n.OperationalStatus == OperationalStatus.Up && n.NetworkInterfaceType != NetworkInterfaceType.Loopback).SelectMany(n => n.GetIPProperties().UnicastAddresses).Select(a => a.Address).Where(a => a.AddressFamily == AddressFamily.InterNetwork && !a.ToString().StartsWith("169.254")).Select(a => a.ToString()).Distinct().ToList(); }
    }

    /// <summary>Files the user has sent to the phone, until the phone takes them.</summary>
    static class Outbox {
        public static List<string> All() { return (Settings.Get("outbox") ?? "").Split('|').Where(x => x.Length > 0).ToList(); }
        public static int Count { get { return All().Count; } }
        public static bool Has(string p) { return All().Contains(p); }
        public static void Add(string p) { lock (typeof(Outbox)) { var a = All(); if (!a.Contains(p)) a.Add(p); Settings.Set("outbox", string.Join("|", a)); } }
        public static void Remove(string p) { lock (typeof(Outbox)) { var a = All(); a.Remove(p); Settings.Set("outbox", string.Join("|", a)); } }
    }
}
