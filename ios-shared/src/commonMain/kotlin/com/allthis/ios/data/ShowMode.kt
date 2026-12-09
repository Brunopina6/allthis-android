package com.allthis.ios.data

/**
 * Modo «Enseñar» (9-dic): pantalla y páginas listas para enseñar un documento en un control o en la puerta.
 * En el iPhone: brillo al máximo y sin que la pantalla se apague mientras dura; al salir (o al pasar la app a segundo plano) vuelve
 * el brillo de antes y el bloqueo automático.
 */
expect object ScreenShow {
    /** Guarda el brillo actual, lo pone al máximo y evita que la pantalla se apague. */
    fun start()
    /** Deja el brillo como estaba y vuelve a permitir que la pantalla se apague. */
    fun stop()
    /**
     * Páginas como imágenes PNG: un PDF, página a página (como mucho [ShowMode.MAX_PAGES]); una imagen (también HEIC), convertida.
     * [onResult] recibe (páginas, null) o (null, motivo) en el hilo principal.
     */
    fun pages(bytes: ByteArray, mime: String, onResult: (List<ByteArray>?, String?) -> Unit)
}

object ShowMode {
    const val MAX_PAGES = 20
    /** Píxeles del lado largo de cada página de un PDF: nítida con zoom y unos 11 MB ya dibujada (A4). */
    const val PAGE_PIXELS = 2000.0

    /**
     * Tamaño en puntos que se pide a PDFKit (`thumbnailOfSize`) para una página de [w]×[h] puntos. La miniatura sale a la escala de
     * la pantalla ([screenScale]: ×3 en casi todos los iPhone), así que se divide por ella para que la imagen tenga unos
     * [PAGE_PIXELS] px de lado largo. Antes se pedían 2000 puntos y salían 6000 px (unos 100 MB por página ya dibujada).
     */
    fun pageRequest(w: Double, h: Double, screenScale: Double): Pair<Double, Double> {
        val perPoint = (PAGE_PIXELS / maxOf(w, h, 1.0)).coerceAtMost(4.0)
        val s = perPoint / screenScale.coerceAtLeast(1.0)
        return w * s to h * s
    }

    /** Se puede enseñar a pantalla completa: PDF o imagen. */
    fun canShow(mime: String) = mime == "application/pdf" || mime.startsWith("image/")

    /** iOS no deja a una app impedir salir al inicio: lo hace el Acceso Guiado del propio iPhone. */
    const val GUIDED_ACCESS = "Para que nadie pueda salir de AllThis ni ir a otras apps, activa el Acceso Guiado: " +
        "Ajustes del iPhone › Accesibilidad › Acceso Guiado, y pulsa tres veces el botón lateral antes de dejar el iPhone."

    /** Texto de la página («Página 2 de 3»). */
    fun pageLabel(index: Int, count: Int) = if (count <= 1) "" else "Página ${index + 1} de $count"
}
