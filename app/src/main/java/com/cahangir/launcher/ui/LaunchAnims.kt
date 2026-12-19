package com.cahangir.launcher.ui

import com.cahangir.launcher.R

/**
 * Opening animations that grow the app out of the pressed icon (res/anim/launch_from_c*_r*.xml, generated): a window
 * animation cannot be told a position at run time, so there is one per point of a 5×10 grid over the
 * screen, and [nearest] picks the one closest to the icon. Used through ActivityOptions.makeCustomAnimation, because the
 * S25 (One UI 8) ignored the clip-reveal animation and opened every app from the middle of the screen (2026-12-19).
 * Whether One UI honours this custom animation for a third-party home app still has to be seen on the phone.
 */
internal object LaunchAnims {
    private val COLS = floatArrayOf(0.1f, 0.3f, 0.5f, 0.7f, 0.9f)
    private val ROWS = floatArrayOf(0.05f, 0.15f, 0.25f, 0.35f, 0.45f, 0.55f, 0.65f, 0.75f, 0.85f, 0.94f)
    private val IDS: Array<Array<Int>> = arrayOf(
        arrayOf(R.anim.launch_from_c0_r0, R.anim.launch_from_c0_r1, R.anim.launch_from_c0_r2, R.anim.launch_from_c0_r3, R.anim.launch_from_c0_r4, R.anim.launch_from_c0_r5, R.anim.launch_from_c0_r6, R.anim.launch_from_c0_r7, R.anim.launch_from_c0_r8, R.anim.launch_from_c0_r9),
        arrayOf(R.anim.launch_from_c1_r0, R.anim.launch_from_c1_r1, R.anim.launch_from_c1_r2, R.anim.launch_from_c1_r3, R.anim.launch_from_c1_r4, R.anim.launch_from_c1_r5, R.anim.launch_from_c1_r6, R.anim.launch_from_c1_r7, R.anim.launch_from_c1_r8, R.anim.launch_from_c1_r9),
        arrayOf(R.anim.launch_from_c2_r0, R.anim.launch_from_c2_r1, R.anim.launch_from_c2_r2, R.anim.launch_from_c2_r3, R.anim.launch_from_c2_r4, R.anim.launch_from_c2_r5, R.anim.launch_from_c2_r6, R.anim.launch_from_c2_r7, R.anim.launch_from_c2_r8, R.anim.launch_from_c2_r9),
        arrayOf(R.anim.launch_from_c3_r0, R.anim.launch_from_c3_r1, R.anim.launch_from_c3_r2, R.anim.launch_from_c3_r3, R.anim.launch_from_c3_r4, R.anim.launch_from_c3_r5, R.anim.launch_from_c3_r6, R.anim.launch_from_c3_r7, R.anim.launch_from_c3_r8, R.anim.launch_from_c3_r9),
        arrayOf(R.anim.launch_from_c4_r0, R.anim.launch_from_c4_r1, R.anim.launch_from_c4_r2, R.anim.launch_from_c4_r3, R.anim.launch_from_c4_r4, R.anim.launch_from_c4_r5, R.anim.launch_from_c4_r6, R.anim.launch_from_c4_r7, R.anim.launch_from_c4_r8, R.anim.launch_from_c4_r9),
    )
    val HOLD = R.anim.launch_hold

    /** [fx], [fy]: the icon's centre as a fraction of the screen width and height. */
    fun nearest(fx: Float, fy: Float): Int {
        val c = COLS.indices.minBy { kotlin.math.abs(COLS[it] - fx) }
        val r = ROWS.indices.minBy { kotlin.math.abs(ROWS[it] - fy) }
        return IDS[c][r]
    }
}
