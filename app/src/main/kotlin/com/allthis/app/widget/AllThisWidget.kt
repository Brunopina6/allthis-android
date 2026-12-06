package com.allthis.app.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.allthis.app.MainActivity
import com.allthis.app.resolvedTheme
import com.allthis.core.data.AllThisData
import com.allthis.core.designsystem.theme.AppTheme
import com.allthis.core.designsystem.theme.AppThemes
import kotlinx.coroutines.flow.first
import java.time.ZoneId

/**
 * Widget de escritorio (A10 · AllThis Quick): la próxima cuenta atrás con su progreso y lo que hay para hoy.
 * Con los colores del tema elegido. Si AllThis tiene bloqueo, no enseña ningún título.
 */
class AllThisWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (model, theme) = load()
        provideContent { WidgetBody(context, model, theme) }
    }

    companion object {
        val SMALL = DpSize(150.dp, 150.dp)
        val WIDE = DpSize(280.dp, 150.dp)

        suspend fun load(): Pair<WidgetModel, AppTheme> {
            val data = AllThisData.get
            val theme = runCatching { data.prefs.current().resolvedTheme() }.getOrDefault(AppThemes.Classic)
            val appLock = runCatching { data.security.prefs.first().appLock }.getOrDefault(true)
            val model = WidgetContent.build(
                // El aviso del ciclo menstrual nunca sale en el widget (dato de salud sensible).
                data.events.observeEvents().first(), data.tasks.observeTasks().first().filter { it.ownerModule != com.allthis.core.common.modules.ModuleIds.CYCLE },
                System.currentTimeMillis(), ZoneId.systemDefault(), appLock,
            )
            return model to theme
        }

        /** Repinta los widgets colocados (si no hay ninguno, no hace nada). */
        suspend fun refresh(context: Context) {
            if (GlanceAppWidgetManager(context).getGlanceIds(AllThisWidget::class.java).isNotEmpty()) AllThisWidget().updateAll(context)
        }

        internal fun open(context: Context, extra: (Intent) -> Unit = {}): Intent =
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).also(extra)
    }
}

class AllThisWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AllThisWidget()
}

private fun c(color: Color) = ColorProvider(color)

@Composable
private fun WidgetBody(context: Context, m: WidgetModel, t: AppTheme) {
    val wide = LocalSize.current.width >= AllThisWidget.WIDE.width
    Row(
        GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(c(t.surface)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Cuenta atrás
        Column(
            GlanceModifier.defaultWeight().fillMaxHeight().clickable(
                actionStartActivity(AllThisWidget.open(context) { i -> m.countdown?.let { i.putExtra("com.allthis.OPEN_EVENT", it.eventId) } }),
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("AllThis", style = TextStyle(color = c(t.accentDark), fontSize = 13.sp, fontWeight = FontWeight.Bold), modifier = GlanceModifier.defaultWeight())
                if (!wide) AddButton(context, t)
            }
            Spacer(GlanceModifier.height(6.dp))
            val cd = m.countdown
            if (cd == null) {
                Text("Sin cuentas atrás", style = TextStyle(color = c(t.ink), fontSize = 15.sp, fontWeight = FontWeight.Medium))
                Text("Toca para crear una", style = TextStyle(color = c(t.inkMuted), fontSize = 12.sp))
            } else {
                Text(cd.title, style = TextStyle(color = c(t.ink), fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 2)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(cd.big, style = TextStyle(color = c(t.heading), fontSize = 36.sp, fontWeight = FontWeight.Bold))
                    Spacer(GlanceModifier.width(4.dp))
                    Text(cd.unit, style = TextStyle(color = c(t.inkSoft), fontSize = 15.sp), modifier = GlanceModifier.padding(bottom = 6.dp))
                }
                LinearProgressIndicator(
                    progress = cd.progress.coerceIn(0.02f, 1f),
                    modifier = GlanceModifier.fillMaxWidth().height(8.dp).cornerRadius(4.dp),
                    color = c(t.accent), backgroundColor = c(t.accentContainer),
                )
            }
        }
        if (wide) {
            Spacer(GlanceModifier.width(14.dp))
            Box(GlanceModifier.width(1.dp).fillMaxHeight().background(c(t.outline))) {}
            Spacer(GlanceModifier.width(14.dp))
            // Hoy
            Column(
                GlanceModifier.defaultWeight().fillMaxHeight().clickable(actionStartActivity(AllThisWidget.open(context) { it.putExtra("com.allthis.OPEN_TASKS", true) })),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Hoy", style = TextStyle(color = c(t.accentDark), fontSize = 13.sp, fontWeight = FontWeight.Bold), modifier = GlanceModifier.defaultWeight())
                    AddButton(context, t)
                }
                Spacer(GlanceModifier.height(6.dp))
                Text(m.todayLine, style = TextStyle(color = c(t.ink), fontSize = 14.sp, fontWeight = FontWeight.Medium))
                m.today.forEach { line ->
                    Row(GlanceModifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(GlanceModifier.size(6.dp).cornerRadius(3.dp).background(c(t.accent))) {}
                        Spacer(GlanceModifier.width(6.dp))
                        Text(line, style = TextStyle(color = c(t.inkSoft), fontSize = 13.sp), maxLines = 1)
                    }
                }
                if (m.hidden) Text("Abre AllThis para verlas", style = TextStyle(color = c(t.inkMuted), fontSize = 12.sp), modifier = GlanceModifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun AddButton(context: Context, t: AppTheme) {
    Box(
        GlanceModifier.size(30.dp).cornerRadius(15.dp).background(c(t.accent))
            .clickable(actionStartActivity(AllThisWidget.open(context) { it.putExtra("com.allthis.QUICK_ADD", true) })),
        contentAlignment = Alignment.Center,
    ) { Text("+", style = TextStyle(color = c(t.onAccent), fontSize = 18.sp, fontWeight = FontWeight.Bold)) }
}
