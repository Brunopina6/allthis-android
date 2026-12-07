package com.allthis.core.cyberlab

import java.net.IDN
import java.net.URL
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

data class CertSummary(
    val subject: String,
    val issuer: String,
    val notBefore: Long,
    val notAfter: Long,
    val san: List<String>,
    val signatureAlgorithm: String,
    val publicKey: String,
    val sha256: String,
    val selfSigned: Boolean,
    val isCa: Boolean,
)

data class TlsReport(
    val host: String,
    val port: Int,
    val chain: List<CertSummary>,
    /** true si Android/Java confió en la cadena (validación normal del sistema). */
    val trusted: Boolean,
    val error: String?,
    val protocol: String?,
    val cipher: String?,
    val findings: List<Finding>,
)

object CertInspector {
    fun summarize(c: X509Certificate): CertSummary {
        val san = runCatching { c.subjectAlternativeNames?.mapNotNull { (it[1] as? String) } }.getOrNull().orEmpty()
        val key = when (val k = c.publicKey) {
            is RSAPublicKey -> "RSA ${k.modulus.bitLength()} bits"
            is ECPublicKey -> "EC ${k.params.curve.field.fieldSize} bits"
            else -> k.algorithm
        }
        return CertSummary(
            subject = c.subjectX500Principal.name, issuer = c.issuerX500Principal.name,
            notBefore = c.notBefore.time, notAfter = c.notAfter.time, san = san, signatureAlgorithm = c.sigAlgName,
            publicKey = key, sha256 = FileHasher.hex(MessageDigest.getInstance("SHA-256").digest(c.encoded)).chunked(2).joinToString(":").uppercase(),
            selfSigned = c.subjectX500Principal == c.issuerX500Principal, isCa = c.basicConstraints >= 0,
        )
    }

    /** ¿El nombre está cubierto por el certificado? Comodín solo en la primera etiqueta («*.example.org»). */
    fun hostMatches(host: String, names: List<String>): Boolean {
        val h = host.lowercase().trimEnd('.')
        return names.any { n ->
            val p = n.lowercase().trimEnd('.')
            if (p.startsWith("*.")) {
                val rest = p.substring(2)
                h.endsWith(".$rest") && h.removeSuffix(".$rest").let { it.isNotEmpty() && '.' !in it }
            } else p == h
        }
    }

    /** Hallazgos sobre la cadena (el primero es el del servidor). */
    fun assess(host: String, chain: List<CertSummary>, trusted: Boolean, error: String?, now: Long): List<Finding> {
        val out = ArrayList<Finding>()
        if (chain.isEmpty()) {
            out += Finding("No se obtuvo el certificado", error ?: "Sin respuesta TLS.", Severity.MEDIUM, true)
            return out
        }
        val leaf = chain.first()
        if (!trusted) out += Finding("Cadena no confiable para Android", error ?: "El sistema no confía en este certificado.", Severity.HIGH, true, "No introduzcas datos en este servidor salvo que sea un equipo tuyo con certificado propio.")
        if (now > leaf.notAfter) out += Finding("Certificado caducado", "Caducó el ${java.time.Instant.ofEpochMilli(leaf.notAfter)}.", Severity.HIGH, true)
        else if (leaf.notAfter - now < 14L * 86_400_000) out += Finding("Caduca pronto", "Quedan menos de 14 días.", Severity.LOW, true)
        if (now < leaf.notBefore) out += Finding("Todavía no es válido", "Revisa la hora del teléfono o del servidor.", Severity.MEDIUM, true)
        if (!hostMatches(host, leaf.san)) out += Finding("El nombre no coincide", "«$host» no está entre los nombres del certificado (${leaf.san.take(5).joinToString()}).", Severity.HIGH, true)
        if (leaf.selfSigned) out += Finding("Autofirmado", "Normal en routers y NAS de casa; en una web pública es mala señal.", Severity.MEDIUM, true)
        val alg = leaf.signatureAlgorithm.uppercase()
        if ("SHA1" in alg || "MD5" in alg) out += Finding("Firma débil (${leaf.signatureAlgorithm})", "SHA-1 y MD5 ya no son seguros para firmar.", Severity.HIGH, true)
        Regex("RSA (\\d+)").find(leaf.publicKey)?.groupValues?.get(1)?.toIntOrNull()?.let { if (it < 2048) out += Finding("Clave RSA corta ($it bits)", "Se recomiendan 2048 bits o más.", Severity.MEDIUM, true) }
        if (out.isEmpty()) out += Finding("Certificado correcto", "Confiable, vigente y con el nombre correcto.", Severity.INFO, true)
        return out
    }

    /** Valida que [host] sea un nombre de servidor razonable (sin esquema, ruta ni credenciales). */
    fun normalizeHost(input: String): String? {
        var t = input.trim().removePrefix("https://").removePrefix("http://").substringBefore('/').substringBefore('?')
        if ('@' in t) return null
        t = t.substringBefore(':').lowercase().trimEnd('.')
        if (t.isEmpty() || t.length > 253) return null
        val ascii = runCatching { IDN.toASCII(t) }.getOrNull() ?: return null
        return ascii.takeIf { Regex("^[a-z0-9.-]+$").matches(it) && !it.startsWith('.') && !it.startsWith('-') }
    }

    /**
     * Conecta a https://host:port/ con HttpsURLConnection (HEAD, 8 s), con la validación NORMAL del sistema, y
     * guarda la cadena recibida aunque no sea de confianza (para poder explicar por qué). No se envían datos ni se sigue
     * ninguna redirección; la conexión falla igual que en el navegador si el certificado no es válido.
     */
    fun fetch(host: String, port: Int = 443, timeoutMs: Int = 8_000, now: Long = System.currentTimeMillis()): TlsReport {
        require(port in 1..65535)
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(null as KeyStore?) }
        val system = tmf.trustManagers.filterIsInstance<X509TrustManager>().first()
        var seen: Array<X509Certificate>? = null
        var chainOk = false
        val recorder = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = system.checkClientTrusted(chain, authType)
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) { seen = chain; system.checkServerTrusted(chain, authType); chainOk = true }
            override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers
        }
        val ctx = SSLContext.getInstance("TLS").apply { init(null, arrayOf(recorder), null) }
        var trusted = false
        var error: String? = null
        var protocol: String? = null
        var cipher: String? = null
        val conn = URL("https", host, port, "/").openConnection() as HttpsURLConnection
        try {
            conn.sslSocketFactory = ctx.socketFactory
            conn.instanceFollowRedirects = false
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.requestMethod = "HEAD"
            conn.useCaches = false
            conn.connect()
            trusted = true
            cipher = conn.cipherSuite
            protocol = cipher?.let { if (it.startsWith("TLS_AES") || it.startsWith("TLS_CHACHA")) "TLS 1.3" else "TLS 1.2 o anterior" }
        } catch (e: javax.net.ssl.SSLPeerUnverifiedException) {
            error = "El nombre del servidor no coincide con el certificado."
        } catch (e: SSLException) {
            error = if (e.cause is CertificateException || seen != null) "El sistema no confía en el certificado (emisor desconocido, caducado o autofirmado)." else "Error TLS al negociar la conexión."
        } catch (e: java.net.SocketTimeoutException) {
            error = "El servidor no respondió a tiempo."
        } catch (e: java.net.UnknownHostException) {
            error = "No se encontró el servidor (DNS)."
        } catch (e: java.io.IOException) {
            error = "Error de red."
        } finally {
            conn.disconnect()
        }
        val chain = seen?.map { summarize(it) }.orEmpty()
        trusted = trusted || chainOk
        return TlsReport(host, port, chain, trusted, error, protocol, cipher, assess(host, chain, trusted, error, now))
    }
}
