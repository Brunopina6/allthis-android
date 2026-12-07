package com.allthis.core.finder

/** Repositorio seguido: «avísame cuando haya una versión nueva». Guarda la última etiqueta vista para no repetir avisos. */
data class FollowedRepo(
    val fullName: String,
    val addedAt: Long,
    val includePrerelease: Boolean = false,
    val lastSeenTag: String? = null,
    val lastSeenPublishedAt: Long? = null,
    /** Etiquetas ya avisadas (las 20 últimas): una etiqueta re-publicada no vuelve a avisar. */
    val notifiedTags: List<String> = emptyList(),
    val etag: String? = null,
    val lastCheckAt: Long? = null,
    val lastError: String? = null,
)

data class FollowCheck(val updated: FollowedRepo, val notify: GhRelease?)

object FollowLogic {
    /** WorkManager no permite menos de 15 min; aquí el mínimo es 6 h para no gastar el límite de GitHub. */
    const val MIN_HOURS = 6
    const val MAX_HOURS = 24 * 7
    val choices = listOf(6, 12, 24, 48, 168)
    private const val KEEP_NOTIFIED = 20

    fun clampHours(h: Int): Int = h.coerceIn(MIN_HOURS, MAX_HOURS)

    private fun moment(r: GhRelease) = r.publishedAt ?: r.createdAt

    /** La publicación más reciente que cuenta (sin borradores; prereleases solo si se pidió). */
    fun newest(releases: List<GhRelease>, includePrerelease: Boolean): GhRelease? =
        releases.filter { !it.draft && (includePrerelease || !it.prerelease) }
            .maxWithOrNull(compareBy<GhRelease> { moment(it) ?: Long.MIN_VALUE }.thenBy { Version.parse(it.tag) })

    /**
     * Decide si hay que avisar. La primera comprobación solo toma referencia (no avisa de lo que ya existía).
     * Nunca avisa dos veces de la misma etiqueta ni retrocede si se borra la última publicación.
     */
    fun check(f: FollowedRepo, releases: List<GhRelease>, now: Long): FollowCheck {
        val base = f.copy(lastCheckAt = now, lastError = null)
        val top = newest(releases, f.includePrerelease) ?: return FollowCheck(base, null)
        if (f.lastSeenTag == null) return FollowCheck(base.copy(lastSeenTag = top.tag, lastSeenPublishedAt = moment(top)), null)
        if (top.tag == f.lastSeenTag || top.tag in f.notifiedTags) return FollowCheck(base, null)
        val lastMoment = f.lastSeenPublishedAt
        val topMoment = moment(top)
        val newer = when {
            topMoment != null && lastMoment != null && topMoment != lastMoment -> topMoment > lastMoment
            else -> Version.parse(top.tag) > Version.parse(f.lastSeenTag)
        }
        if (!newer) return FollowCheck(base, null)
        return FollowCheck(
            base.copy(lastSeenTag = top.tag, lastSeenPublishedAt = topMoment, notifiedTags = (f.notifiedTags + top.tag).distinct().takeLast(KEEP_NOTIFIED)),
            top,
        )
    }
}
