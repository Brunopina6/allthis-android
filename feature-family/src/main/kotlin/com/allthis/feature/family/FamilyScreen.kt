package com.allthis.feature.family

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.allthis.core.common.time.AlertOffset
import com.allthis.core.common.time.OffsetUnit
import com.allthis.core.common.time.Recurrence
import com.allthis.core.common.time.RecurrenceType
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.CountdownEvent
import com.allthis.core.data.model.EventAlert
import com.allthis.core.data.model.FamilyEventKind
import com.allthis.core.data.model.FamilyMember
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class FamilyViewModel(private val data: AllThisData = AllThisData.get) : ViewModel() {
    val members = data.family.observeMembers().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val events = data.family.observeFamilyEvents().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val message = MutableStateFlow<String?>(null)

    fun today(): LocalDate = data.family.today()

    fun saveMember(m: FamilyMember) = viewModelScope.launch {
        runCatching { data.family.saveMember(m) }
            .onSuccess { message.value = if (m.id == 0L) "Persona añadida" else "Cambios guardados" }
            .onFailure { message.value = "No se pudo guardar la persona" }
    }

    fun deleteMember(id: Long) = viewModelScope.launch {
        runCatching { data.family.deleteMember(id) }
            .onSuccess { message.value = "Persona eliminada" }
            .onFailure { message.value = "No se pudo eliminar la persona" }
    }

    fun saveEvent(title: String, kind: FamilyEventKind, memberId: Long?, colorKey: String, at: LocalDateTime) = viewModelScope.launch {
        val event = CountdownEvent(
            title = title.trim(),
            iconKey = kind.iconKey,
            colorKey = colorKey,
            category = "Familia",
            anchor = at,
            zone = ZoneId.systemDefault(),
            startAt = 0,
            recurrence = if (kind == FamilyEventKind.ANNIVERSARY) Recurrence(RecurrenceType.YEARLY) else Recurrence.None,
        )
        val alerts = listOf(
            EventAlert(offset = AlertOffset(1, OffsetUnit.DAYS, 9 * 60)),
            EventAlert(offset = AlertOffset(0, OffsetUnit.MINUTES)),
        )
        runCatching { data.family.saveFamilyEvent(event, alerts, memberId, kind) }
            .onSuccess { message.value = "Acontecimiento guardado" }
            .onFailure { message.value = "No se pudo guardar el acontecimiento" }
    }

    fun deleteEvent(id: Long) = viewModelScope.launch {
        runCatching { data.family.deleteFamilyEvent(id) }
            .onSuccess { message.value = "Acontecimiento eliminado" }
            .onFailure { message.value = "No se pudo eliminar el acontecimiento" }
    }
}

internal enum class FamilyTab(val label: String, val icon: ImageVector) {
    PEOPLE("Personas", AllThisIcons.Family),
    EVENTS("Acontecimientos", AllThisIcons.Events),
}

@Composable
fun FamilyScreen(onBack: () -> Unit, openEvent: (Long) -> Unit, vm: FamilyViewModel = viewModel { FamilyViewModel() }) {
    var tab by rememberSaveable { mutableStateOf(FamilyTab.PEOPLE) }
    val message by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(message) { if (message != null) { kotlinx.coroutines.delay(3500); vm.message.value = null } }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        ScreenTopBar("Familia", onBack, icon = AllThisIcons.Family)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FamilyTab.entries.forEach { t ->
                val sel = t == tab
                Row(
                    Modifier.clip(RoundedCornerShape(50)).background(if (sel) AllThisColors.SageContainer else AllThisColors.Surface)
                        .border(1.dp, if (sel) AllThisColors.Sage else AllThisColors.Outline, RoundedCornerShape(50))
                        .semantics { role = Role.Tab; selected = sel }
                        .pressable { tab = t }.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(t.icon, null, tint = if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(t.label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal), color = if (sel) AllThisColors.SageDeep else AllThisColors.InkSoft)
                }
            }
        }
        message?.let { Pill(it, Modifier.padding(horizontal = 18.dp, vertical = 6.dp), container = AllThisColors.SageContainer, content = AllThisColors.SageDeep, icon = AllThisIcons.Info) }
        Box(Modifier.fillMaxSize().padding(top = 8.dp)) {
            when (tab) {
                FamilyTab.PEOPLE -> PeopleTab(vm)
                FamilyTab.EVENTS -> EventsTab(vm, openEvent)
            }
        }
    }
}
