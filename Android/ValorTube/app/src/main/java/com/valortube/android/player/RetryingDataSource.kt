package com.valortube.android.player

import android.net.Uri
import android.util.Log
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import java.io.IOException

/**
 * Retries transient HTTP 403 responses from googlevideo right after a stream URL
 * is minted. The CDN rejects fresh media URLs for the first couple of seconds
 * before serving them; ExoPlayer treats a 403 as a failed track and immediately
 * excludes higher qualities, so the initial automatic selection cascades all the
 * way down to the lowest stream (144p). Retrying the exact same request here lets
 * the chosen format succeed without the track selector ever seeing an error.
 *
 * Uses exponential backoff: 100ms, 200ms, 400ms, 800ms, 1600ms... (capped at 5s)
 * This recovers faster than fixed 600ms delays while still being gentle on the CDN.
 */
class RetryingDataSource(
    private val delegate: DataSource,
    private val maxRetries: Int = DEFAULT_MAX_RETRIES,
    private val baseDelayMs: Long = DEFAULT_BASE_DELAY_MS,
    private val maxDelayMs: Long = DEFAULT_MAX_DELAY_MS,
) : DataSource {
    override fun addTransferListener(transferListener: TransferListener) {
        delegate.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        var attempt = 0
        val startedAt = android.os.SystemClock.elapsedRealtime()
        while (true) {
            try {
                val length = delegate.open(dataSpec)
                if (attempt > 0) {
                    Log.i(
                        TAG,
                        "recovered after $attempt transient 403 retries in ${android.os.SystemClock.elapsedRealtime() - startedAt}ms " +
                            "(itag=${dataSpec.uri.getQueryParameter("itag")})",
                    )
                }
                return length
            } catch (e: HttpDataSource.InvalidResponseCodeException) {
                if (e.responseCode != 403 || attempt >= maxRetries) throw e
                attempt++
                runCatching { delegate.close() }
                // Exponential backoff: baseDelayMs * 2^(attempt-1), capped at maxDelayMs
                val delay = (baseDelayMs * (1L shl (attempt - 1))).coerceAtMost(maxDelayMs)
                try {
                    Thread.sleep(delay)
                } catch (interrupted: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw IOException("Interrupted while waiting to retry HTTP 403", interrupted)
                }
            }
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = delegate.read(buffer, offset, length)

    override fun getUri(): Uri? = delegate.uri

    override fun getResponseHeaders(): Map<String, List<String>> = delegate.responseHeaders

    override fun close() = delegate.close()

    companion object {
        private const val TAG = "RetryingDataSource"
        const val DEFAULT_MAX_RETRIES = 10  // Reduced from 12 since backoff grows
        const val DEFAULT_BASE_DELAY_MS = 100L  // Start at 100ms
        const val DEFAULT_MAX_DELAY_MS = 5000L  // Cap at 5 seconds
    }
}

class RetryingDataSourceFactory(
    private val delegateFactory: DataSource.Factory,
    private val maxRetries: Int = RetryingDataSource.DEFAULT_MAX_RETRIES,
    private val baseDelayMs: Long = RetryingDataSource.DEFAULT_BASE_DELAY_MS,
    private val maxDelayMs: Long = RetryingDataSource.DEFAULT_MAX_DELAY_MS,
) : DataSource.Factory {
    override fun createDataSource(): DataSource =
        RetryingDataSource(delegateFactory.createDataSource(), maxRetries, baseDelayMs, maxDelayMs)
}
