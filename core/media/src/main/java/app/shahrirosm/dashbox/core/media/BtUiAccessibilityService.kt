package app.shahrirosm.dashbox.core.media

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import app.shahrirosm.dashbox.core.model.AudioSource
import app.shahrirosm.dashbox.core.model.CaptureTier
import app.shahrirosm.dashbox.core.model.PlaybackSnapshot
import app.shahrirosm.dashbox.core.model.TrackIdentity

/**
 * Tier 3 Media Capture (Opt-in Fallback):
 * Scrapes Title/Artist directly from the head unit's stock Bluetooth Music Activity
 * when the ROM neither publishes a MediaSession nor broadcasts MCU intents.
 *
 * Performance & RAM hygiene for 1GB T3 P1:
 * - Immediately ignores all packages except the configured stock BT app.
 * - Throttled to 400ms minimum interval.
 * - Strictly recycles every AccessibilityNodeInfo in try/finally blocks.
 */
class BtUiAccessibilityService : AccessibilityService() {

    private var lastScrapeElapsedMs: Long = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val profile = MediaCaptureBus.activeMcuProfile ?: return
        val targetPkg = profile.stockBtPackage ?: return

        val eventPkg = event.packageName?.toString() ?: return
        if (eventPkg != targetPkg) return

        val now = SystemClock.elapsedRealtime()
        if (now - lastScrapeElapsedMs < SCRAPE_THROTTLE_MS) return
        lastScrapeElapsedMs = now

        val root = rootInActiveWindow ?: return
        try {
            val title = findTextByIds(root, profile.accessibilityTitleViewIds)
            val artist = findTextByIds(root, profile.accessibilityArtistViewIds)

            val resolvedPair = if (!title.isNullOrBlank()) {
                title to artist.orEmpty()
            } else {
                // Heuristic fallback before user configures exact view IDs from uiautomator dump
                scrapeHeuristicTitleArtist(root)
            }

            val finalTitle = resolvedPair?.first?.trim().orEmpty()
            val finalArtist = resolvedPair?.second?.trim().orEmpty()
            if (finalTitle.isBlank()) return

            MediaCaptureBus.publishAccessibility(
                PlaybackSnapshot(
                    source = AudioSource.BLUETOOTH_A2DP,
                    track = TrackIdentity(
                        title = finalTitle,
                        artist = finalArtist,
                        durationMs = 0L
                    ),
                    isPlaying = true,
                    reportedPositionMs = -1L,
                    snapshotElapsedMs = now,
                    captureTier = CaptureTier.ACCESSIBILITY,
                    sourcePackage = targetPkg
                )
            )
        } finally {
            @Suppress("DEPRECATION")
            root.recycle()
        }
    }

    override fun onInterrupt() {
        // No-op
    }

    private fun findTextByIds(root: AccessibilityNodeInfo, viewIds: List<String>): String? {
        for (id in viewIds) {
            val nodes = root.findAccessibilityNodeInfosByViewId(id) ?: continue
            try {
                for (node in nodes) {
                    val text = node.text?.toString()?.trim()
                    if (!text.isNullOrBlank()) return text
                }
            } finally {
                nodes.forEach {
                    @Suppress("DEPRECATION")
                    it.recycle()
                }
            }
        }
        return null
    }

    private fun scrapeHeuristicTitleArtist(root: AccessibilityNodeInfo): Pair<String, String>? {
        val texts = ArrayList<String>(8)
        collectVisibleTexts(root, texts, maxCount = 6, depth = 0)
        val filtered = texts.filter { text ->
            text.length in 2..80 && !text.matches(Regex("""^\d{1,2}:\d{2}$"""))
        }
        if (filtered.isEmpty()) return null
        val title = filtered[0]
        val artist = filtered.getOrElse(1) { "" }
        return title to artist
    }

    private fun collectVisibleTexts(
        node: AccessibilityNodeInfo,
        out: MutableList<String>,
        maxCount: Int,
        depth: Int
    ) {
        if (out.size >= maxCount || depth > 8) return
        val text = node.text?.toString()?.trim()
        if (!text.isNullOrBlank() && node.className?.toString()?.contains("TextView") == true) {
            out.add(text)
        }
        for (i in 0 until node.childCount) {
            if (out.size >= maxCount) break
            val child = node.getChild(i) ?: continue
            try {
                collectVisibleTexts(child, out, maxCount, depth + 1)
            } finally {
                @Suppress("DEPRECATION")
                child.recycle()
            }
        }
    }

    companion object {
        private const val SCRAPE_THROTTLE_MS = 400L
    }
}
