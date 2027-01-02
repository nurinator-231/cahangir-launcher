using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Net;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Web.Script.Serialization;
using WF = System.Windows.Forms;

namespace Cahangir {
    /// <summary>What can be done on this computer by a word: typed here, or said to the phone that knows the code.</summary>
    static class Acts {
        [DllImport("user32.dll")] static extern void keybd_event(byte key, byte scan, uint flags, UIntPtr extra);
        [DllImport("user32.dll", SetLastError = true)] static extern bool LockWorkStation();
        static void Press(byte k, int times = 1) { for (int i = 0; i < times; i++) { keybd_event(k, 0, 1, UIntPtr.Zero); keybd_event(k, 0, 3, UIntPtr.Zero); } }
        static bool Run(string args) { try { using (var p = Process.Start(new ProcessStartInfo(Path.Combine(Environment.SystemDirectory, "shutdown.exe"), args) { UseShellExecute = false, CreateNoWindow = true })) { p.WaitForExit(4000); return p.HasExited && p.ExitCode == 0; } } catch (Exception) { return false; } }

        /// <summary>Does it and says it. False with the reason when it could not be done.</summary>
        public static bool Do(string what, string arg, out string said) {
            switch (what) {
                case "next": Press(0xB0); said = "Növbəti"; return true;
                case "prev": Press(0xB1); said = "Əvvəlki"; return true;
                case "pause": Press(0xB3); said = "Musiqi dayandı və ya davam etdi"; return true;
                case "mute": Press(0xAD); said = "Səs bağlandı və ya açıldı"; return true;
                case "louder": Press(0xAF, 5); said = "Səs artdı"; return true;
                case "quieter": Press(0xAE, 5); said = "Səs azaldı"; return true;
                case "lock": { bool ok = LockWorkStation(); said = ok ? "Kilidləndi" : "Windows kilidləməyə icazə vermədi."; return ok; }
                // Half a second later, so that the answer still reaches the phone.
                case "sleep": new Timer(_ => WF.Application.SetSuspendState(WF.PowerState.Suspend, false, false)).Change(700, Timeout.Infinite); said = "Yatır"; return true;
                case "off": { bool ok = Run("/s /t 30"); said = ok ? "30 saniyəyə sönür. Dayandırmaq üçün burada “söndürmə” yaz." : "Söndürmək alınmadı."; return ok; }
                case "stay": { bool ok = Run("/a"); said = ok ? "Sönmə dayandırıldı" : "Gözləyən sönmə yoxdur."; return ok; }
                case "open": {
                    Finder.Refresh(wait: Finder.Count == 0); var i = Finder.Find(arg, 6, false).FirstOrDefault(x => x.App);
                    if (i == null) { said = "“" + arg + "” adlı app tapmadım."; return false; }
                    try { Start(i); said = i.Name + " açıldı"; return true; } catch (Exception) { said = i.Name + " açılmadı."; return false; } }
                default: said = "?"; return false;
            }
        }
        public static void Start(Item i) { if (i.App) Process.Start(new ProcessStartInfo("explorer.exe", "\"shell:AppsFolder\\" + i.Path + "\"") { UseShellExecute = false }); else Process.Start(new ProcessStartInfo(i.Path) { UseShellExecute = true }); }
        public static void Web(string url) { Process.Start(new ProcessStartInfo(url) { UseShellExecute = true }); }
    }

    /// <summary>An answer: at once, or after looking on the net. What is looked up and where is said in the answer itself.</summary>
    sealed class Reply { public string Title, Text = ""; public string Link; }

    /// <summary>Small talk, time, sums, money, weather, Wikipedia: the same simple rules as on the phone, without a model.</summary>
    static class Everyday {
        static readonly CultureInfo Inv = CultureInfo.InvariantCulture;
        static readonly string[] Months = { "yanvar", "fevral", "mart", "aprel", "may", "iyun", "iyul", "avqust", "sentyabr", "oktyabr", "noyabr", "dekabr" }, Days = { "bazar", "bazar ertəsi", "çərşənbə axşamı", "çərşənbə", "cümə axşamı", "cümə", "şənbə" };
        static string Say(double v, int n = 2) { var s = Math.Round(v, n).ToString("#,0." + new string('#', n), new NumberFormatInfo { NumberGroupSeparator = " ", NumberDecimalSeparator = "," }); return s; }
        public static string Date(DateTime d) { return d.Day + " " + Months[d.Month - 1] + ", " + Days[(int)d.DayOfWeek]; }

        /// <summary>The order in the words, or null: "next", "mute", "lock"…</summary>
        public static string Order(string f) {
            var w = f.Split(' '); Func<string[], bool> any = x => w.Any(a => x.Any(a.StartsWith)); if (w.Length > 5) return null;
            bool pc = w.Any(x => x.StartsWith("komp") || x.StartsWith("noutbuk") || x == "ekrani" || x == "pc");
            if (any(new[] { "sondurme" }) || f == "dayandir sonmeni") return "stay";
            if (any(new[] { "kilidle" })) return "lock";
            if (pc && w.Any(x => x.StartsWith("sondur"))) return "off";
            if (pc && any(new[] { "yatir", "yuxu", "yatsin" })) return "sleep";
            if (w.Any(x => x == "ses" || x == "sesi" || x == "sesini")) { if (any(new[] { "artir", "qaldir", "ucalt", "coxalt" })) return "louder"; if (any(new[] { "azalt", "endir" })) return "quieter"; if (any(new[] { "bagla", "kes", "sustur", "sondur", "ac" })) return "mute"; }
            if (w.Any(x => x.StartsWith("mahni") || x.StartsWith("musiqi") || x.StartsWith("trek"))) { if (any(new[] { "novbeti", "sonraki", "kec", "deyis" })) return "next"; if (any(new[] { "evvelki" })) return "prev"; if (any(new[] { "dayandir", "saxla", "davam", "sondur", "pauza" })) return "pause"; }
            return null;
        }

        /// <summary>Known without looking anywhere; null when it is something else.</summary>
        public static Reply Now(string q, string f, DateTime now) {
            var w = f.Split(' '); var t = " " + f + " ";
            if (w.Length <= 6 && Regex.IsMatch(t, "^ (salam\\w*|sabahin xeyir|axsamin xeyir|hey|hello|privet) ")) return new Reply { Title = (now.Hour < 5 ? "Salam" : now.Hour < 12 ? "Sabahın xeyir" : now.Hour < 18 ? "Salam" : "Axşamın xeyir") + ", Nurəli!", Text = "Necəsən? App, fayl, hava, məzənnə, hesab: nə lazımdır, yaz. Uzun söhbət üçün telefondakı mən daha yaxşıyam." };
            if (w.Length <= 4 && (f.StartsWith("necesen") || f.StartsWith("ne var ne yox"))) return new Reply { Title = "Yaxşıyam, sağ ol", Text = "Sən necəsən?" };
            if (w.Length <= 5 && (t.Contains(" sag ol ") || f.StartsWith("sagol") || f.StartsWith("tesekkur"))) return new Reply { Title = "Dəyməz, Nurəli" };
            if (w.Length <= 4 && f.Contains("kimsen")) return new Reply { Title = "Mən Cahangirəm", Text = "Telefonundakı köməkçinin kompüter tərəfiyəm." };
            if (Regex.IsMatch(t, " saat (neced\\w*|necedi|neçədir) ")) return new Reply { Title = now.ToString("HH:mm"), Text = Date(now) };
            if (Regex.IsMatch(t, " (ayin necesi\\w*|bu gun (ayin )?nece\\w*|hansi gun\\w*|tarix nedir) ")) return new Reply { Title = Date(now) };
            var m = Regex.Match(q.ToLowerInvariant().Replace('İ', 'i'), "^\\s*(\\d+(?:[.,]\\d+)?)\\D{0,6}?\\s(\\d+(?:[.,]\\d+)?)\\s*(?:faizi|%-?i)");
            if (m.Success) return new Reply { Title = Say(N(m.Groups[1].Value) * N(m.Groups[2].Value) / 100), Text = m.Groups[1].Value + " × " + m.Groups[2].Value + "%" };
            var sum = Regex.Replace(Regex.Replace(f.Length > 0 ? q.ToLowerInvariant() : "", "\\b(neçədir|necedir|neçə edir|nece edir|hesabla)\\b|\\?|=", ""), "\\s*(vur|dəfə|x|×)\\s*", "*").Replace("üstəgəl", "+").Replace("böl", "/").Replace("çıx", "-").Replace("÷", "/").Trim();
            if (sum.Length > 2 && Regex.IsMatch(sum, "^[-+*/().,^\\d\\s]+$") && Regex.IsMatch(sum, "\\d\\s*[-+*/^]\\s*\\(*-?\\d")) { var v = new Sum(sum.Replace(" ", "").Replace(',', '.')).All(); if (v.HasValue) return new Reply { Title = Say(v.Value, 6), Text = sum }; }
            return null;
        }
        static double N(string s) { return double.Parse(s.Replace(',', '.'), Inv); }

        sealed class Sum {
            readonly string s; int i; public Sum(string t) { s = t; }
            public double? All() { try { var v = Add(); return i == s.Length && !double.IsNaN(v) && !double.IsInfinity(v) ? v : (double?)null; } catch (FormatException) { return null; } }
            bool Is(char c) { if (i < s.Length && s[i] == c) { i++; return true; } return false; }
            double Add() { var v = Mul(); while (true) if (Is('+')) v += Mul(); else if (Is('-')) v -= Mul(); else return v; }
            double Mul() { var v = Pow(); while (true) if (Is('*')) v *= Pow(); else if (Is('/')) v /= Pow(); else return v; }
            double Pow() { if (Is('-')) return -Pow(); var v = One(); return Is('^') ? Math.Pow(v, Pow()) : v; }
            double One() { if (Is('(')) { var v = Add(); if (!Is(')')) throw new FormatException(); return v; } int a = i; while (i < s.Length && (char.IsDigit(s[i]) || s[i] == '.')) i++; if (a == i) throw new FormatException(); return double.Parse(s.Substring(a, i - a), Inv); }
        }

        // ---- "10 dəqiqə sonra çay" ----
        static readonly List<Timer> Waiting = new List<Timer>();
        public static bool Later(string q, Action<string> ring, out string said) {
            var m = Regex.Match(q, "^\\s*(\\d{1,3})\\s*(saniyə|saniye|dəqiqə|deqiqe|dəq|deq|saat)\\w*\\s+(?:sonra|sora)\\s*(.*)$", RegexOptions.IgnoreCase); said = null; if (!m.Success) return false;
            var u = Words.Fold(m.Groups[2].Value); long ms = long.Parse(m.Groups[1].Value) * (u.StartsWith("san") ? 1000L : u.StartsWith("deq") ? 60000L : 3600000L); var text = Regex.Replace(m.Groups[3].Value, "\\b(xatırlat\\w*|yadıma sal\\w*|mənə|ki)\\b[, ]*", "").Trim(' ', ',', ':'); if (ms == 0 || ms > 86400000) return false;
            Timer t = null; t = new Timer(_ => { lock (Waiting) Waiting.Remove(t); t.Dispose(); ring(text.Length == 0 ? "Vaxt tamamdır" : text); }); lock (Waiting) Waiting.Add(t); t.Change(ms, Timeout.Infinite);
            said = DateTime.Now.AddMilliseconds(ms).ToString(u.StartsWith("san") ? "HH:mm:ss" : "HH:mm") + (text.Length == 0 ? "" : ": " + text); return true;
        }

        // ---- what is read on the net ----
        static readonly JavaScriptSerializer Json = new JavaScriptSerializer { MaxJsonLength = 1 << 22 };
        static string Get(string u) { var r = (HttpWebRequest)WebRequest.Create(u); r.UserAgent = "CahangirPC/1.0 (personal desktop app)"; r.Timeout = r.ReadWriteTimeout = 9000; r.AutomaticDecompression = DecompressionMethods.GZip; using (var a = r.GetResponse()) using (var s = new StreamReader(a.GetResponseStream(), Encoding.UTF8)) return s.ReadToEnd(); }
        static Dictionary<string, object> Obj(object o) { return (Dictionary<string, object>)o; }
        static int I(object o) { return (int)Math.Round(Convert.ToDouble(o, Inv)); }

        static readonly Dictionary<string, string> Money = new Dictionary<string, string> { { "dollar", "USD" }, { "dolar", "USD" }, { "avro", "EUR" }, { "yevro", "EUR" }, { "euro", "EUR" }, { "rubl", "RUB" }, { "lire", "TRY" }, { "lira", "TRY" }, { "funt", "GBP" }, { "lari", "GEL" }, { "tenge", "KZT" }, { "manat", "AZN" }, { "azn", "AZN" }, { "usd", "USD" }, { "eur", "EUR" } };
        static readonly Dictionary<string, string> Named = new Dictionary<string, string> { { "USD", "dollar" }, { "EUR", "avro" }, { "RUB", "rubl" }, { "TRY", "lirə" }, { "GBP", "funt" }, { "GEL", "lari" }, { "KZT", "tenge" }, { "AZN", "manat" } };
        static string Coin(string w) { foreach (var x in Money) if (w == x.Key || (w.StartsWith(x.Key) && w.Length - x.Key.Length <= 3)) return x.Value; return null; }

        static readonly Regex Asks = new Regex(" (nedir|nedi|kimdir|kimdi|kim olub|ne demekdir) $");
        /// <summary>Something that [Look] can answer, with the words for the line; null otherwise.</summary>
        public static string Can(string f) {
            var w = f.Split(' '); var t = " " + f + " ";
            if (w.Any(x => x.StartsWith("hava") && x.Length <= 6) && w.Length <= 6) return "Havaya bax";
            if (w.Select(Coin).Any(x => x != null) && (w.Any(x => x == "nece" || x.StartsWith("mezenne")) || w.Any(x => x.All(char.IsDigit)))) return "Məzənnəyə bax";
            if (Asks.IsMatch(t) && w.Length <= 8) return "Vikipediyaya bax";
            return null;
        }
        public static Reply Look(string q) {
            var f = Words.Fold(q); var can = Can(f);
            try { return can == "Havaya bax" ? Sky(q, f) : can == "Məzənnəyə bax" ? Rate(q, f) : Wiki(q); }
            catch (WebException) { return new Reply { Title = "İnternetə çatmadım", Text = "Bir az sonra yenə yoxla." }; }
            catch (Exception) { return new Reply { Title = "Tapmadım", Text = "Başqa cür yaz və ya “… axtar” de." }; }
        }

        static Reply Sky(string q, string f) {
            var words = Regex.Matches(q, "[\\w’'-]+").Cast<Match>().Select(x => x.Value).ToList(); int day = f.Contains("birisi") || f.Contains("birigun") ? 2 : f.Contains("sabah") ? 1 : 0;
            var skip = new HashSet<string> { "hava", "havasi", "havani", "nece", "necedir", "necedi", "olacaq", "bu", "gun", "sabah", "birisi", "birigun", "indi", "goster", "bax" };
            var city = string.Join(" ", words.Where(x => !skip.Contains(Words.Fold(x)))); if (city.Length > 0) city = Regex.Replace(city, "(nın|nin|nun|nün|ın|in|un|ün|da|də)$", ""); else city = Settings.Get("city") ?? "Bakı";
            var p = Obj(((object[])((System.Collections.ArrayList)Obj(Json.DeserializeObject2(Get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=az&format=json&name=" + Uri.EscapeDataString(city))))["results"]).ToArray())[0]);
            var o = Obj(Json.DeserializeObject2(Get(string.Format(Inv, "https://api.open-meteo.com/v1/forecast?latitude={0}&longitude={1}&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=auto&forecast_days=3", p["latitude"], p["longitude"]))));
            var n = Obj(o["current"]); var d = Obj(o["daily"]); Func<string, int> at = k => I(((System.Collections.ArrayList)d[k])[day]);
            var range = at("temperature_2m_min") + "…" + at("temperature_2m_max") + "°, yağış ehtimalı " + at("precipitation_probability_max") + "%.";
            return day == 0 ? new Reply { Title = I(n["temperature_2m"]) + "°, " + Name(I(n["weather_code"])), Text = p["name"] + ". Hiss olunan " + I(n["apparent_temperature"]) + "°, külək " + I(n["wind_speed_10m"]) + " km/saat. Gün ərzində " + range + " Open-Meteo" } : new Reply { Title = (day == 1 ? "Sabah " : "Birisi gün ") + Name(at("weather_code")), Text = p["name"] + ", " + range + " Open-Meteo" };
        }
        static string Name(int c) { return c == 0 ? "açıq" : c <= 2 ? "az buludlu" : c == 3 ? "buludlu" : c < 50 ? "dumanlı" : c < 60 ? "çiskin" : c == 61 || c == 80 ? "yüngül yağış" : c == 65 || c == 67 || c == 82 ? "güclü yağış" : c < 70 || c == 81 ? "yağış" : c < 80 || c == 85 || c == 86 ? "qar" : "tufan"; }

        static Reply Rate(string q, string f) {
            string xml = null, day = null; for (int i = 0; i < 5 && xml == null; i++) { var d = DateTime.Today.AddDays(-i); try { xml = Get("https://www.cbar.az/currencies/" + d.ToString("dd.MM.yyyy", Inv) + ".xml"); day = d.Day + " " + Months[d.Month - 1]; } catch (WebException) { if (i == 4) throw; } }
            var all = new Dictionary<string, double> { { "AZN", 1 } };
            foreach (Match m in Regex.Matches(xml, "<Valute Code=\"([A-Z]{3})\">\\s*<Nominal>([\\d.]+)[^<]*</Nominal>.*?<Value>([\\d.]+)</Value>", RegexOptions.Singleline)) all[m.Groups[1].Value] = N(m.Groups[3].Value) / N(m.Groups[2].Value);
            var coins = f.Split(' ').Select(Coin).Where(x => x != null).ToList(); var from = coins[0]; var to = coins.Count > 1 ? coins[1] : from == "AZN" ? "USD" : "AZN";
            var k = Regex.Match(q, "\\d+(?:[.,]\\d+)?"); double sum = k.Success ? N(k.Value) : 1, v = sum * all[from] / all[to];
            return new Reply { Title = Say(v, v < 1 ? 4 : 2) + " " + Named[to], Text = Say(sum) + " " + Named[from] + ". Mərkəzi Bank, " + day + ". Bankların alış-satışı fərqlənir." };
        }

        static Reply Wiki(string q) {
            var about = Regex.Replace(q.Trim(' ', '?', '.'), "\\s+(nədir|nədi|nedir|kimdir|kimdi|kim olub|nə deməkdir|ne demekdir)$", "", RegexOptions.IgnoreCase);
            var o = Obj(Json.DeserializeObject2(Get("https://az.wikipedia.org/w/api.php?action=query&format=json&generator=search&gsrlimit=4&prop=extracts&exintro=1&explaintext=1&exlimit=4&exchars=900&gsrsearch=" + Uri.EscapeDataString(about))));
            var ask = Words.Ask(about); var best = Obj(Obj(o["query"])["pages"]).Values.Select(Obj).Where(x => x.ContainsKey("extract") && Convert.ToString(x["extract"]).Length > 30).OrderByDescending(x => Words.Score(ask, Words.Fold(Convert.ToString(x["title"])))).ThenBy(x => I(x["index"])).FirstOrDefault();
            if (best == null || Words.Score(ask, Words.Fold(Convert.ToString(best["title"]))) == 0) return new Reply { Title = "Vikipediyada tapmadım", Text = "“" + about + "”. İnternetdə axtarmaq üçün sonuna “axtar” yaz." };
            var s = Regex.Replace(Convert.ToString(best["extract"]).Replace("\n", " "), "\\s*\\([^()]*\\)", ""); var parts = Regex.Split(s, "(?<=[a-zəıöüçşğ\\d»”]{2}[.!?])\\s+(?=[A-ZƏİÖÜÇŞĞ])"); var t = parts[0]; for (int i = 1; i < parts.Length && t.Length + parts[i].Length < 330; i++) t += " " + parts[i];
            return new Reply { Title = Convert.ToString(best["title"]), Text = t.Trim() + " Vikipediya", Link = "https://az.wikipedia.org/wiki/" + Uri.EscapeDataString(Convert.ToString(best["title"]).Replace(' ', '_')) };
        }
        static object DeserializeObject2(this JavaScriptSerializer j, string s) { return j.Deserialize<Dictionary<string, object>>(s); }
    }
}
