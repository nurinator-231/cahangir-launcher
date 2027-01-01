using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Threading;

namespace Cahangir {
    sealed class Item { public string Name, Folded, Path, Place; public bool App; public long Size; public DateTime At; }

    /// <summary>The names of apps and of the files in the chosen folders. Names only: no file is opened. Read when first asked and again when old.</summary>
    static class Finder {
        static volatile List<Item> files = new List<Item>(), apps = new List<Item>();
        static DateTime read = DateTime.MinValue; static int busy;
        static readonly HashSet<string> Skip = new HashSet<string>(StringComparer.OrdinalIgnoreCase) { "node_modules", ".git", "obj", "bin", "__pycache__", ".gradle", "$RECYCLE.BIN", "System Volume Information" };
        public static event Action Changed;

        public static void Refresh(bool now = false, bool wait = false) {
            if (!now && DateTime.UtcNow - read < TimeSpan.FromMinutes(2)) return;
            if (Interlocked.Exchange(ref busy, 1) == 1) return;
            var t = new Thread(() => { try { if (apps.Count == 0 || now) apps = Apps(); files = Files(); read = DateTime.UtcNow; } catch (Exception) { } finally { busy = 0; } var c = Changed; if (c != null) c(); }) { IsBackground = true, Priority = ThreadPriority.BelowNormal };
            t.SetApartmentState(ApartmentState.STA); t.Start(); if (wait) t.Join();
        }

        static List<Item> Files() {
            var o = new List<Item>(); var todo = new Queue<KeyValuePair<DirectoryInfo, int>>();
            foreach (var f in Settings.Folders.Concat(new[] { System.IO.Path.Combine(Settings.Home, "Telefondan") })) todo.Enqueue(new KeyValuePair<DirectoryInfo, int>(new DirectoryInfo(f), 0));
            var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            while (todo.Count > 0 && o.Count < 200000) {
                var d = todo.Dequeue(); if (!seen.Add(d.Key.FullName)) continue;
                try {
                    foreach (var e in d.Key.EnumerateFileSystemInfos()) {
                        if ((e.Attributes & (FileAttributes.Hidden | FileAttributes.System | FileAttributes.ReparsePoint)) != 0) continue;
                        var dir = e as DirectoryInfo;
                        if (dir != null) { if (d.Value < 12 && !Skip.Contains(e.Name)) todo.Enqueue(new KeyValuePair<DirectoryInfo, int>(dir, d.Value + 1)); }
                        else { var f = (FileInfo)e; o.Add(new Item { Name = f.Name, Folded = Words.Fold(f.Name), Path = f.FullName, Place = d.Key.Name, Size = f.Length, At = f.LastWriteTimeUtc }); }
                    }
                } catch (Exception) { /* a folder that can't be read is passed by */ }
            }
            return o;
        }

        static List<Item> Apps() {
            var o = new List<Item>();
            try {
                dynamic shell = Activator.CreateInstance(Type.GetTypeFromProgID("Shell.Application"));
                foreach (dynamic i in shell.NameSpace("shell:AppsFolder").Items()) { string n = i.Name; o.Add(new Item { App = true, Name = n, Folded = Words.Fold(n), Path = i.Path, Place = "app" }); }
            } catch (Exception) { }
            return o;
        }

        static readonly Dictionary<string, string> Sounds = new Dictionary<string, string> { { "xrom", "chrome" }, { "brauzer", "chrome" }, { "vord", "word" }, { "eksel", "excel" }, { "hesablayici", "calculator" }, { "kalkulyator", "calculator" }, { "ayarlar", "settings" }, { "parametrler", "settings" }, { "bloknot", "notepad" }, { "vatsap", "whatsapp" }, { "yutub", "youtube" } };
        static IEnumerable<KeyValuePair<Item, int>> Rank(IEnumerable<Item> from, string q) {
            var ask = Words.Ask(q); foreach (var w in ask) foreach (var s in w.ToList()) { string e; if (Sounds.TryGetValue(s, out e)) w.Add(e); }
            return from.Select(i => new KeyValuePair<Item, int>(i, Words.Score(ask, i.Folded))).Where(x => x.Value > 0);
        }
        public static List<Item> Find(string q, int most, bool onlyFiles) {
            var f = Rank(files, q).Select(x => new KeyValuePair<Item, double>(x.Key, x.Value + Math.Max(0, 60 - (DateTime.UtcNow - x.Key.At).TotalDays) / 2));
            if (!onlyFiles) f = f.Concat(Rank(apps, q).Select(x => new KeyValuePair<Item, double>(x.Key, x.Value + 150)));
            return f.OrderByDescending(x => x.Value).Take(most).Select(x => x.Key).ToList();
        }
        /// <summary>For the phone: the best files, and whether the first is clearly the one that was meant.</summary>
        public static List<Item> ForPhone(string q, out bool sure) {
            var r = Rank(files, q).OrderByDescending(x => x.Value).ThenByDescending(x => x.Key.At).Take(8).ToList();
            sure = r.Count == 1 || (r.Count > 1 && r[0].Value >= 1000 && r[1].Value < 1000);
            return r.Select(x => x.Key).ToList();
        }
        public static bool Known(string path) { return files.Any(f => string.Equals(f.Path, path, StringComparison.OrdinalIgnoreCase)); }
        public static int Count { get { return files.Count; } }
    }
}
