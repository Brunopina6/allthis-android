package com.allthis.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.allthis.core.designsystem.R
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allthis.core.designsystem.theme.AllThisColors

/** Símbolo de calendario con marca de verificación (base del diseño claro aprobado). */
@Composable
fun AllThisMark(modifier: Modifier = Modifier, size: Dp = 40.dp, color: Color = AllThisColors.SageDark) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val stroke = w * 0.085f
        val top = w * 0.14f
        val body = Size(w - stroke, w - top - stroke / 2)
        val origin = Offset(stroke / 2, top)
        val r = CornerRadius(w * 0.2f)
        // cuerpo y cabecera (banda superior fina, como el diseño aprobado)
        drawRoundRect(color = color.copy(alpha = 0.08f), topLeft = origin, size = body, cornerRadius = r)
        val headerH = body.height * 0.24f
        clipRect(origin.x, origin.y, origin.x + body.width, origin.y + headerH) {
            drawRoundRect(color = color, topLeft = origin, size = body, cornerRadius = r)
        }
        drawRoundRect(color = color, topLeft = origin, size = body, cornerRadius = r, style = Stroke(stroke))
        // anillas
        val ringW = stroke * 1.05f
        listOf(0.3f, 0.7f).forEach { fx ->
            drawLine(color, Offset(w * fx, stroke * 0.2f), Offset(w * fx, top + headerH * 0.45f), strokeWidth = ringW, cap = StrokeCap.Round)
        }
        // check
        val p = Path().apply {
            moveTo(w * 0.30f, top + body.height * 0.62f)
            lineTo(w * 0.45f, top + body.height * 0.76f)
            lineTo(w * 0.71f, top + body.height * 0.47f)
        }
        drawPath(p, color, style = Stroke(width = stroke * 1.05f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Letra de firma del nombre «AllThis» (Mrs Saint Delafield, SIL Open Font License; ver core-designsystem/licenses). */
val AllThisScript = FontFamily(Font(R.font.mrs_saint_delafield))

/** Nombre «AllThis» con la letra de firma, en verde salvia. La letra es fina: se dibuja más grande que un título normal. */
@Composable
fun AllThisName(modifier: Modifier = Modifier, fontSize: TextUnit = 46.sp, color: Color = AllThisColors.SageDeep) {
    Text(
        "AllThis",
        modifier,
        maxLines = 1,
        softWrap = false,
        style = TextStyle(
            fontFamily = AllThisScript,
            fontSize = fontSize,
            lineHeight = fontSize * 1.25f,
            color = color,
            platformStyle = PlatformTextStyle(includeFontPadding = true),
        ),
    )
}

@Composable
fun AllThisWordmark(
    modifier: Modifier = Modifier,
    markSize: Dp = 40.dp,
    fontSize: TextUnit = 46.sp,
    markColor: Color = AllThisColors.SageDark,
    nameColor: Color = AllThisColors.SageDeep,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AllThisMark(size = markSize, color = markColor)
        AllThisName(fontSize = fontSize, color = nameColor)
    }
}
