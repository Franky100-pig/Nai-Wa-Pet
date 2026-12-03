package site.franky.naiwapet

import android.content.Context

object Prefs {
    private const val FILE = "pet"
    private const val KEY_RATIO = "ratio"

    /** 角色宽度占屏宽的比例，三档 */
    val OPTIONS = floatArrayOf(0.22f, 0.28f, 0.36f)
    val LABELS = arrayOf("小", "中", "大")

    fun ratio(ctx: Context): Float {
        val v = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getFloat(KEY_RATIO, 0.28f)
        return if (OPTIONS.any { it == v }) v else 0.28f
    }

    fun index(ctx: Context): Int {
        val r = ratio(ctx)
        val i = OPTIONS.indexOfFirst { it == r }
        return if (i < 0) 1 else i
    }

    fun setRatio(ctx: Context, v: Float) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putFloat(KEY_RATIO, v).apply()
    }
}
