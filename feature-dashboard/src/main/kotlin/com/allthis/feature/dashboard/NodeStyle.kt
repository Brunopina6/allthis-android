package com.allthis.feature.dashboard

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.allthis.core.designsystem.icon.AllThisIcons
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Security
import com.allthis.core.designsystem.theme.AllThisColors

// Sin dependencias de Android: la app de iPhone (:ios-shared) compila este mismo archivo.

internal data class TileStyle(val icon: ImageVector, val container: Color, val accent: Color)

/** Estilo pastel de cada nodo principal y subnodo (Inicio y pantallas de área). */
internal fun nodeStyle(id: String): TileStyle {
    val c = AllThisColors
    fun s(icon: ImageVector, container: Color, accent: Color) = TileStyle(icon, container, accent)
    return when (id) {
        "area.agenda", "agenda.calendar" -> s(AllThisIcons.Events, c.PinkContainer, c.Pink)
        "agenda.countdown" -> s(AllThisIcons.Countdown, c.TealContainer, c.Teal)
        "agenda.reminders" -> s(AllThisIcons.Reminders, c.LavenderContainer, c.Lavender)
        "agenda.errands" -> s(AllThisIcons.Receipt, c.PeachContainer, c.Peach)
        "agenda.lasttime" -> s(AllThisIcons.History, c.BlueContainer, c.Blue)
        "agenda.routines" -> s(AllThisIcons.Repeat, c.SageContainer, c.SageDeep)
        "agenda.goals" -> s(AllThisIcons.Flag, c.SageContainer, c.Sage)
        "agenda.daily" -> s(AllThisIcons.Today, c.YellowContainer, c.Yellow)
        "area.mind", "mind.inbox" -> s(if (id == "area.mind") AllThisIcons.Mind else AllThisIcons.Inbox, c.PeachContainer, c.Peach)
        "mind.notes" -> s(AllThisIcons.Notes, c.YellowContainer, c.Yellow)
        "mind.journal" -> s(AllThisIcons.Journal, c.PinkContainer, c.Pink)
        "mind.screenshots" -> s(AllThisIcons.Image, c.BlueContainer, c.Blue)
        "mind.recorder" -> s(AllThisIcons.Mic, c.LavenderContainer, c.Lavender)
        "area.files", "files.documents" -> s(AllThisIcons.Files, c.BlueContainer, c.Blue)
        "files.scanner" -> s(AllThisIcons.Scan, c.TealContainer, c.Teal)
        "area.finance", "finance.main" -> s(AllThisIcons.Finances, c.SageContainer, c.Sage)
        "finance.bank" -> s(AllThisIcons.Bank, c.BlueContainer, c.Blue)
        "finance.lent" -> s(AllThisIcons.Handshake, c.PeachContainer, c.Peach)
        "area.work", "work.main" -> s(AllThisIcons.Work, c.PeachContainer, c.Peach)
        "work.clock" -> s(AllThisIcons.PunchClock, c.LavenderContainer, c.Lavender)
        "area.garage" -> s(AllThisIcons.Garage, c.BlueContainer, c.Blue)
        "garage.vehicles" -> s(AllThisIcons.Car, c.BlueContainer, c.Blue)
        "garage.fuel" -> s(AllThisIcons.Fuel, c.SageContainer, c.Sage)
        "garage.charge" -> s(AllThisIcons.Charger, c.TealContainer, c.Teal)
        "garage.calculator" -> s(AllThisIcons.Calculator, c.YellowContainer, c.Yellow)
        "garage.parking" -> s(AllThisIcons.Parking, c.PinkContainer, c.Pink)
        "garage.trips" -> s(AllThisIcons.Route, c.LavenderContainer, c.Lavender)
        "area.home" -> s(AllThisIcons.Home, c.SageContainer, c.Sage)
        "home.inventory" -> s(AllThisIcons.Inventory, c.SageContainer, c.Sage)
        "home.whereis" -> s(AllThisIcons.Box, c.YellowContainer, c.Yellow)
        "home.lent" -> s(AllThisIcons.Undo, c.PeachContainer, c.Peach)
        "home.supplies" -> s(AllThisIcons.Bolt, c.YellowContainer, c.Yellow)
        "home.pantry" -> s(AllThisIcons.Cart, c.TealContainer, c.Teal)
        "home.recipes" -> s(AllThisIcons.Recipe, c.PeachContainer, c.Peach)
        "home.plants" -> s(AllThisIcons.Plant, c.SageContainer, c.Sage)
        "area.shopping", "shopping.list" -> s(AllThisIcons.Cart, c.TealContainer, c.Teal)
        "shopping.orders" -> s(AllThisIcons.Delivery, c.LavenderContainer, c.Lavender)
        "shopping.prices" -> s(AllThisIcons.Trend, c.SageContainer, c.Sage)
        "area.family", "family.people" -> s(AllThisIcons.Family, c.YellowContainer, c.Yellow)
        "family.gifts" -> s(AllThisIcons.Gift, c.PinkContainer, c.Pink)
        "family.pets" -> s(AllThisIcons.Pet, c.PeachContainer, c.Peach)
        "family.contacts" -> s(AllThisIcons.Profile, c.LavenderContainer, c.Lavender)
        "auto.notifications" -> s(AllThisIcons.Bell, c.PeachContainer, c.Peach)
        "family.shared" -> s(AllThisIcons.Share, c.BlueContainer, c.Blue)
        "area.health", "health.main" -> s(AllThisIcons.Health, c.PinkContainer, c.Pink)
        "health.cycle" -> s(AllThisIcons.Cycle, c.LavenderContainer, c.Lavender)
        "health.emergency" -> s(AllThisIcons.Heart, c.PeachContainer, c.Peach)
        "area.travel", "travel.trips" -> s(AllThisIcons.Flight, c.BlueContainer, c.Blue)
        "area.mail", "mail.accounts" -> s(AllThisIcons.Inbox, c.LavenderContainer, c.Lavender)
        "mail.classify" -> s(AllThisIcons.Payslip, c.PeachContainer, c.Peach)
        "mail.cleanup" -> s(AllThisIcons.Delete, c.SageContainer, c.Sage)
        "area.tools" -> s(AllThisIcons.Build, c.LavenderContainer, c.Lavender)
        "tools.qr" -> s(AllThisIcons.Qr, c.LavenderContainer, c.Lavender)
        "tools.qrgen" -> s(AllThisIcons.QrCreate, c.PeachContainer, c.Peach)
        "tools.pdf" -> s(AllThisIcons.Pdf, c.PinkContainer, c.Pink)
        "tools.translate" -> s(AllThisIcons.Translate, c.BlueContainer, c.Blue)
        "tools.calc" -> s(AllThisIcons.Calculator, c.YellowContainer, c.Yellow)
        "tools.timers" -> s(AllThisIcons.Timer, c.TealContainer, c.Teal)
        "tools.nfc" -> s(AllThisIcons.Link, c.SageContainer, c.Sage)
        "tools.cleandroid" -> s(AllThisIcons.CleanDroid, c.SageContainer, c.SageDark)
        "tools.iptv" -> s(Icons.Outlined.LiveTv, c.BlueContainer, c.Blue)
        "tools.device" -> s(AllThisIcons.Tv, c.BlueContainer, c.Blue)
        "tools.finder" -> s(AllThisIcons.FileFinder, c.BlueContainer, c.Blue)
        "tools.cyberlab" -> s(Icons.Outlined.Security, c.TealContainer, c.Teal)
        "area.automations", "auto.rules" -> s(AllThisIcons.Bolt, c.YellowContainer, c.Yellow)
        "auto.places" -> s(AllThisIcons.Place, c.TealContainer, c.Teal)
        "area.ai", "ai.assistant" -> s(AllThisIcons.AI, c.LavenderContainer, c.Lavender)
        else -> s(AllThisIcons.Star, c.SurfaceSubtle, c.InkSoft)
    }
}
