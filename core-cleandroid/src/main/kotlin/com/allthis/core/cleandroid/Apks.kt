package com.allthis.core.cleandroid

enum class ApkStatus(val label: String) {
    SAME_AS_INSTALLED("Misma versión que la instalada"),
    OLDER_THAN_INSTALLED("Más antigua que la instalada"),
    NEWER_THAN_INSTALLED("Más nueva que la instalada"),
    NOT_INSTALLED("No instalada (o no visible para AllThis)"),
    UNREADABLE("No se pudo leer el APK"),
}

/** Versión de un APK frente a la app instalada (los datos los aporta PackageManager en el módulo de Android). */
object Apks {
    fun status(apkPackage: String?, apkVersionCode: Long?, installedVersionCode: Long?): ApkStatus = when {
        apkPackage.isNullOrBlank() || apkVersionCode == null -> ApkStatus.UNREADABLE
        installedVersionCode == null -> ApkStatus.NOT_INSTALLED
        apkVersionCode == installedVersionCode -> ApkStatus.SAME_AS_INSTALLED
        apkVersionCode < installedVersionCode -> ApkStatus.OLDER_THAN_INSTALLED
        else -> ApkStatus.NEWER_THAN_INSTALLED
    }

    fun context(status: ApkStatus): CandidateContext = when (status) {
        ApkStatus.SAME_AS_INSTALLED, ApkStatus.OLDER_THAN_INSTALLED -> CandidateContext.APK_ALREADY_INSTALLED
        else -> CandidateContext.APK_OTHER
    }
}
