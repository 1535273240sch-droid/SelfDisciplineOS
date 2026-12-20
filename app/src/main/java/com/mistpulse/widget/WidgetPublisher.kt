package com.mistpulse.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.compose
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Publish directly from the post-commit snapshot, even when no Glance Worker is alive. */
class WidgetPublisher(private val context: Context) {
    private val manager = AppWidgetManager.getInstance(context)
    private val glance = GlanceAppWidgetManager(context)
    private val lock = Mutex()
    private val variants = listOf(
        LargeWidgetReceiver::class.java to MistPulseLargeWidget(),
        CompactWidgetReceiver::class.java to MistPulseCompactWidget(),
    )

    suspend fun refresh(): Boolean = lock.withLock {
        coroutineScope {
            variants.flatMap { (receiver, widget) ->
                manager.getAppWidgetIds(ComponentName(context, receiver)).map { id ->
                    async {
                        try {
                            val glanceId = glance.getGlanceIdBy(id)
                            val options = manager.getAppWidgetOptions(id)
                            val frame = withTimeoutOrNull(5_000) { widget.compose(context, glanceId, options) }
                            if (frame != null) {
                                manager.updateAppWidget(id, frame)
                                return@async true
                            }
                            Log.w("MistPulse", "Widget composition timed out, asking Glance to retry")
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            // A launcher can remove a widget midway through composition.
                            Log.w("MistPulse", "Widget update failed, asking Glance to retry", error)
                        }
                        // A provider can disappear between the ID lookup and the actual fallback.
                        // Keep a failure here local to one ID so siblings still receive their frame.
                        try {
                            if (manager.getAppWidgetInfo(id) != null) {
                                widget.update(context, glance.getGlanceIdBy(id))
                            }
                            true
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            Log.w("MistPulse", "Widget fallback unavailable", error)
                            false
                        }
                    }
                }
            }.awaitAll().all { it }
        }
    }
}
