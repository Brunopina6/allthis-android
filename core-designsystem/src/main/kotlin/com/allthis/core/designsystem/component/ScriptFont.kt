package com.allthis.core.designsystem.component

import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.allthis.core.designsystem.R

// Parte de la marca que depende de Android. La app de iPhone (:ios-shared) tiene su propia versión de este archivo.

/** Letra de firma del nombre «AllThis» (Mrs Saint Delafield, SIL Open Font License; ver core-designsystem/licenses). */
val AllThisScript = FontFamily(Font(R.font.mrs_saint_delafield))

/** La letra de firma es fina y alta: en Android se conserva el relleno de la fuente para que no se corte. */
internal val ScriptPlatformStyle: PlatformTextStyle? = PlatformTextStyle(includeFontPadding = true)
