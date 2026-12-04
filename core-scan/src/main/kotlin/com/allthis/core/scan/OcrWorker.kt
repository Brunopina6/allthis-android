package com.allthis.core.scan

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.allthis.core.data.AllThisData
import com.allthis.core.data.model.OcrState
import com.allthis.core.data.repository.OcrScheduler

/** Procesa en segundo plano los documentos con OCR pendiente. No bloquea la interfaz y sobrevive al cierre de la app. */
class OcrWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val data = AllThisData.get
        val engine = OcrEngine(applicationContext)
        var ok = 0; var failed = 0
        for (doc in data.documents.pendingOcr()) {
            val f = doc.file
            if (f == null) { data.documents.setOcr(doc.id, "", OcrState.UNSUPPORTED); continue }
            runCatching {
                // En la bóveda se descifra a una copia temporal privada que se borra al terminar.
                val plain = data.files.plainFile(f)
                try { engine.recognize(plain, f.mimeType) } finally { data.files.releasePlain(plain) }
            }
                .onSuccess { data.documents.setOcr(doc.id, it, OcrState.DONE); ok++ }
                .onFailure { data.documents.setOcr(doc.id, "", OcrState.FAILED); failed++ }
        }
        data.diagnostics.log("NODE-DOC", if (failed > 0) "WARN" else "INFO", "ocr done ok=$ok failed=$failed")
        return Result.success()
    }

    companion object {
        fun scheduler(context: Context) = OcrScheduler {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "allthis-ocr", ExistingWorkPolicy.APPEND_OR_REPLACE, OneTimeWorkRequestBuilder<OcrWorker>().build(),
            )
        }
    }
}
