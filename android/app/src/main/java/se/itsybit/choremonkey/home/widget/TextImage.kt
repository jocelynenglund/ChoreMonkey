package se.itsybit.choremonkey.home.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import androidx.core.content.res.ResourcesCompat
import kotlin.math.ceil
import se.itsybit.choremonkey.home.R

/**
 * A heading in Baloo 2 as a picture, because a widget's own text can only use the system fonts.
 * Drawn white, to be tinted, and sized in sp so it follows the font size setting.
 */
fun headingImage(context: Context, text: String, sp: Float, maxWidthDp: Float): Bitmap {
    val metrics = context.resources.displayMetrics
    val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
        typeface = ResourcesCompat.getFont(context, R.font.baloo_extrabold)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics)
        color = Color.WHITE
    }
    val maxWidth = maxWidthDp * metrics.density
    // A long heading shrinks a little, then is cut short.
    val natural = paint.measureText(text)
    if (natural > maxWidth) paint.textSize *= maxOf(0.7f, maxWidth / natural)
    val shown = TextUtils.ellipsize(text, paint, maxWidth, TextUtils.TruncateAt.END).toString()
    // Baloo leaves a lot of room above and below; a heading needs only enough for tall letters and tails.
    val above = paint.textSize * 0.82f
    val below = paint.textSize * 0.30f
    val bitmap = Bitmap.createBitmap(
        ceil(paint.measureText(shown)).toInt().coerceAtLeast(1),
        ceil(above + below).toInt(),
        Bitmap.Config.ARGB_8888,
    )
    bitmap.density = metrics.densityDpi
    Canvas(bitmap).drawText(shown, 0f, above, paint)
    return bitmap
}
