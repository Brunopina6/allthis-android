package com.allthis.core.designsystem.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import com.allthis.ios.res.Res
import com.allthis.ios.res.mrs_saint_delafield
import org.jetbrains.compose.resources.Font

/** Letra de firma del nombre «AllThis» (Mrs Saint Delafield, SIL Open Font License), incluida en la app de iPhone. */
val AllThisScript: FontFamily
    @Composable get() = FontFamily(Font(Res.font.mrs_saint_delafield))

internal val ScriptPlatformStyle: PlatformTextStyle? = null
