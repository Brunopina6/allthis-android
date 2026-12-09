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

    /** Se puede enseñar a pantalla completa: PDF o imagen. */
    fun canShow(mime: String) = mime == "application/pdf" || mime.startsWith("image/")

    /** iOS no deja a una app impedir salir al inicio: lo hace el Acceso Guiado del propio iPhone. */
    const val GUIDED_ACCESS = "Para que nadie pueda salir de AllThis ni ir a otras apps, activa el Acceso Guiado: " +
        "Ajustes del iPhone › Accesibilidad › Acceso Guiado, y pulsa tres veces el botón lateral antes de dejar el iPhone."

    /** Texto de la página («Página 2 de 3»). */
    fun pageLabel(index: Int, count: Int) = if (count <= 1) "" else "Página ${index + 1} de $count"
}
