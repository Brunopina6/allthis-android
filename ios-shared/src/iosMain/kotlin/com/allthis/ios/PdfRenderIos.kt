package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSMutableData
import platform.Foundation.NSString
import platform.Foundation.create
import platform.UIKit.NSFontAttributeName
import platform.UIKit.NSForegroundColorAttributeName
import platform.UIKit.UIColor
import platform.UIKit.UIFont
import platform.UIKit.UIGraphicsBeginPDFContextToData
import platform.UIKit.UIGraphicsBeginPDFPageWithInfo
import platform.UIKit.UIGraphicsEndPDFContext
import platform.UIKit.drawAtPoint
import platform.UIKit.sizeWithAttributes

/**
 * PDF de texto en el propio iPhone con el contexto PDF de UIKit (A4 vertical, márgenes de 48 puntos): cada renglón con la letra del
 * sistema y el valor alineado a la derecha; salta de página cuando no cabe. No sale nada del teléfono.
 */
@OptIn(ExperimentalForeignApi::class)
actual object PdfRender {
    actual fun render(doc: PdfDoc): ByteArray? = runCatching {
        val w = PdfLayout.PAGE_W
        val h = PdfLayout.PAGE_H
        val m = PdfLayout.MARGIN
        val bounds = CGRectMake(0.0, 0.0, w, h)
        val data = NSMutableData()
        UIGraphicsBeginPDFContextToData(data, bounds, null)
        UIGraphicsBeginPDFPageWithInfo(bounds, null)
        val ink = UIColor(red = 0.10, green = 0.12, blue = 0.20, alpha = 1.0)
        val soft = UIColor(red = 0.40, green = 0.42, blue = 0.48, alpha = 1.0)
        var y = m
        for (l in PdfLayout.wrap(doc)) {
            val lh = PdfLayout.lineHeight(l.style)
            if (y + lh > h - m) {
                UIGraphicsBeginPDFPageWithInfo(bounds, null)
                y = m
            }
            val top = if (l.style == PdfStyle.HEADING) y + 6.0 else y
            val font = if (l.style.bold) UIFont.boldSystemFontOfSize(l.style.size) else UIFont.systemFontOfSize(l.style.size)
            val attrs = mapOf<Any?, Any?>(NSFontAttributeName to font, NSForegroundColorAttributeName to if (l.style == PdfStyle.NOTE) soft else ink)
            NSString.create(string = l.text).drawAtPoint(CGPointMake(m, top), withAttributes = attrs)
            if (l.value.isNotBlank()) {
                val v = NSString.create(string = l.value)
                val vw = v.sizeWithAttributes(attrs).useContents { this.width }
                v.drawAtPoint(CGPointMake(w - m - vw, top), withAttributes = attrs)
            }
            y += lh
        }
        UIGraphicsEndPDFContext()
        data.toByteArray().takeIf { it.isNotEmpty() }
    }.getOrNull()
}
