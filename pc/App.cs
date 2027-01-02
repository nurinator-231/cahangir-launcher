using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Threading;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Media.Imaging;
using WF = System.Windows.Forms;

namespace Cahangir {
    static class App {
        [STAThread] static int Main(string[] a) {
            if (a.Length > 0 && a[0].StartsWith("--")) return Checks.Run(a);
            bool first; using (var one = new Mutex(true, "Cahangir.Asistan", out first)) {
                var again = new EventWaitHandle(false, EventResetMode.AutoReset, "Cahangir.Asistan.Show");
                if (!first) { NativeMethods.AllowSetForegroundWindow(-1); again.Set(); return 0; }
                var app = new Application { ShutdownMode = ShutdownMode.OnExplicitShutdown };
                app.DispatcherUnhandledException += (s, e) => { e.Handled = true; };
                var bar = new Bar(); bar.Begin();
                ThreadPool.RegisterWaitForSingleObject(again, (s, late) => bar.Dispatcher.BeginInvoke(new Action(bar.Open)), null, -1, false); app.Run(); bar.End(); GC.KeepAlive(one); return 0;
            }
        }
    }

    static class NativeMethods {
        [DllImport("user32.dll")] public static extern bool RegisterHotKey(IntPtr h, int id, uint mod, uint key);
        [DllImport("user32.dll")] public static extern bool UnregisterHotKey(IntPtr h, int id);
        [DllImport("user32.dll")] public static extern bool AllowSetForegroundWindow(int process);
        [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
    }

    /// <summary>One line in the list. Do returns true when the bar may close.</summary>
    sealed class Line { public string Text, Note; public Func<bool> Do; public Func<bool> Send; }

    /// <summary>The approved bar: the C, "Buyurun, Nurəli", and what is typed. Lives in the tray, draws nothing while hidden.</summary>
    sealed class Bar : Window {
        static readonly Color Ground = Color.FromRgb(0x28, 0x17, 0x0A), Ink = Color.FromRgb(0xF6, 0xEF, 0xE6), Soft = Color.FromRgb(0xD9, 0xC9, 0xB8), Orange = Color.FromRgb(0xFF, 0x8A, 0x2A), Raised = Color.FromRgb(0x3F, 0x28, 0x17);
        static Brush B(Color c) { var b = new SolidColorBrush(c); b.Freeze(); return b; }
        static readonly FontFamily Light = new FontFamily(new Uri("pack://application:,,,/Cahangir;component/"), "./#Cahangir Sans Light"), Plain = new FontFamily(new Uri("pack://application:,,,/Cahangir;component/"), "./#Cahangir Sans Regular");

        readonly Stage stage = new Stage { Width = 100, Height = 98, Margin = new Thickness(12, 7, 4, 7) };
        readonly TextBox typed = new TextBox { Background = Brushes.Transparent, BorderThickness = new Thickness(0), FontFamily = Light, FontSize = 27, Foreground = B(Ink), CaretBrush = B(Orange), SelectionBrush = B(Orange), Padding = new Thickness(0), VerticalContentAlignment = VerticalAlignment.Center };
        readonly TextBlock hello = new TextBlock { FontFamily = Light, FontSize = 27, Foreground = B(Ink), IsHitTestVisible = false, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(2, 0, 0, 0) };
        readonly TextBlock note = new TextBlock { FontFamily = Plain, FontSize = 15, Foreground = B(Soft), Margin = new Thickness(2, 1, 24, 0), TextWrapping = TextWrapping.Wrap };
        readonly StackPanel list = new StackPanel { Margin = new Thickness(14, 0, 14, 14) };
        readonly Server server = new Server(() => pairing ?? key); static byte[] key, pairing;
        WF.NotifyIcon tray; HwndSource hook; List<Line> lines = new List<Line>(); int at; string hot = "Ctrl + Space"; bool help;

        public Bar() {
            WindowStyle = WindowStyle.None; AllowsTransparency = true; Background = Brushes.Transparent; ShowInTaskbar = false; Topmost = true; ResizeMode = ResizeMode.NoResize; SizeToContent = SizeToContent.Height; Width = 680; Title = "Cahangir"; UseLayoutRounding = true;
            var words = new StackPanel { VerticalAlignment = VerticalAlignment.Center };
            var top = new Grid(); top.Children.Add(hello); top.Children.Add(typed); words.Children.Add(top); words.Children.Add(note);
            var head = new DockPanel { MinHeight = 112, LastChildFill = true }; DockPanel.SetDock(stage, Dock.Left); head.Children.Add(stage); head.Children.Add(words);
            var all = new StackPanel(); all.Children.Add(head); all.Children.Add(list);
            Content = new Border { Background = B(Ground), CornerRadius = new CornerRadius(26), Margin = new Thickness(30, 24, 30, 40), Child = new Border { Child = all, ClipToBounds = true, Margin = new Thickness(8, 0, 0, 0) }, Effect = new System.Windows.Media.Effects.DropShadowEffect { BlurRadius = 30, ShadowDepth = 8, Opacity = .45, Direction = 270, Color = Color.FromRgb(0x10, 0x08, 0x02) } };
            typed.TextChanged += (s, e) => { hello.Visibility = typed.Text.Length == 0 ? Visibility.Visible : Visibility.Hidden; help = false; Look(); };
            PreviewKeyDown += Keys; Deactivated += (s, e) => { if (!picking) Away(); };
            Finder.Changed += () => Dispatcher.BeginInvoke(new Action(() => { if (IsVisible && typed.Text.Length > 0) Look(); }));
            server.Happened += s => Dispatcher.BeginInvoke(new Action(() => { if (IsVisible) note.Text = s; else tray.ShowBalloonTip(3000, "Cahangir", s, WF.ToolTipIcon.None); }));
            server.Joined += () => Dispatcher.BeginInvoke(new Action(() => { if (pairing != null) { key = pairing; pairing = null; Settings.Key = key; if (IsVisible) { typed.Text = ""; Say("Telefon qoşuldu", "İndi telefonda “fizika faylını kompüterdən gətir” deyə bilərsən."); } } }));
        }

        public void Begin() {
            key = Settings.Key;
            var h = new WindowInteropHelper(this).EnsureHandle(); hook = HwndSource.FromHwnd(h); hook.AddHook(Message);
            if (!NativeMethods.RegisterHotKey(h, 1, 0x4002, 0x20)) { hot = NativeMethods.RegisterHotKey(h, 1, 0x4003, 0x20) ? "Ctrl + Alt + Space" : "bu işarə"; }
            tray = new WF.NotifyIcon { Text = "Cahangir (" + hot + ")", Visible = true, Icon = new System.Drawing.Icon(Application.GetResourceStream(new Uri("pack://application:,,,/Cahangir;component/cahangir.ico")).Stream, WF.SystemInformation.SmallIconSize) };
            tray.MouseClick += (s, e) => { if (e.Button == WF.MouseButtons.Left) Open(); };
            var m = new WF.ContextMenuStrip(); m.Items.Add("Aç", null, (s, e) => Open()); m.Items.Add("Çıx", null, (s, e) => Application.Current.Shutdown()); tray.ContextMenuStrip = m;
            server.Start(); Open();
        }
        public void End() { tray.Visible = false; tray.Dispose(); NativeMethods.UnregisterHotKey(hook.Handle, 1); }

        IntPtr Message(IntPtr h, int m, IntPtr w, IntPtr l, ref bool done) { if (m == 0x0312) { if (IsVisible) Away(); else Open(); done = true; } return IntPtr.Zero; }

        public void Open() {
            Finder.Refresh(); typed.Text = ""; lines.Clear(); Fill(); Hello();
            var area = WF.Screen.FromPoint(WF.Cursor.Position).WorkingArea; var k = PresentationSource.FromVisual(this)?.CompositionTarget?.TransformFromDevice.M11 ?? hook.CompositionTarget.TransformFromDevice.M11;
            Left = area.Left * k + (area.Width * k - Width) / 2; Top = area.Top * k + area.Height * k * .26;
            Show(); Activate(); NativeMethods.SetForegroundWindow(hook.Handle); typed.Focus(); Keyboard.Focus(typed); Play();
        }
        void Hello() { hello.Text = "Buyurun, Nurəli"; note.Text = Settings.Home.StartsWith(Environment.GetFolderPath(Environment.SpecialFolder.Windows).Substring(0, 2), StringComparison.OrdinalIgnoreCase) ? "Mən indi C: diskindəyəm. Proqramı başqa diskə köçürüb oradan aç." : server.Problem != null ? "Telefonla əlaqə açılmadı, başqa proqram yeri tutub." : "App, fayl, sual: nə istəyirsən, yaz. Nə bacardığımı görmək üçün: ?"; }
        void Say(string title, string text) { hello.Text = title; hello.Visibility = Visibility.Visible; note.Text = text; lines.Clear(); Fill(); }
        void Away() { if (!IsVisible) return; CompositionTarget.Rendering -= Tick; Hide(); stage.Show(9); pairing = null; }

        // ---- the opening ----
        readonly Stopwatch clock = new Stopwatch(); int kind; TimeSpan last;
        void Play() { kind = 0; clock.Restart(); CompositionTarget.Rendering -= Tick; if (!SystemParameters.ClientAreaAnimation) { stage.Show(9); return; } CompositionTarget.Rendering += Tick;
            foreach (var x in new UIElement[] { hello, note }) x.BeginAnimation(OpacityProperty, new DoubleAnimation(0, 1, TimeSpan.FromMilliseconds(420)) { BeginTime = TimeSpan.FromMilliseconds(x == note ? 260 : 120) }); }
        void Tick(object o, EventArgs e) {
            var now = ((RenderingEventArgs)e).RenderingTime; if (now == last) return; last = now; double s = clock.Elapsed.TotalSeconds;
            if (kind == 0) { double t = Motion.From + s * 1.5; if (t >= Motion.End) { stage.Show(9); CompositionTarget.Rendering -= Tick; } else stage.Show(t); }
            else { double x = s / .5; if (x >= 1) { stage.Show(9); CompositionTarget.Rendering -= Tick; } else stage.Show(9, 0, Motion.Io(x) * .999); }
        }
        void Round() { kind = 1; clock.Restart(); CompositionTarget.Rendering -= Tick; CompositionTarget.Rendering += Tick; }

        // ---- what was typed ----
        static readonly string[] OpenWords = { "ac", "acsana", "acarsan", "baslat", "goster", "tap" };
        bool picking;

        void Look() {
            var q = typed.Text.Trim(); var f = Words.Fold(q); var w = f.Split(' ').ToList(); lines = new List<Line>(); at = 0;
            if (q.Length == 0) { Hello(); Fill(); return; }
            if (q == "?" || f == "komek" || f.StartsWith("ne ede bil") || f.StartsWith("ne bacar")) { Help(); return; }
            if (f.StartsWith("telefonu qos") || f.StartsWith("telefon qos") || f == "qos") { lines.Add(new Line { Text = key == null ? "Telefonu qoş" : "Yeni telefon qoş", Note = "kod göstər", Do = Pair }); Fill(); return; }
            if (f.StartsWith("qovluq")) { Folders(); return; }
            if (f == "cix" || f == "cixis") { lines.Add(new Line { Text = "Cahangiri bağla", Note = "", Do = () => { Application.Current.Shutdown(); return true; } }); Fill(); return; }
            if (Answers(q, f)) { Fill(); return; }
            bool send = w.Any(x => x == "telefona" || x == "telefonuma"); 
            if (send) w.RemoveAll(x => x == "telefona" || x == "telefonuma" || x == "gonder" || x == "at" || x == "yolla" || x == "kocur");
            else if (w.Count > 1 && OpenWords.Contains(w[w.Count - 1])) w.RemoveAt(w.Count - 1);
            foreach (var i in Finder.Find(string.Join(" ", w), 6, send)) {
                var item = i; Func<bool> go = () => { Outbox.Add(item.Path); typed.Text = ""; Round(); Say("Telefonu gözləyir", item.Name + ". Telefonda de: “kompüterdən gələnlər”."); return false; };
                lines.Add(new Line { Text = i.Name, Note = i.App ? "app" : i.Place, Do = send ? go : () => Start(item), Send = i.App ? null : go });
            }
            note.Text = lines.Count == 0 ? (Finder.Count == 0 ? "Fayllara baxıram" : "Belə ad tapmadım.") : key != null && !send && lines.Any(x => x.Send != null) ? "Enter açır, Ctrl + Enter telefona göndərir" : send && key == null ? "Əvvəl telefonu qoş: “telefonu qoş” yaz" : "Enter açır";
            Fill();
        }
        /// <summary>What needs no file: talk, sums, sound, weather. What is known is shown while it is typed; the net is asked only after Enter.</summary>
        bool Answers(string q, string f) {
            var o = Everyday.Order(f); string said;
            if (o != null) {
                bool big = o == "off" || o == "sleep";
                lines.Add(new Line { Text = new Dictionary<string, string> { { "next", "Növbəti mahnı" }, { "prev", "Əvvəlki mahnı" }, { "pause", "Musiqini dayandır, davam et" }, { "mute", "Səsi bağla, aç" }, { "louder", "Səsi artır" }, { "quieter", "Səsi azalt" }, { "lock", "Kompüteri kilidlə" }, { "sleep", "Kompüteri yatır" }, { "off", "Kompüteri söndür" }, { "stay", "Sönməni dayandır" } }[o], Note = "Enter", Do = () => { bool ok = Acts.Do(o, "", out said); if (ok && (o == "lock" || o == "sleep")) return true; typed.Text = ""; Say(said, ok && !big ? "" : ok ? "Açıq işlərini indi saxla." : ""); return false; } });
                note.Text = big ? "Enter basandan sonra olur" : "Enter"; return true;
            }
            var r = Everyday.Now(q, f, DateTime.Now);
            if (r != null) { lines.Add(new Line { Text = r.Title, Note = "Enter kopyalayır", Do = () => { Copy(r.Title); return true; } }); note.Text = r.Text; return true; }
            if (System.Text.RegularExpressions.Regex.IsMatch(q, "^\\s*\\d{1,3}\\s*(saniy|dəq|deq|saat)\\w*\\s+(sonra|sora)", System.Text.RegularExpressions.RegexOptions.IgnoreCase)) {
                lines.Add(new Line { Text = "Xatırlat: " + q, Note = "Enter", Do = () => { if (Everyday.Later(q, x => Dispatcher.BeginInvoke(new Action(() => Ring(x))), out said)) { typed.Text = ""; Round(); Say("Xatırladacağam", said + ". Cahangir açıq qalsın."); } return false; } });
                note.Text = "Vaxtı çatanda pəncərə özü açılacaq"; return true;
            }
            var w = f.Split(' '); var last = w[w.Length - 1];
            if (w.Length > 1 && (last == "axtar" || last == "axtarsana")) {
                var t = q.Substring(0, q.TrimEnd().LastIndexOf(' ')).Trim(); bool tube = w[0].StartsWith("yutub") || w[0].StartsWith("youtube"); t = System.Text.RegularExpressions.Regex.Replace(t, "^(youtube|yutub|google|internet|qugl)\\S*\\s+", "", System.Text.RegularExpressions.RegexOptions.IgnoreCase);
                lines.Add(new Line { Text = t, Note = tube ? "YouTube-da axtar" : "internetdə axtar", Do = () => { Acts.Web((tube ? "https://www.youtube.com/results?search_query=" : "https://www.google.com/search?q=") + Uri.EscapeDataString(t)); return true; } }); note.Text = "Enter brauzerdə açır"; return true;
            }
            var can = Everyday.Can(f); if (can == null) return false;
            lines.Add(new Line { Text = can, Note = "Enter", Do = () => { Ask(q); return false; } }); note.Text = "Enter basanda internetə baxıram"; return true;
        }
        void Ask(string q) {
            typed.Text = ""; Say("Baxıram", q); kind = 1; Round();
            ThreadPool.QueueUserWorkItem(_ => { var r = Everyday.Look(q); Dispatcher.BeginInvoke(new Action(() => { if (!IsVisible || typed.Text.Length > 0) return; hello.Text = r.Title; note.Text = r.Text; lines = new List<Line> { new Line { Text = "Kopyala", Note = "", Do = () => { Copy(r.Title + (r.Text.Length > 0 ? "\r\n" + r.Text : "")); return true; } } }; if (r.Link != null) lines.Insert(0, new Line { Text = "Davamını oxu", Note = "Vikipediya", Do = () => { Acts.Web(r.Link); return true; } }); at = 0; Fill(); })); });
        }
        static void Copy(string t) { try { Clipboard.SetDataObject(t, true); } catch (ExternalException) { } }
        void Ring(string x) { System.Media.SystemSounds.Exclamation.Play(); tray.ShowBalloonTip(8000, "Cahangir", x, WF.ToolTipIcon.None); if (!IsVisible) Open(); Say(x, "Vaxtı çatdı, " + DateTime.Now.ToString("HH:mm")); }

        bool Start(Item i) {
            try { Acts.Start(i); return true; }
            catch (Exception) { Say("Açılmadı", i.Name); return false; }
        }
        bool Pair() {
            var code = Settings.NewCode(); typed.Text = ""; Say(string.Join(" ", Enumerable.Range(0, 4).Select(i => code.Substring(i * 4, 4))), "Bu kodu telefonda yaz: Ayarlar, Kompüter. Pəncərə açıq qalsın, ikisi eyni Wi-Fi-da olsun. Windows soruşsa, şəxsi şəbəkəyə icazə ver.");
            ThreadPool.QueueUserWorkItem(_ => { var k = Settings.KeyOf(code); Dispatcher.BeginInvoke(new Action(() => pairing = k)); }); return false;
        }
        void Folders() {
            lines = Settings.Folders.Select(d => new Line { Text = d, Note = "çıxar", Do = () => { Settings.Folders = Settings.Folders.Where(x => x != d).ToList(); Finder.Refresh(true); Folders(); return false; } }).ToList();
            lines.Add(new Line { Text = "Qovluq əlavə et", Note = "", Do = () => { picking = true; try { using (var p = new WF.FolderBrowserDialog()) if (p.ShowDialog() == WF.DialogResult.OK) { Settings.Folders = Settings.Folders.Concat(new[] { p.SelectedPath }).Distinct().ToList(); Finder.Refresh(true); } } finally { picking = false; } Activate(); Folders(); return false; } });
            at = lines.Count - 1; note.Text = "Yalnız bu qovluqlarda fayl adlarına baxıram."; Fill();
        }
        void Help() {
            help = true; note.Text = "Belə yaza bilərsən. Bağlamaq: Esc. Açmaq: " + hot;
            lines = new[] { "chrome aç|app açır", "hava necədir|sabah da, başqa şəhər də", "100 dollar neçə manat|Mərkəzi Bank", "15*12+4|hesab", "10 dəqiqə sonra çay|xatırladır", "səsi azalt|musiqi, kilid də", "fotosintez nədir|Vikipediya", "arduino axtar|internetdə", "fizika|faylı tapır və açır", "fizika telefona göndər|telefon açanda götürür", "telefonu qoş|bir dəfə, kodla", "qovluqlar|harada axtardığım" }.Select(x => x.Split('|')).Select(x => new Line { Text = x[0], Note = x[1], Do = () => { typed.Text = x[0]; typed.CaretIndex = x[0].Length; return false; } }).ToList();
            at = 0; Fill();
        }

        void Fill() {
            list.Children.Clear();
            for (int n = 0; n < lines.Count; n++) {
                int i = n; var l = lines[n]; var g = new DockPanel { Margin = new Thickness(14, 9, 14, 9) };
                var r = new TextBlock { Text = l.Note ?? "", FontFamily = Plain, FontSize = 14, Foreground = B(Soft), VerticalAlignment = VerticalAlignment.Center, MaxWidth = 190, TextTrimming = TextTrimming.CharacterEllipsis, Margin = new Thickness(14, 0, 0, 0) }; DockPanel.SetDock(r, Dock.Right);
                g.Children.Add(r); g.Children.Add(new TextBlock { Text = l.Text, FontFamily = Plain, FontSize = 17, Foreground = B(Ink), TextTrimming = TextTrimming.CharacterEllipsis });
                var b = new Border { Child = g, CornerRadius = new CornerRadius(14), Background = n == at ? B(Raised) : Brushes.Transparent, Cursor = Cursors.Hand };
                b.MouseEnter += (s, e) => { at = i; Mark(); }; b.MouseLeftButtonUp += (s, e) => { at = i; Go(false); }; list.Children.Add(b);
            }
            list.Visibility = lines.Count == 0 ? Visibility.Collapsed : Visibility.Visible;
        }
        void Mark() { for (int n = 0; n < list.Children.Count; n++) ((Border)list.Children[n]).Background = n == at ? B(Raised) : Brushes.Transparent; }
        void Go(bool send) { if (at < 0 || at >= lines.Count) return; var l = lines[at]; if (send && (l.Send == null || key == null)) return; if ((send ? l.Send : l.Do)()) Away(); }
        void Keys(object s, KeyEventArgs e) {
            if (e.Key == Key.Escape) { if (typed.Text.Length > 0 || help) { help = false; typed.Text = ""; lines.Clear(); Fill(); Hello(); } else Away(); e.Handled = true; }
            else if (e.Key == Key.Down && lines.Count > 0) { at = (at + 1) % lines.Count; Mark(); e.Handled = true; }
            else if (e.Key == Key.Up && lines.Count > 0) { at = (at + lines.Count - 1) % lines.Count; Mark(); e.Handled = true; }
            else if (e.Key == Key.Enter) { Go((Keyboard.Modifiers & ModifierKeys.Control) != 0); e.Handled = true; }
        }

        // ---- pictures for the checks ----
        public void Picture(string path, double t, string type) {
            Left = -3000; Top = 0; Hello(); Show(); if (type != null) typed.Text = type; stage.Show(t); UpdateLayout();
            Dispatcher.Invoke(new Action(() => { }), System.Windows.Threading.DispatcherPriority.ApplicationIdle);
            var b = new RenderTargetBitmap((int)(ActualWidth * 2), (int)(ActualHeight * 2), 192, 192, PixelFormats.Pbgra32); b.Render((Visual)Content);
            var p = new PngBitmapEncoder(); p.Frames.Add(BitmapFrame.Create(b)); using (var f = File.Create(path)) p.Save(f); typed.Text = ""; Hide();
        }
        public void PairForPicture() { Pair(); }
    }

    /// <summary>Started only by the build machine.</summary>
    static class Checks {
        public static int Run(string[] a) {
            if (a[0] == "--serve") { // --serve <code> <folder>
                Settings.Folders = new List<string> { a[2] }; var k = Settings.KeyOf(a[1]); var s = new Server(() => k); s.Start(); if (a.Length > 3) Outbox.Add(a[3]); Thread.Sleep(int.Parse(Environment.GetEnvironmentVariable("SERVE_MS") ?? "60000")); return s.Problem == null ? 0 : 3;
            }
            if (a[0] == "--say") { // --say <out> <sentence>…: what each typed sentence becomes
                var o = new System.Text.StringBuilder(); foreach (var q in a.Skip(2)) { var f = Words.Fold(q); var n = Everyday.Now(q, f, DateTime.Now); var c = Everyday.Can(f); var d = Everyday.Order(f); var r = d != null ? new Reply { Title = "ORDER " + d } : n ?? (c != null ? Everyday.Look(q) : new Reply { Title = "-" }); o.AppendLine(q + "  ->  " + r.Title + " | " + r.Text); }
                string said; o.AppendLine("louder " + Acts.Do("louder", "", out said) + " " + said); o.AppendLine("open " + Acts.Do("open", "notepad", out said) + " " + said); o.AppendLine("later " + Everyday.Later("1 saniyə sonra çay", x => o.AppendLine("rang: " + x), out said) + " " + said); Thread.Sleep(2500); File.WriteAllText(a[1], o.ToString()); return 0;
            }
            if (a[0] == "--pictures") { // --pictures <dir> <folder>
                Settings.Folders = new List<string> { a[2] }; var app = new Application(); Finder.Refresh(true, true); var b = new Bar();
                int n = 0; foreach (var t in new[] { 1.7, 2.1, 2.5, 2.9, 9 }) b.Picture(Path.Combine(a[1], "open" + n++ + ".png"), t, null);
                b.Picture(Path.Combine(a[1], "files.png"), 9, "fizika"); b.Picture(Path.Combine(a[1], "app.png"), 9, "notepad aç"); b.Picture(Path.Combine(a[1], "help.png"), 9, "?"); b.Picture(Path.Combine(a[1], "send.png"), 9, "fizika telefona göndər"); b.Picture(Path.Combine(a[1], "sum.png"), 9, "15*12+4"); b.Picture(Path.Combine(a[1], "weather.png"), 9, "sabah hava necədir"); b.Picture(Path.Combine(a[1], "lock.png"), 9, "kompüteri söndür");
                var w = Stopwatch.StartNew(); var st = new Stage { Width = 104, Height = 102 }; st.Measure(new Size(104, 102)); st.Arrange(new Rect(0, 0, 104, 102)); for (int i = 0; i < 60; i++) { st.Show(1.5 + i * .03); var r = new RenderTargetBitmap(208, 204, 192, 192, PixelFormats.Pbgra32); st.UpdateLayout(); r.Render(st); }
                File.WriteAllText(Path.Combine(a[1], "pc.txt"), "files " + Finder.Count + ", 60 pictures of the C in " + w.ElapsedMilliseconds + " ms, memory " + Process.GetCurrentProcess().WorkingSet64 / 1048576 + " MB\r\n" + string.Join("\r\n", Finder.Find("notepad", 3, false).Select(x => x.Name + " " + x.App))); return 0;
            }
            return 2;
        }
    }
}
