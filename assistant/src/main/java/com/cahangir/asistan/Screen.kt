package com.cahangir.asistan

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.cahangir.asistan.core.Motion
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The one screen: the C, the words under it, rows to choose from, buttons and the line to type in. Lays itself out for tall, short and wide windows. */
class Screen(context: Context) : ViewGroup(context) {
    private val dp = resources.displayMetrics.density
    private fun px(v: Number) = (v.toFloat() * dp).roundToInt()
    private val face = resources.getFont(R.font.albert_sans)

    val stage = StageView(context)
    val touch = View(context).apply { contentDescription = "Danış"; isClickable = true; isFocusable = true }
    val big = label(38f, 300); val small = label(15f, 400, StageView.SOFT)
    private val center = column(Gravity.CENTER_HORIZONTAL).apply { addView(big); addView(small) }
    val title = label(37f, 300).apply { setLineSpacing(0f, .95f); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
    val sub = label(17f, 400, StageView.SOFT).apply { setPadding(0, px(10), 0, 0); movementMethod = android.text.method.ScrollingMovementMethod(); isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(px(28)) }
    private val say = column(Gravity.CENTER_HORIZONTAL).apply { addView(title); addView(sub) }
    private val rows = column(Gravity.NO_GRAVITY)
    private val list = ScrollView(context).apply { addView(rows); isVerticalScrollBarEnabled = false; isFillViewport = false }
    private val buttons = LinearLayout(context).apply { gravity = Gravity.CENTER }
    val typed = EditText(context).apply {
        typeface = face; textSize = 17f; setTextColor(StageView.INK); setHintTextColor(StageView.SOFT); hint = "Yaz"
        background = round(StageView.RAISED, 26f); setPadding(px(20), 0, px(20), 0); minHeight = px(52); isSingleLine = true
        // No corrections by the keyboard: it turned "qoş" and names into other words.
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS; imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_FULLSCREEN
    }
    val more = label(17f, 500).apply { text = "Ayarlar"; background = press(round(StageView.RAISED, 26f)); setPadding(px(20), 0, px(20), 0); minHeight = px(52); gravity = Gravity.CENTER; isClickable = true; isFocusable = true }
    private val line = LinearLayout(context).apply {
        addView(typed, LinearLayout.LayoutParams(0, px(52), 1f)); addView(more, LinearLayout.LayoutParams(-2, px(52)).apply { leftMargin = px(8) })
    }
    private val foot = column(Gravity.NO_GRAVITY).apply { addView(buttons); addView(line) }

    var insetTop = 0; var insetBottom = 0; var insetSide = 0
    private var place = Motion.Place(1.0, 1.0, 1.0, 1.0, 1.0, 1.0)

    init {
        setBackgroundColor(StageView.GROUND)
        // When the keyboard goes, the focus rests here and not on the C, where Android would draw a grey square over it.
        isFocusableInTouchMode = true; defaultFocusHighlightEnabled = false; touch.defaultFocusHighlightEnabled = false
        for (v in listOf(stage, touch, center, say, list, foot)) addView(v)
    }

    private fun label(size: Float, weight: Int, color: Int = StageView.INK) = TextView(context).apply {
        typeface = face; fontVariationSettings = "'wght' $weight"; textSize = size; setTextColor(color); gravity = Gravity.CENTER; includeFontPadding = false
    }
    private fun column(g: Int) = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = g }
    private fun round(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radius * dp }
    private fun press(d: GradientDrawable?) = RippleDrawable(ColorStateList.valueOf(0x33F6EFE6), d, round(-1, 26f))

    /** [main] marks the button that goes on. */
    class Button(val text: String, val main: Boolean = false, val tap: () -> Unit)
    class Row(val text: String, val note: String = "", val tap: () -> Unit)

    fun buttons(vararg all: Button) {
        buttons.removeAllViews()
        for (b in all) buttons.addView(label(17f, 500, if (b.main) StageView.GROUND else StageView.INK).apply {
            text = b.text; background = press(round(if (b.main) StageView.ORANGE else StageView.RAISED, 27f)); setPadding(px(24), 0, px(24), 0)
            isClickable = true; isFocusable = true; setOnClickListener { b.tap() }
        }, LinearLayout.LayoutParams(-2, px(54)).apply { leftMargin = px(5); rightMargin = px(5) })
        buttons.visibility = if (all.isEmpty()) GONE else VISIBLE
        line.visibility = if (all.isEmpty()) VISIBLE else GONE
    }

    /** The typing line as a search box ([other] is the word on the button beside it), or as it usually is. */
    fun line(hint: String = "Yaz", other: String = "Ayarlar") { secret(false); typed.hint = hint; more.text = other }
    /** Dots instead of letters, and the keyboard learns nothing. */
    fun secret(on: Boolean) {
        val want = if (on) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        if (typed.inputType != want) { typed.inputType = want; typed.typeface = face }
    }

    /** [stay]: the same list with news in it, so it stays where it was scrolled to. */
    fun rows(all: List<Row>, stay: Boolean = false) {
        val at = list.scrollY
        rows.removeAllViews()
        for (r in all) {
            rows.addView(View(context).apply { setBackgroundColor(0xFF4A301C.toInt()) }, LinearLayout.LayoutParams(-1, max(1, px(1))))
            rows.addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL; minimumHeight = px(54); background = press(null); isClickable = true; isFocusable = true; setOnClickListener { r.tap() }
                setPadding(0, px(8), 0, px(8))
                addView(label(17f, 400).apply { text = r.text; gravity = Gravity.START }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(label(15f, 400, StageView.SOFT).apply { text = r.note; gravity = Gravity.END; maxWidth = px(170) }, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = px(12) })
            }, LinearLayout.LayoutParams(-1, -2))
        }
        list.visibility = if (all.isEmpty()) GONE else VISIBLE
        if (!stay) list.scrollTo(0, 0) else list.post { list.scrollTo(0, at) }
    }

    fun center(a: String = "", b: String = "") { big.text = a; small.text = b; center.visibility = if (a.isEmpty()) INVISIBLE else VISIBLE }

    /** Everything but the C: hidden while the opening plays. */
    fun words(visible: Boolean, animate: Boolean = false) = listOf(say, list, foot).forEachIndexed { i, v ->
        v.animate().cancel()
        if (!visible) v.alpha = 0f
        else if (!animate) { v.alpha = 1f; v.translationY = 0f }
        else { v.translationY = px(18).toFloat(); v.animate().alpha(1f).translationY(0f).setStartDelay(i * 130L).setDuration(520).setInterpolator(android.view.animation.DecelerateInterpolator(2f)).start() }
    }

    private val wide get() = measuredWidth > measuredHeight * 1.15

    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws); val h = MeasureSpec.getSize(hs)
        setMeasuredDimension(w, h)
        val free = h - insetTop - insetBottom; val side = insetSide + px(20)
        val zone = if (wide) w / 2 - side else min(w - 2 * side, px(460))
        val exact = { v: Int -> MeasureSpec.makeMeasureSpec(max(0, v), MeasureSpec.EXACTLY) }; val most = { v: Int -> MeasureSpec.makeMeasureSpec(max(0, v), MeasureSpec.AT_MOST) }
        val wd = w / dp; val fd = free / dp
        val cw = if (wide) wd * .48 else wd.toDouble()
        val big = min(min(cw * .29, if (wide) fd * .3 else fd * .145), 150.0)
        val top = insetTop / dp
        val cy = if (wide) top + fd * .5 else top + max(18 + big * 1.18, fd * .27)
        place = Motion.Place(wd.toDouble(), (h / dp).toDouble(), cw * .5, cy, big, if (wide) cy else top + fd * .46)
        stage.place = place
        stage.measure(exact(w), exact(h))
        val d = px(big * 2.5); touch.measure(exact(d), exact(d)); center.measure(most(px(big * 1.6)), most(px(big * 1.5)))
        foot.measure(exact(zone), most(free))
        val whole = (if (wide) free - px(24) else h - insetBottom - px(cy + big * 1.2) - px(24)) - foot.measuredHeight - px(42)
        // A long answer scrolls between the title and the choices instead of running under the buttons.
        title.measure(exact(zone), most(free)); val tall = max(px(96), whole - title.measuredHeight - if (rows.childCount > 0) px(124) else 0)
        if (sub.maxHeight != tall) sub.maxHeight = tall
        say.measure(exact(zone), most(free))
        val room = whole - say.measuredHeight
        list.measure(exact(zone), most(room))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l; val h = b - t
        fun put(v: View, x: Int, y: Int) = v.layout(x, y, x + v.measuredWidth, y + v.measuredHeight)
        put(stage, 0, 0)
        val cx = px(place.cx); val cy = px(place.cy)
        put(touch, cx - touch.measuredWidth / 2, cy - touch.measuredHeight / 2); put(center, cx - center.measuredWidth / 2, cy - center.measuredHeight / 2)
        val x = if (wide) w / 2 else (w - say.measuredWidth) / 2
        val bottom = h - insetBottom - px(14)
        put(foot, x, bottom - foot.measuredHeight)
        val y = if (wide) max(insetTop + px(16), (bottom - foot.measuredHeight - say.measuredHeight - list.measuredHeight) / 2) else px(place.cy + place.big * 1.2) + px(24)
        put(say, x, y); put(list, x, y + say.measuredHeight + px(18))
    }
}
