using System;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Imaging;

namespace Cahangir {
    /// <summary>The approved opening, the same numbers as the phone's core/Motion.kt: horizon, sunrise, the line closing into a C.</summary>
    static class Motion {
        public const double Half = 2.42, From = 1.44, End = 3.7;
        public struct Place { public double W, H, Cx, Cy, Big, Line; public double Tube { get { return Big * .145; } } }
        public struct Frame { public double Mx, My, A, K, Half, R, Dx, Dy, Dot, Land, Clip, Ink, Wave, Phase; }
        static double Cl(double x) { return Math.Min(1, Math.Max(0, x)); }
        static double Seg(double t, double a, double b) { return Cl((t - a) / (b - a)); }
        static double Mix(double a, double b, double t) { return a + (b - a) * t; }
        public static double Io(double t) { return t < .5 ? 4 * t * t * t : 1 - Math.Pow(-2 * t + 2, 3) / 2; }
        static double Out(double t) { return 1 - Math.Pow(1 - t, 3); }
        static double Spring(double t) { return t <= 0 ? 0 : t >= 1 ? 1 : 1 - Math.Exp(-6.5 * t) * Math.Cos(8.2 * t); }

        /// <param name="close">0..1 joins the ends</param><param name="orbit">0..1 sends the ball once round</param>
        public static Frame At(double t, Place p, double close = 0, double orbit = 0) {
            double grow = Out(Seg(t, 1.44, 1.86)), bend = Io(Seg(t, 1.95, 3.0)), turn = Io(Seg(t, 2.3, 3.2));
            double thick = Io(Seg(t, 2.0, 3.0)), rise = Out(Seg(t, 1.6, 2.35)), e = Io(Seg(t, 2.0, 3.15));
            double half = Mix(Mix(p.W * .18, p.W * .42, grow), p.Big * Half, bend), a = Mix(Math.PI / 2, 0, turn), k = Half * bend / half;
            double nx = Math.Cos(a), ny = -Math.Sin(a);
            double mx = Mix(p.Cx, p.Cx - nx * p.Big, e), my = Mix(p.Line, p.Cy - ny * p.Big, e);
            double dx = Mix(p.Cx, p.Cx + nx * p.Big, e), dy = Mix(p.Line + p.Tube * 1.3 - rise * p.Big * .62, p.Cy + ny * p.Big, e);
            double dot = t < 1.55 ? 0 : p.Tube * 1.16 * (1 + (t > 3.05 ? .05 * (1 - Spring(Seg(t, 3.05, 3.6))) : 0));
            if (t >= 3.2) { half = p.Big * (Half + (Math.PI - Half) * close); k = 1 / p.Big; }
            if (orbit > 0) { double q = Mix(1, .62, Out(Cl(orbit * 3)) * (1 - Io(Seg(orbit, .72, 1)))), g = orbit * Math.PI * 2; dx = p.Cx + Math.Cos(g) * p.Big * q; dy = p.Cy + Math.Sin(g) * p.Big * q; }
            if (close > 0) dot *= 1 - Cl(close * 5);
            return new Frame { Mx = mx, My = my, A = a, K = k, Half = half, R = Mix(.8, p.Tube, thick), Dx = dx, Dy = dy, Dot = dot, Land = Seg(t, 1.5, 1.85) * (1 - Seg(t, 1.95, 2.45)), Clip = p.Line, Ink = t >= 1.46 ? 1 : 0 };
        }
    }

    /// <summary>The C drawn by the processor, the same light as the phone's shader (StageView.kt). Draws only when asked.</summary>
    sealed class Stage : FrameworkElement {
        WriteableBitmap map; byte[] px; int w, h; double scale = 1;
        public double Time = 9, Close, Orbit;

        public void Show(double t, double close = 0, double orbit = 0) { Time = t; Close = close; Orbit = orbit; InvalidateVisual(); }

        protected override void OnRender(DrawingContext dc) {
            if (ActualWidth < 2) return;
            var src = PresentationSource.FromVisual(this); scale = src != null && src.CompositionTarget != null ? src.CompositionTarget.TransformToDevice.M11 : 2;
            int nw = (int)Math.Round(ActualWidth * scale), nh = (int)Math.Round(ActualHeight * scale);
            if (map == null || nw != w || nh != h) { w = nw; h = nh; map = new WriteableBitmap(w, h, 96, 96, PixelFormats.Bgr32, null); px = new byte[w * h * 4]; }
            var p = new Motion.Place { W = ActualWidth, H = ActualHeight, Cx = ActualWidth * .5, Cy = ActualHeight * .5, Big = ActualHeight * .315, Line = ActualHeight * .58 };
            Paint(Motion.At(Time, p, Close, Orbit));
            map.WritePixels(new Int32Rect(0, 0, w, h), px, w * 4, 0);
            dc.DrawImage(map, new Rect(0, 0, ActualWidth, ActualHeight));
        }

        struct V { public double X, Y, Z; public V(double x, double y, double z) { X = x; Y = y; Z = z; } }
        static double S(double a, double b, double x) { double t = Math.Min(1, Math.Max(0, (x - a) / (b - a))); return t * t * (3 - 2 * t); }
        static double Mx(double a, double b, double t) { return a + (b - a) * t; }
        static V Norm(V v) { double l = Math.Sqrt(v.X * v.X + v.Y * v.Y + v.Z * v.Z); return new V(v.X / l, v.Y / l, v.Z / l); }
        static readonly V L = Norm(new V(-.42, .72, .72));

        static V Lit(V n, V b, double gloss) {
            double dif = Math.Min(1, Math.Max(0, (n.X * L.X + n.Y * L.Y + n.Z * L.Z) * .62 + .38)), m = dif * dif * .55 + dif * .45;
            double back = Math.Max(-n.Y, 0) * Math.Pow(Math.Max(1 - n.Z, 0), 1.5);
            double x = b.X * Mx(.30, 1.06, m) + b.X * .30 * back, y = b.Y * Mx(.235, 1.06, m) + b.Y * .17 * back, z = b.Z * Mx(.19, 1.06, m) + b.Z * .09 * back;
            double dx = Math.Abs(2 * n.Z * n.X + .42) - .16, dy = Math.Abs(2 * n.Z * n.Y - .62) - .06;
            double d = Math.Sqrt(Math.Max(dx, 0) * Math.Max(dx, 0) + Math.Max(dy, 0) * Math.Max(dy, 0)) + Math.Min(Math.Max(dx, dy), 0), g = S(.24, -.24, d) * gloss;
            return new V(Mx(x, 1, g), Mx(y, .985, g), Mx(z, .96, g));
        }

        void Paint(Motion.Frame f) {
            double H = h / scale, e = .75, pxl = scale; e = .75 / pxl;
            double nx = Math.Cos(f.A), ny = Math.Sin(f.A), tx = -ny, ty = nx, mx = f.Mx, my = H - f.My, dx0 = f.Dx, dy0 = H - f.Dy, clip = H - f.Clip, r = f.R;
            Action<double, double, double[]> tube = (x0, y0, o) => {
                double vx = x0 - mx, vy = y0 - my, x = -(vx * tx + vy * ty), y = vx * nx + vy * ny, s, qx, qy;
                if (f.K < .00001) { s = Math.Min(f.Half, Math.Max(-f.Half, x)); qx = s; qy = 0; }
                else { double R = 1 / f.K; s = Math.Atan2(x, R - y); s = Math.Min(f.Half * f.K, Math.Max(-f.Half * f.K, s)); qx = R * Math.Sin(s); qy = R - R * Math.Cos(s); }
                o[0] = mx - tx * qx + nx * qy; o[1] = my - ty * qx + ny * qy; o[2] = Math.Sqrt((x - qx) * (x - qx) + (y - qy) * (y - qy));
            };
            Parallel.For(0, h, row => {
                var a = new double[3]; var b = new double[3]; double py = (h - row - .5) / pxl;
                for (int col = 0; col < w; col++) {
                    double x = (col + .5) / pxl; double cr = .15686, cg = .0902, cb = .03922;
                    tube(x, py, a);
                    if (f.Land > 0) { double l = f.Land * S(-e, e, clip - py); cr = Mx(cr, .243, l); cg = Mx(cg, .145, l); cb = Mx(cb, .075, l); }
                    double ox = r * .55, oy = -r * .95; tube(x - ox, py - oy, b);
                    double sh = 1 - .5 * f.Ink * S(r * 1.5, r * .25, b[2]) * (1 - f.Land); cr *= sh; cg *= sh; cb *= sh;
                    double vx = x - dx0, vy = py - dy0, dd = Math.Sqrt(vx * vx + vy * vy);
                    if (f.Dot > 0) {
                        double sx = vx - ox * .8, sy = vy - oy * .8, q = 1 - .42 * f.Ink * S(f.Dot * 1.35, f.Dot * .4, Math.Sqrt(sx * sx + sy * sy)) * (1 - f.Land); cr *= q; cg *= q; cb *= q;
                        double m = S(f.Dot + e, f.Dot - e, dd); if (f.Land > .02) m *= S(-e, e, py - clip);
                        if (m > 0) { var c = Lit(Norm(new V(vx / f.Dot, vy / f.Dot, Math.Sqrt(Math.Max(1 - dd * dd / (f.Dot * f.Dot), 0)) + .0001)), new V(1, .5, .14), .34); cr = Mx(cr, c.X, m); cg = Mx(cg, c.Y, m); cb = Mx(cb, c.Z, m); }
                    }
                    double ink = f.Ink * S(r + e, r - e, a[2]);
                    if (ink > 0) {
                        double hh = Math.Min(1, a[2] / r), gx = a[2] > .0001 ? (x - a[0]) / a[2] : 0, gy = a[2] > .0001 ? (py - a[1]) / a[2] : 0;
                        var n = Norm(new V(gx * hh, gy * hh, Math.Sqrt(1 - hh * hh) + .001)); var t = Lit(n, new V(.965, .935, .895), .9);
                        if (f.Dot > 0) { double kx = dx0 - x, ky = dy0 - py, kl = Math.Sqrt(kx * kx + ky * ky); var k = Norm(new V(kx, ky, f.Dot * .6)); double g = .75 * Math.Max(n.X * k.X + n.Y * k.Y + n.Z * k.Z, 0) * S(f.Dot * 3.4, f.Dot * .9, kl); t.X += g; t.Y += .42 * g; t.Z += .1 * g; }
                        double thick = S(1.5, 4.5, r); t = new V(Mx(.965, t.X, thick), Mx(.937, t.Y, thick), Mx(.902, t.Z, thick));
                        cr = Mx(cr, t.X, ink); cg = Mx(cg, t.Y, ink); cb = Mx(cb, t.Z, ink);
                    }
                    int i = (row * w + col) * 4; px[i] = B(cb); px[i + 1] = B(cg); px[i + 2] = B(cr);
                }
            });
        }
        static byte B(double v) { return (byte)Math.Min(255, Math.Max(0, v * 255 + .5)); }
    }
}
