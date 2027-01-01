using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Security.Cryptography;
using System.Text;

namespace Cahangir {
    /// <summary>Kept in one text file beside the program, wherever the user put it; nothing is written anywhere else.</summary>
    static class Settings {
        public static string Home = Path.GetDirectoryName(System.Reflection.Assembly.GetExecutingAssembly().Location);
        static string FilePath { get { return Path.Combine(Home, "cahangir.ini"); } }
        static Dictionary<string, string> all;
        static Dictionary<string, string> All { get {
            if (all == null) { all = new Dictionary<string, string>(); try { foreach (var l in File.ReadAllLines(FilePath)) { int i = l.IndexOf('='); if (i > 0) all[l.Substring(0, i)] = l.Substring(i + 1); } } catch (IOException) { } catch (UnauthorizedAccessException) { } }
            return all; } }
        public static string Get(string k) { string v; return All.TryGetValue(k, out v) ? v : null; }
        public static bool Set(string k, string v) {
            if (v == null) All.Remove(k); else All[k] = v;
            try { var tmp = FilePath + ".new"; File.WriteAllLines(tmp, All.Select(x => x.Key + "=" + x.Value)); if (File.Exists(FilePath)) File.Delete(FilePath); File.Move(tmp, FilePath); return true; } catch (Exception) { return false; }
        }

        public static List<string> Folders { get {
            var s = Get("folders");
            if (s != null) return s.Split('|').Where(x => x.Length > 0).ToList();
            return new[] { Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), Environment.GetFolderPath(Environment.SpecialFolder.MyDocuments), Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Downloads") }.Where(Directory.Exists).ToList();
        } set { Set("folders", string.Join("|", value)); } }

        /// <summary>The key shared with the phone, readable only by this Windows account.</summary>
        public static byte[] Key { get {
            var s = Get("key"); if (s == null) return null;
            try { return ProtectedData.Unprotect(Convert.FromBase64String(s), null, DataProtectionScope.CurrentUser); } catch (Exception) { return null; }
        } set { Set("key", value == null ? null : Convert.ToBase64String(ProtectedData.Protect(value, null, DataProtectionScope.CurrentUser))); } }

        const string Letters = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
        public static string NewCode() {
            var o = new StringBuilder(); var b = new byte[1];
            using (var r = RandomNumberGenerator.Create()) while (o.Length < 16) { r.GetBytes(b); if (b[0] < 248) o.Append(Letters[b[0] % 31]); }
            return o.ToString();
        }
        public static byte[] KeyOf(string code) { using (var k = new Rfc2898DeriveBytes(Encoding.UTF8.GetBytes(code), Encoding.UTF8.GetBytes("cahangir-pair-1"), 200000, HashAlgorithmName.SHA256)) return k.GetBytes(32); }
    }
}
