package com.allthis.feature.tools

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.tasks.await
import java.util.Locale

/** Faltan idiomas por descargar para poder traducir sin conexión. */
class MissingModels(val languages: List<String>) : Exception("Faltan idiomas")

/**
 * Traductor de ML Kit: los modelos (unos 30 MB por idioma) se descargan de Google una sola vez y solo cuando
 * el usuario pulsa «Descargar». Después, el texto se traduce en el móvil y no sale de él.
 */
object TranslateEngine {
    private val es = Locale.forLanguageTag("es-ES")
    const val AUTO = "auto"

    /** Idiomas disponibles, ordenados por su nombre en español; los más habituales primero. */
    val languages: List<String> by lazy {
        val common = listOf(TranslateLanguage.SPANISH, TranslateLanguage.ENGLISH, TranslateLanguage.FRENCH, TranslateLanguage.PORTUGUESE,
            TranslateLanguage.GERMAN, TranslateLanguage.ITALIAN, TranslateLanguage.CATALAN, TranslateLanguage.GALICIAN)
        common + TranslateLanguage.getAllLanguages().filter { it !in common }.sortedBy { name(it) }
    }

    fun name(code: String): String =
        if (code == AUTO) "Detectar idioma" else Locale.forLanguageTag(code).getDisplayLanguage(es).replaceFirstChar { it.titlecase(es) }

    private fun model(code: String) = TranslateRemoteModel.Builder(code).build()

    suspend fun downloaded(): Set<String> =
        RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel::class.java).await().map { it.language }.toSet()

    suspend fun download(code: String, wifiOnly: Boolean) {
        val conditions = DownloadConditions.Builder().apply { if (wifiOnly) requireWifi() }.build()
        RemoteModelManager.getInstance().download(model(code), conditions).await()
    }

    suspend fun delete(code: String) { RemoteModelManager.getInstance().deleteDownloadedModel(model(code)).await() }

    /** Idioma del texto, o null si no está claro o el traductor no lo admite. */
    suspend fun detect(text: String): String? {
        val client = LanguageIdentification.getClient()
        return try {
            client.identifyLanguage(text).await().takeIf { it != "und" }?.let { TranslateLanguage.fromLanguageTag(it) }
        } finally { client.close() }
    }

    /** Traduce sin conexión. Si falta algún idioma lanza [MissingModels] para que la pantalla ofrezca descargarlo. */
    suspend fun translate(text: String, from: String, to: String): String {
        if (from == to) return text
        val have = downloaded()
        val missing = listOf(from, to).distinct().filter { it !in have }
        if (missing.isNotEmpty()) throw MissingModels(missing)
        val translator = Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(from).setTargetLanguage(to).build())
        return try {
            translator.translate(text).await()
        } finally { translator.close() }
    }
}
