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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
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
        // cuerpo
        drawRoundRect(color = color.copy(alpha = 0.10f), topLeft = origin, size = body, cornerRadius = r)
        // cabecera rellena
        val headerH = body.height * 0.27f
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(color.copy(alpha = 0.95f), color)),
            topLeft = origin, size = Size(body.width, headerH + r.x), cornerRadius = r,
        )
        drawRect(color = Color.White.copy(alpha = 0f), topLeft = Offset(origin.x, origin.y + headerH), size = Size(body.width, r.x))
        // tapa de la parte inferior de la cabecera para que quede recta
        drawRect(color = color.copy(alpha = 0.10f), topLeft = Offset(origin.x + stroke / 2, origin.y + headerH), size = Size(body.width - stroke, r.x))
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

@Composable
fun AllThisWordmark(
    modifier: Modifier = Modifier,
    markSize: Dp = 40.dp,
    fontSize: TextUnit = 34.sp,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AllThisMark(size = markSize)
        Text(
            "AllThis",
            style = TextStyle(
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.02).em,
                color = AllThisColors.SageDeep,
            ),
        )
    }
}
