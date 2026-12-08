package dev.fvlocator.spike

import kotlin.random.Random

/**
 * Plain-text spike protocol. NOT encrypted or authenticated: it exists only to measure
 * delivery and background location behaviour. The real app replaces it with the encrypted format.
 *
 * Request:  FVLQ <id> <mode>                mode: F = fused high accuracy, G = raw GPS
 * Response: FVLR <id> <status> <lat> <lon> <accM> <fixEpochSec> <src> <tookMs> <diag>
 *           status: OK (fix <= 30 s old) | STALE (provider returned an older fix)
 *                   | CACHED (no fix in time, last known used) | NOFIX | NOPERM | LOCOFF
 */
object Protocol {
    const val DATA_PORT: Short = 8901
    private const val REQ = "FVLQ"
    private const val RESP = "FVLR"

    enum class Mode(val code: String) { FUSED("F"), GPS("G") }
    enum class Transport { TEXT, DATA }

    data class Request(val id: String, val mode: Mode)

    fun newId(): String = Random.nextInt(0x1000000).toString(16).padStart(6, '0')

    fun request(id: String, mode: Mode) = "$REQ $id ${mode.code}"

    fun parseRequest(body: String): Request? {
        val p = body.trim().split(' ')
        if (p.size < 2 || p[0] != REQ || !p[1].matches(Regex("[0-9a-f]{6}"))) return null
        val mode = if (p.getOrNull(2) == "G") Mode.GPS else Mode.FUSED
        return Request(p[1], mode)
    }

    fun isResponse(body: String) = body.trim().startsWith("$RESP ")

    fun responseId(body: String): String? = body.trim().split(' ').getOrNull(1)
}
