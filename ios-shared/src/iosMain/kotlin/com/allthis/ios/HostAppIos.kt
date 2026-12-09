package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSBundle
import platform.Foundation.NSDictionary
import platform.Foundation.dictionaryWithContentsOfFile

/**
 * ¿La app que de verdad se ejecuta declara un permiso? iOS cierra la app si pide un permiso sin su explicación en el Info.plist,
 * y dentro de LiveContainer cuenta el Info.plist de LiveContainer, no el de AllThis.
 *
 * Instalada normal, AllThis vive en «…/Bundle/Application/…/AllThis.app». Dentro de LiveContainer vive en una carpeta de datos
 * (Documents o el grupo de apps) y LiveContainer cambia `mainBundle` y `argv[0]` para que parezca la app propia; por eso la app que
 * la aloja se busca entre los paquetes cargados (`NSBundle.allFrameworks`): sus Frameworks sí siguen en «…/Bundle/Application/…/LiveContainer.app/».
 */
@OptIn(ExperimentalForeignApi::class)
internal object HostApp {
    private const val INSTALLED = "/Bundle/Application/"

    /** Carpeta .app de la app que aloja a AllThis, o null si AllThis está instalada como app propia (o no se encuentra). */
    internal fun hostBundle(): String? {
        val own = NSBundle.mainBundle.bundlePath
        if (own.contains(INSTALLED)) return null
        val loaded = (NSBundle.allFrameworks + NSBundle.allBundles).mapNotNull { (it as? NSBundle)?.bundlePath }
        for (path in loaded) {
            if (!path.contains(INSTALLED)) continue
            val end = path.indexOf(".app")
            if (end > 0) return path.substring(0, end + 4)
        }
        return null
    }

    /** Null si se puede pedir el permiso con alguna de [keys]; si no, por qué no. */
    fun missing(keys: List<String>, what: String): String? {
        val own = keys.any { NSBundle.mainBundle.objectForInfoDictionaryKey(it) != null }
        if (!own) return "AllThis no trae la explicación del permiso de $what: no se pide."
        val inside = !NSBundle.mainBundle.bundlePath.contains(INSTALLED)
        if (!inside) return null
        val host = hostBundle()
            ?: return "AllThis se está abriendo dentro de otra app (p. ej. LiveContainer) y no se ha podido comprobar si esa app declara el permiso de $what. " +
                "Pedirlo sin esa declaración cerraría la app, así que no se pide."
        val info = NSDictionary.dictionaryWithContentsOfFile("$host/Info.plist")
        val declared = info != null && keys.any { info[it] != null }
        return if (declared) null
        else "La app que abre AllThis en este iPhone (${host.substringAfterLast('/').removeSuffix(".app")}) no declara el permiso de $what, e iOS la cerraría al pedirlo. " +
            "No se pide. Cuando AllThis se instale como app propia, funcionará."
    }
}
