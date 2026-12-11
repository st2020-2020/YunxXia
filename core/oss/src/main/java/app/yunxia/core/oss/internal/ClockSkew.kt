package app.yunxia.core.oss.internal

import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/**
 * Server-minus-device clock offset. Used by our own signer, and pushed into the SDK's process-wide
 * server-time hook ([sdkHook], normally `DateUtil.setCurrentServerTime`) so SDK-signed requests agree.
 */
internal class ClockSkew(
    private val deviceClock: () -> Long = System::currentTimeMillis,
    private val sdkHook: ((serverTimeMillis: Long) -> Unit)? = null,
    private val sdkOffset: (() -> Long)? = null,
) {
    @Volatile
    var offsetMillis: Long = 0L
        private set

    /** Device time corrected by the learned offset; use for signing. */
    fun now(): Long = deviceClock() + offsetMillis

    fun updateFromServerTime(serverTimeMillis: Long) {
        offsetMillis = serverTimeMillis - deviceClock()
        sdkHook?.invoke(serverTimeMillis)
    }

    fun setOffset(offset: Long) {
        offsetMillis = offset
    }

    /**
     * The SDK fixes skew on its own (and stores it process-wide); mirror its value so
     * [offsetMillis] reports it. Differences below a second are jitter and ignored.
     */
    fun syncFromSdk() {
        val sdk = sdkOffset?.invoke() ?: return
        if (abs(sdk - offsetMillis) > 1_000) offsetMillis = sdk
    }

    companion object {
        private val SERVER_TIME = Regex("<ServerTime>\\s*([^<]+?)\\s*</ServerTime>")

        /**
         * Server time from a RequestTimeTooSkewed error: the body's ServerTime (ISO 8601) if present,
         * else the response Date header (RFC 822). Null if neither parses.
         */
        fun parseServerTime(dateHeader: String?, errorBody: String?): Long? {
            errorBody?.let { body ->
                SERVER_TIME.find(body)?.groupValues?.get(1)?.let { parseIso8601(it) }?.let { return it }
            }
            return dateHeader?.let { parseRfc822(it) }
        }

        fun parseIso8601(s: String): Long? {
            for (p in listOf("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyyMMdd'T'HHmmss'Z'")) {
                try {
                    return utc(p).parse(s.trim())?.time
                } catch (_: ParseException) {
                }
            }
            return null
        }

        fun parseRfc822(s: String): Long? = try {
            utc("EEE, dd MMM yyyy HH:mm:ss 'GMT'").parse(s.trim())?.time
        } catch (_: ParseException) {
            null
        }

        private fun utc(pattern: String) = SimpleDateFormat(pattern, Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }
    }
}
