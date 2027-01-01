using System;
using System.Collections.Generic;
using System.Linq;
using System.Text;

namespace Cahangir {
    /// <summary>Azerbaijani words brought to one form, as in the phone's core/Az.kt.</summary>
    static class Words {
        const string From = "əışçğöüâ", To = "eiscgoua";
        public static string Fold(string s) {
            var o = new StringBuilder();
            foreach (var c0 in s.Replace('İ', 'i').Replace('I', 'i').ToLowerInvariant()) {
                int i = From.IndexOf(c0); char c = i >= 0 ? To[i] : c0;
                if (char.IsLetterOrDigit(c)) o.Append(c); else if (char.IsWhiteSpace(c) || "_-.,()[]+&".IndexOf(c) >= 0) o.Append(' ');
            }
            return string.Join(" ", o.ToString().Split(new[] { ' ' }, StringSplitOptions.RemoveEmptyEntries));
        }
        static readonly string[] AfterC = { "a", "e", "i", "u", "in", "un", "dan", "den", "da", "de" }, AfterV = { "ya", "ye", "na", "ne", "ni", "nu", "yi", "yu", "nin", "nun", "dan", "den", "da", "de" };
        static bool Vowel(char c) { return "aeiou".IndexOf(c) >= 0; }
        public static HashSet<string> Stems(string w) {
            var o = new HashSet<string> { w };
            foreach (var e in AfterC) if (w.EndsWith(e) && w.Length - e.Length >= 2 && !Vowel(w[w.Length - e.Length - 1])) o.Add(w.Substring(0, w.Length - e.Length));
            foreach (var e in AfterV) if (w.EndsWith(e) && w.Length - e.Length >= 2 && Vowel(w[w.Length - e.Length - 1])) o.Add(w.Substring(0, w.Length - e.Length));
            return o;
        }
        static readonly HashSet<string> Skip = new HashSet<string> { "fayl", "fayli", "faylini", "app", "appi", "proqrami", "mene", "bir", "ve" };

        /// <summary>A question made ready: each word in all its forms.</summary>
        public static List<HashSet<string>> Ask(string q) { return Fold(q).Split(' ').Where(x => x.Length > 0 && !Skip.Contains(x)).Select(Stems).ToList(); }

        /// <summary>0: no. Otherwise higher is closer; 1000 and more: every word of the name was said.</summary>
        public static int Score(List<HashSet<string>> ask, string folded) {
            if (ask.Count == 0) return 0;
            var parts = folded.Split(' '); int s = 0, whole = 0;
            foreach (var w in ask) {
                int best = 0;
                foreach (var f in w) foreach (var p in parts) { if (p == f) best = Math.Max(best, 60); else if (f.Length >= 2 && p.StartsWith(f)) best = Math.Max(best, 30 + Math.Min(20, f.Length * 2)); else if (f.Length >= 4 && p.Contains(f)) best = Math.Max(best, 18); else if (f.Length >= 5 && p.Length >= 4 && f.StartsWith(p)) best = Math.Max(best, 20); }
                if (best == 0) return 0;
                if (best == 60) whole++; s += best;
            }
            return s * 10 / ask.Count - Math.Min(40, folded.Length / 3) + (whole == ask.Count && whole >= parts.Length ? 1000 : 0);
        }
    }
}
