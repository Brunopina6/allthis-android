package com.allthis.core.alarms

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.designsystem.capsule.CelebrationBurst
import com.allthis.core.designsystem.capsule.VerticalCapsule
import com.allthis.core.designsystem.component.IconBadge
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.icon.EventIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.AllThisTheme
import com.allthis.core.designsystem.theme.EventPalettes
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pantalla de alarma (también sobre pantalla bloqueada cuando Android lo permite). */
class AlarmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        @Suppress("DEPRECATION")
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val alertId = intent.getLongExtra(AlarmContract.EXTRA_ALERT_ID, -1)
        val eventId = intent.getLongExtra(AlarmContract.EXTRA_EVENT_ID, -1)
        val cycle = intent.getIntExtra(AlarmContract.EXTRA_CYCLE, -1)
        setContent {
            var event by remember { mutableStateOf<CountdownEvent?>(null) }
            var snoozeMinutes by remember { mutableStateOf(10) }
            LaunchedEffect(eventId) {
                val e = AllThisData.get.events.get(eventId)
                // La alarma puede verse con el teléfono bloqueado: si el módulo está protegido, no se muestra el título.
                event = if (e != null && AlarmHandler.eventsProtected(AllThisData.get)) e.copy(title = "Evento protegido") else e
                snoozeMinutes = AllThisData.get.prefs.current().snoozeMinutes
            }
            AllThisTheme {
                AlarmScreen(
                    event = event,
                    snoozeMinutes = snoozeMinutes,
                    onStop = { lifecycleScope.launch { AlarmHandler.stop(this@AlarmActivity, alertId, eventId); finish() } },
                    onSnooze = { lifecycleScope.launch { AlarmHandler.snooze(this@AlarmActivity, alertId, eventId, cycle); finish() } },
                )
            }
        }
    }
}

@Composable
private fun AlarmScreen(event: CountdownEvent?, snoozeMinutes: Int, onStop: () -> Unit, onSnooze: () -> Unit) {
    val palette = EventPalettes.byKey(event?.colorKey)
    val fmt = remember { DateTimeFormatter.ofPattern("EEEE d 'de' MMMM · HH:mm", Locale.forLanguageTag("es-ES")) }
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(palette.container, AllThisColors.Background))),
    ) {
        CelebrationBurst(trigger = event?.id ?: 0L)
        Column(
            Modifier.fillMaxSize().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            IconBadge(EventIcons.byKey(event?.iconKey), palette.container, palette.accent, size = 64.dp)
            Spacer(Modifier.height(20.dp))
            Text(event?.title ?: "", style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center, color = AllThisColors.Ink)
            Spacer(Modifier.height(6.dp))
            Text(
                event?.let { Instant.ofEpochMilli(it.targetAt).atZone(it.zone).format(fmt).replaceFirstChar { c -> c.uppercase() } } ?: "",
                style = MaterialTheme.typography.titleMedium, color = AllThisColors.InkSoft,
            )
            Spacer(Modifier.height(28.dp))
            VerticalCapsule(progress = 1f, palette = palette, modifier = Modifier.size(width = 110.dp, height = 250.dp))
            Spacer(Modifier.height(36.dp))
            Button(
                onClick = onStop,
                modifier = Modifier.fillMaxWidth().height(58.dp),
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AllThisColors.SageDark),
            ) {
                Icon(AllThisIcons.Check, null); Spacer(Modifier.size(8.dp))
                Text("Detener", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onSnooze, modifier = Modifier.fillMaxWidth().height(58.dp), shape = RoundedCornerShape(20.dp)) {
                Icon(AllThisIcons.Snooze, null, tint = AllThisColors.SageDark); Spacer(Modifier.size(8.dp))
                Text("Posponer $snoozeMinutes min", style = MaterialTheme.typography.titleMedium, color = AllThisColors.SageDark)
            }
        }
    }
}
