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
 */
class RetryingDataSource(
    private val delegate: DataSource,
    private val maxRetries: Int = DEFAULT_MAX_RETRIES,
    private val retryDelayMs: Long = DEFAULT_RETRY_DELAY_MS,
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
                try {
                    Thread.sleep(retryDelayMs)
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
        const val DEFAULT_MAX_RETRIES = 12
        const val DEFAULT_RETRY_DELAY_MS = 600L
    }
}

class RetryingDataSourceFactory(
    private val delegateFactory: DataSource.Factory,
    private val maxRetries: Int = RetryingDataSource.DEFAULT_MAX_RETRIES,
    private val retryDelayMs: Long = RetryingDataSource.DEFAULT_RETRY_DELAY_MS,
) : DataSource.Factory {
    override fun createDataSource(): DataSource =
        RetryingDataSource(delegateFactory.createDataSource(), maxRetries, retryDelayMs)
}
