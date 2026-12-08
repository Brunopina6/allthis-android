package com.allthis.ios.adb

/** Copia literal de feature-devicetools/src/main/assets/devicetools/debloat_catalog.json (el catálogo local de Android). */
internal val debloatCatalogJson: String = """{
  "version": 1,
  "updated": "2026-12-07",
  "note": "Catálogo local de Device Tools (AllThis). Pocas entradas y bien fundadas: componentes de AOSP cuya función es opcional en un TV y que el propio código de Android declara como apps independientes. Lo que no esté aquí es «desconocido» y nunca se desactiva. Desactivar es reversible con «pm enable».",
  "entries": [
    {
      "package": "com.android.retaildemo",
      "class": "candidate",
      "name": "Modo demostración de tienda",
      "effect": "Desaparece el modo de demostración para escaparates. No afecta al uso normal.",
      "risk": "low",
      "source": "AOSP packages/apps/RetailDemo (modo demo de tienda, source.android.com)",
      "date": "2026-12-07"
    },
    {
      "package": "com.android.egg",
      "class": "candidate",
      "name": "Easter egg de Android",
      "effect": "Deja de abrirse el juego oculto de la pantalla «Versión de Android».",
      "risk": "low",
      "source": "AOSP frameworks/base/packages/EasterEgg",
      "date": "2026-12-07"
    },
    {
      "package": "com.android.dreams.basic",
      "class": "candidate",
      "name": "Salvapantallas básico (Colores)",
      "effect": "El salvapantallas «Colores» deja de estar disponible; el del fabricante o Google no cambia.",
      "risk": "low",
      "source": "AOSP packages/screensavers/Basic",
      "date": "2026-12-07"
    },
    {
      "package": "com.android.dreams.phototable",
      "class": "candidate",
      "name": "Salvapantallas de fotos (PhotoTable)",
      "effect": "Los salvapantallas «Marco de fotos» y «Mesa de fotos» de AOSP dejan de estar disponibles.",
      "risk": "low",
      "source": "AOSP packages/screensavers/PhotoTable",
      "date": "2026-12-07"
    },
    {
      "package": "com.android.printspooler",
      "class": "candidate",
      "name": "Cola de impresión",
      "effect": "No se podrá imprimir desde el TV (casi ninguna app de TV imprime).",
      "risk": "medium",
      "source": "AOSP packages/PrintSpooler (marco de impresión de Android)",
      "date": "2026-12-07"
    },
    {
      "package": "com.android.bips",
      "class": "candidate",
      "name": "Servicio de impresión predeterminado",
      "effect": "Se quita el controlador de impresión genérico (Mopria/IPP).",
      "risk": "low",
      "source": "AOSP packages/services/BuiltInPrintService",
      "date": "2026-12-07"
    },
    {
      "package": "com.android.traceur",
      "class": "candidate",
      "name": "Rastreo del sistema (herramienta de desarrollo)",
      "effect": "Desaparece «Rastreo del sistema» de las opciones de desarrollador.",
      "risk": "low",
      "source": "AOSP packages/apps/Traceur",
      "date": "2026-12-07"
    },
    {
      "package": "com.android.wallpaper.livepicker",
      "class": "candidate",
      "name": "Selector de fondos animados",
      "effect": "No se pueden elegir fondos animados (los lanzadores de TV no los usan).",
      "risk": "low",
      "source": "AOSP packages/wallpapers/LivePicker",
      "date": "2026-12-07"
    },
    {
      "package": "cm.aptoidetv.pt",
      "class": "candidate",
      "name": "Aptoide TV (tienda de terceros preinstalada)",
      "effect": "Deja de funcionar la tienda Aptoide TV y sus actualizaciones; las apps instaladas desde ella siguen funcionando.",
      "risk": "low",
      "source": "Tienda de terceros Aptoide TV (aptoide.com), preinstalada en muchas TV Box genéricas. Solo aparece si el equipo la tiene",
      "date": "2026-12-07"
    },
    {
      "package": "com.google.android.tvlauncher",
      "class": "essential",
      "name": "Lanzador de Android TV",
      "effect": "Pantalla de inicio del TV.",
      "risk": "high",
      "source": "Android TV (Google)",
      "date": "2026-12-07"
    },
    {
      "package": "com.android.tv.settings",
      "class": "essential",
      "name": "Ajustes de Android TV",
      "effect": "Sin él no se puede configurar el equipo.",
      "risk": "high",
      "source": "AOSP packages/apps/TvSettings",
      "date": "2026-12-07"
    },
    {
      "package": "com.google.android.katniss",
      "class": "essential",
      "name": "Búsqueda por voz de Google TV",
      "effect": "Búsqueda y asistente del mando.",
      "risk": "high",
      "source": "Android TV (Google)",
      "date": "2026-12-07"
    }
  ]
}
"""
