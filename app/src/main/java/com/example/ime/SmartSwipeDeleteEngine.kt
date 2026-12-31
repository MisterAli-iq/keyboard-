package com.example.ime

import kotlin.math.abs

/**
 * Actions emitted by [SmartSwipeDeleteTracker] based on drag direction (left/right or up/down) and speed.
 */
sealed interface SmartDeleteAction {
    /** Gradual interactive swipe in delete direction: delete one full word cleanly. */
    data object DeleteWord : SmartDeleteAction

    /** High-velocity left flick: automatically delete all text before cursor. */
    data object DeleteAll : SmartDeleteAction

    /** Gradual interactive swipe UP (or reverse right): restore one deleted word cleanly. */
    data object RestoreWord : SmartDeleteAction

    /** High-velocity upward (or reverse right) flick: restore all deleted words completely. */
    data object RestoreAll : SmartDeleteAction

    /** Downward swipe on primary Delete key: select all text in the active input field. */
    data object SelectAll : SmartDeleteAction
}

enum class SwipeSpeedTier {
    SLOW,
    MEDIUM,
    FAST
}

enum class SmartDeleteAxis {
    NONE,
    HORIZONTAL,
    VERTICAL,
    SELECT_ALL
}

data class SmartDeleteHudState(
    val isActive: Boolean = false,
    val direction: Int = 0, // -1 = deleting, +1 = restoring, +2 = selectAll, 0 = idle
    val speedTier: SwipeSpeedTier = SwipeSpeedTier.SLOW,
    val wordsAffectedInGesture: Int = 0,
    val undoAvailableCount: Int = 0,
    val lastWordPreview: String = "",
    val didFullSweep: Boolean = false,
    val customMessage: String? = null
)

/**
 * Bounded LIFO undo stack storing exact deleted word chunks (preserving original spaces & punctuation)
 * so both gradual word-by-word restore and fast/multi-swipe full restore reconstruct the original text accurately.
 * Supports deletions from ANY source: swipe-delete, tap/hold backspace, selecting & deleting, or cutting text.
 */
class SmartDeletedWordsStack(
    private val maxChunks: Int = 200
) {
    private val chunks = ArrayDeque<String>()
    private var coalescingCharChunk = false

    val size: Int
        get() = chunks.size

    val isEmpty: Boolean
        get() = chunks.isEmpty()

    /**
     * Records a single deleted character or grapheme (e.g. from normal Backspace tap or hold repeat).
     * Automatically groups consecutive right-to-left deleted characters into natural word chunks
     * so gradual upward restore brings text back smoothly word-by-word in exact reading order.
     */
    fun recordDeletedChar(deletedGrapheme: String) {
        if (deletedGrapheme.isEmpty()) return
        val isWhitespace = deletedGrapheme.all { it.isWhitespace() }
        if (coalescingCharChunk && chunks.isNotEmpty()) {
            val top = chunks.last()
            val topHasNonWhitespace = top.any { !it.isWhitespace() }
            if (isWhitespace && topHasNonWhitespace) {
                // Word boundary reached (deleted the space before a word): start a new chunk for the preceding word
                chunks.addLast(deletedGrapheme)
            } else {
                // Prepend newly deleted character to the left of the current chunk
                chunks.removeLast()
                chunks.addLast(deletedGrapheme + top)
            }
        } else {
            chunks.addLast(deletedGrapheme)
            coalescingCharChunk = true
        }
        while (chunks.size > maxChunks) {
            chunks.removeFirst()
        }
    }

    fun recordDeletedWord(deletedText: String) {
        if (deletedText.isEmpty()) return
        coalescingCharChunk = false
        chunks.addLast(deletedText)
        while (chunks.size > maxChunks) {
            chunks.removeFirst()
        }
    }

    /**
     * Splits a full deleted text block into exact word chunks from right to left so that:
     * - Gradual upward/reverse swipe restores word-by-word in natural reading order.
     * - Fast or repeated upward/reverse swipe restores the entire original string character-for-character.
     */
    fun recordDeletedAll(fullDeletedText: String): Int {
        if (fullDeletedText.isEmpty()) return 0
        coalescingCharChunk = false
        val pieces = splitIntoWordChunks(fullDeletedText)
        for (i in pieces.lastIndex downTo 0) {
            chunks.addLast(pieces[i])
            while (chunks.size > maxChunks) {
                chunks.removeFirst()
            }
        }
        return pieces.size
    }

    /**
     * Pops the next word chunk to restore, or null if nothing is available to restore.
     */
    fun popWord(): String? {
        coalescingCharChunk = false
        if (chunks.isEmpty()) return null
        return chunks.removeLast()
    }

    /**
     * Pops the next single Unicode grapheme cluster in reading order from the top chunk,
     * keeping the remainder of that chunk on the stack for smooth character-by-character restore.
     */
    fun popChar(): String? {
        coalescingCharChunk = false
        if (chunks.isEmpty()) return null
        val top = chunks.removeLast()
        if (top.isEmpty()) return null
        val len = TextDeletionHelper.leadingGraphemeLength(top).coerceIn(1, top.length)
        val firstGrapheme = top.substring(0, len)
        if (len < top.length) {
            chunks.addLast(top.substring(len))
        }
        return firstGrapheme
    }

    /**
     * Pops and concatenates all remaining deleted chunks in exact restoration order.
     * Returns Pair(restoredText, restoredWordCount).
     */
    fun popAll(): Pair<String, Int> {
        coalescingCharChunk = false
        if (chunks.isEmpty()) return "" to 0
        val count = chunks.size
        val sb = StringBuilder()
        while (chunks.isNotEmpty()) {
            sb.append(chunks.removeLast())
        }
        return sb.toString() to count
    }

    fun exportChunks(): List<String> = chunks.toList()

    fun importChunks(saved: List<String>) {
        coalescingCharChunk = false
        chunks.clear()
        saved.takeLast(maxChunks).forEach { chunk ->
            if (chunk.isNotEmpty()) chunks.addLast(chunk)
        }
    }

    fun clear() {
        coalescingCharChunk = false
        chunks.clear()
    }

    companion object {
        /**
         * Slices [text] into exact word chunks (preserving trailing whitespace/punctuation on each chunk)
         * in reading order (first word at index 0, last word at lastIndex).
         */
        fun splitIntoWordChunks(text: CharSequence): List<String> {
            if (text.isEmpty()) return emptyList()
            val reversed = ArrayList<String>()
            var remainingEnd = text.length
            while (remainingEnd > 0) {
                val slice = text.subSequence(0, remainingEnd)
                val step = TextDeletionHelper.trailingWordLength(slice).coerceIn(1, remainingEnd)
                val start = remainingEnd - step
                reversed.add(text.subSequence(start, remainingEnd).toString())
                remainingEnd = start
            }
            reversed.reverse()
            return reversed
        }
    }
}

/**
 * 2D velocity-, cadence-, and multi-swipe-aware gesture tracker integrated directly into the primary Backspace key:
 *
 * - **Swipe LEFT**: Smooth, deliberate gradual interactive word-by-word deletion (slow drag = calm 64dp / 240ms cadence;
 *   medium drag = smooth 46dp / 145ms glide; fast flick OR swiping left more than once within 1.6s = delete all existing text).
 *   Reversing back RIGHT mid-gesture smoothly restores words without lifting the finger.
 * - **Swipe UP**: Smooth, gradual interactive word-by-word restore of ANY deleted text (slow drag = calm 44dp / 220ms cadence;
 *   medium drag = smooth 32dp / 135ms glide; fast upward flick OR swiping up more than once within 1.6s = restore all deleted text).
 *   Sliding back DOWN mid-gesture smoothly re-deletes word-by-word if you restored past your target.
 * - **Swipe DOWN**: Selects all text in the active input field cleanly once per gesture.
 */
class SmartSwipeDeleteTracker(
    private val densityPxPerDp: Float,
    private val activationDp: Float = 24f,
    private val restoreActivationDp: Float = 20f,
    private val verticalActivationDp: Float = 20f,
    private val selectAllActivationDp: Float = 22f,
    private val slowStepDp: Float = 64f,
    private val mediumStepDp: Float = 46f,
    private val verticalSlowStepDp: Float = 44f,
    private val verticalMediumStepDp: Float = 32f,
    private val reversalGuardDp: Float = 28f,
    private val verticalReversalGuardDp: Float = 26f,
    private val slowMinIntervalMs: Long = 240L,
    private val mediumMinIntervalMs: Long = 145L,
    private val verticalSlowMinIntervalMs: Long = 220L,
    private val verticalMediumMinIntervalMs: Long = 135L,
    private val mediumSpeedThresholdDpPerSec: Float = 580f,
    private val fastSpeedThresholdDpPerSec: Float = 1450f,
    private val verticalMediumSpeedThresholdDpPerSec: Float = 520f,
    private val verticalFastSpeedThresholdDpPerSec: Float = 1380f,
    private val fastMinTravelDp: Float = 72f,
    private val fastRestoreMinTravelDp: Float = 56f,
    private val fastVerticalRestoreMinTravelDp: Float = 68f,
    private val multiSwipeWindowMs: Long = 1600L,
    private val charSlowStepDp: Float = 30f,
    private val charMediumStepDp: Float = 20f,
    private val charSlowMinIntervalMs: Long = 110L,
    private val charMediumMinIntervalMs: Long = 68L,
    private val charVerticalSlowStepDp: Float = 26f,
    private val charVerticalMediumStepDp: Float = 18f,
    private val charVerticalSlowMinIntervalMs: Long = 105L,
    private val charVerticalMediumMinIntervalMs: Long = 65L
) {
    private data class Sample(val xPx: Float, val yPx: Float, val timeMs: Long)

    private var downXPx = 0f
    private var downYPx = 0f
    private var anchorPx = 0f
    private var directionStartPx = 0f
    private var activeAxis = SmartDeleteAxis.NONE
    private var activeDirection = 0 // -1 = deleting, +1 = restoring, +2 = selectAll, 0 = inactive
    private var lastActionTimeMs = 0L
    private var firedFullDeleteInCurrentSweep = false
    private var firedFullRestoreInCurrentSweep = false
    private var lastCompletedSwipeDirection = 0 // -1 = delete, +1 = restore, 0 = none
    private var lastCompletedSwipeTimeMs = 0L
    private val velocitySamples = ArrayDeque<Sample>()

    val isSwiping: Boolean
        get() = activeDirection != 0

    val currentDirection: Int
        get() = activeDirection

    val currentAxis: SmartDeleteAxis
        get() = activeAxis

    var lastSpeedTier: SwipeSpeedTier = SwipeSpeedTier.SLOW
        private set

    fun start(downXPx: Float, timeMs: Long, downYPx: Float = 0f) {
        this.downXPx = downXPx
        this.downYPx = downYPx
        this.anchorPx = downXPx
        this.directionStartPx = downXPx
        this.activeAxis = SmartDeleteAxis.NONE
        this.activeDirection = 0
        this.lastActionTimeMs = 0L
        this.firedFullDeleteInCurrentSweep = false
        this.firedFullRestoreInCurrentSweep = false
        this.lastSpeedTier = SwipeSpeedTier.SLOW
        velocitySamples.clear()
        velocitySamples.addLast(Sample(downXPx, downYPx, timeMs))
    }

    /**
     * Records the end of a pointer gesture so consecutive swipes in the same direction
     * within [multiSwipeWindowMs] cleanly escalate to DeleteAll / RestoreAll.
     */
    fun finish(timeMs: Long) {
        when {
            activeDirection == -1 && !firedFullDeleteInCurrentSweep -> {
                lastCompletedSwipeDirection = -1
                lastCompletedSwipeTimeMs = timeMs
            }
            activeDirection == 1 && !firedFullRestoreInCurrentSweep -> {
                lastCompletedSwipeDirection = 1
                lastCompletedSwipeTimeMs = timeMs
            }
            else -> {
                lastCompletedSwipeDirection = 0
                lastCompletedSwipeTimeMs = 0L
            }
        }
    }

    fun resetMultiSwipeMemory() {
        lastCompletedSwipeDirection = 0
        lastCompletedSwipeTimeMs = 0L
    }

    private fun isConsecutiveSwipe(direction: Int, timeMs: Long): Boolean {
        if (lastCompletedSwipeDirection != direction) return false
        val elapsed = timeMs - lastCompletedSwipeTimeMs
        return elapsed in 0L..multiSwipeWindowMs
    }

    /**
     * Processes a 2D pointer move and returns zero or one [SmartDeleteAction] to execute.
     *
     * @param xPx current pointer X in pixels
     * @param yPx current pointer Y in pixels (defaults to 0f for 1D horizontal tests)
     * @param timeMs monotonic event timestamp in milliseconds
     * @param canRestore whether there are deleted words available to restore right now
     * @param allowWordDeleteRestore when false, only downward swipe Select All is recognized
     */
    fun onMove(
        xPx: Float,
        timeMs: Long,
        canRestore: Boolean,
        yPx: Float = 0f,
        allowWordDeleteRestore: Boolean = true,
        charMode: Boolean = false
    ): SmartDeleteAction? {
        recordSample(xPx, yPx, timeMs)
        val safeDensity = densityPxPerDp.coerceAtLeast(0.5f)

        // Phase 1: Detect primary intent & lock axis cleanly (DOWN = select all, UP = restore, LEFT = delete, RIGHT = restore)
        if (activeAxis == SmartDeleteAxis.NONE) {
            val totalDx = xPx - downXPx
            val totalDy = yPx - downYPx
            val absDx = abs(totalDx)
            val absDy = abs(totalDy)

            val selectAllActivationPx = selectAllActivationDp * safeDensity
            val verticalActivationPx = verticalActivationDp * safeDensity
            val horizontalActivationPx = activationDp * safeDensity
            val restoreActivationPx = restoreActivationDp * safeDensity

            // Downward swipe on Delete key -> select all text cleanly!
            if (totalDy >= selectAllActivationPx && absDy >= absDx * 1.05f) {
                activeAxis = SmartDeleteAxis.SELECT_ALL
                activeDirection = 2
                directionStartPx = downYPx
                anchorPx = yPx
                lastActionTimeMs = timeMs
                lastSpeedTier = SwipeSpeedTier.MEDIUM
                resetMultiSwipeMemory()
                return SmartDeleteAction.SelectAll
            }

            if (!allowWordDeleteRestore) {
                return null
            }

            // Upward swipe on Delete key -> gradual interactive restore (or RestoreAll on fast flick / repeated swipe)!
            if (totalDy <= -verticalActivationPx && absDy >= absDx * 1.05f && canRestore) {
                val repeatRestore = isConsecutiveSwipe(1, timeMs)
                activeAxis = SmartDeleteAxis.VERTICAL
                activeDirection = 1
                directionStartPx = downYPx
                anchorPx = yPx
                lastActionTimeMs = timeMs
                val vSpeed = estimateVerticalSpeedDpPerSec(safeDensity)
                val tier = classifyVerticalSpeed(vSpeed)
                lastSpeedTier = tier
                val travelDp = absDy / safeDensity
                return if (repeatRestore || (tier == SwipeSpeedTier.FAST && travelDp >= fastVerticalRestoreMinTravelDp)) {
                    firedFullRestoreInCurrentSweep = true
                    lastSpeedTier = SwipeSpeedTier.FAST
                    resetMultiSwipeMemory()
                    SmartDeleteAction.RestoreAll
                } else {
                    SmartDeleteAction.RestoreWord
                }
            }

            // Leftward swipe on Delete key -> gradual interactive word deletion (or DeleteAll on fast flick / repeated swipe)!
            if (totalDx <= -horizontalActivationPx && absDx >= absDy) {
                val repeatDelete = isConsecutiveSwipe(-1, timeMs)
                activeAxis = SmartDeleteAxis.HORIZONTAL
                activeDirection = -1
                directionStartPx = downXPx
                anchorPx = xPx
                lastActionTimeMs = timeMs
                val hSpeed = estimateHorizontalSpeedDpPerSec(safeDensity)
                val tier = classifyHorizontalSpeed(hSpeed)
                lastSpeedTier = tier
                val travelDp = absDx / safeDensity
                return if (repeatDelete || (tier == SwipeSpeedTier.FAST && travelDp >= fastMinTravelDp)) {
                    firedFullDeleteInCurrentSweep = true
                    lastSpeedTier = SwipeSpeedTier.FAST
                    resetMultiSwipeMemory()
                    SmartDeleteAction.DeleteAll
                } else {
                    SmartDeleteAction.DeleteWord
                }
            }

            // Rightward swipe when undo words exist -> gradual interactive restore (or RestoreAll on fast flick / repeated swipe)!
            if (totalDx >= restoreActivationPx && absDx >= absDy && canRestore) {
                val repeatRestore = isConsecutiveSwipe(1, timeMs)
                activeAxis = SmartDeleteAxis.HORIZONTAL
                activeDirection = 1
                directionStartPx = downXPx
                anchorPx = xPx
                lastActionTimeMs = timeMs
                val hSpeed = estimateHorizontalSpeedDpPerSec(safeDensity)
                val tier = classifyHorizontalSpeed(hSpeed)
                lastSpeedTier = tier
                val travelDp = absDx / safeDensity
                return if (repeatRestore || (tier == SwipeSpeedTier.FAST && travelDp >= fastRestoreMinTravelDp)) {
                    firedFullRestoreInCurrentSweep = true
                    lastSpeedTier = SwipeSpeedTier.FAST
                    resetMultiSwipeMemory()
                    SmartDeleteAction.RestoreAll
                } else {
                    SmartDeleteAction.RestoreWord
                }
            }

            return null
        }

        return when (activeAxis) {
            SmartDeleteAxis.HORIZONTAL -> processHorizontalMove(xPx, timeMs, canRestore, safeDensity, charMode)
            SmartDeleteAxis.VERTICAL -> processVerticalMove(yPx, timeMs, canRestore, safeDensity, charMode)
            SmartDeleteAxis.SELECT_ALL, SmartDeleteAxis.NONE -> null
        }
    }

    private fun processHorizontalMove(
        xPx: Float,
        timeMs: Long,
        canRestore: Boolean,
        safeDensity: Float,
        charMode: Boolean
    ): SmartDeleteAction? {
        val speedDpPerSec = estimateHorizontalSpeedDpPerSec(safeDensity)
        val speedTier = classifyHorizontalSpeed(speedDpPerSec)
        lastSpeedTier = speedTier

        val deltaFromAnchor = xPx - anchorPx
        val reversalPx = reversalGuardDp * safeDensity

        if (activeDirection == -1) {
            // Reversed to RIGHT (restore direction)
            if (deltaFromAnchor >= reversalPx) {
                activeDirection = 1
                directionStartPx = anchorPx
                anchorPx = xPx
                firedFullDeleteInCurrentSweep = false
                firedFullRestoreInCurrentSweep = false
                if (!canRestore) return null
                lastActionTimeMs = timeMs
                val travelDp = abs(xPx - directionStartPx) / safeDensity
                return if (speedTier == SwipeSpeedTier.FAST && travelDp >= fastRestoreMinTravelDp) {
                    firedFullRestoreInCurrentSweep = true
                    SmartDeleteAction.RestoreAll
                } else {
                    SmartDeleteAction.RestoreWord
                }
            }

            // Continuing LEFT (delete direction)
            val totalSweepDp = abs(xPx - directionStartPx) / safeDensity
            if (speedTier == SwipeSpeedTier.FAST &&
                !firedFullDeleteInCurrentSweep &&
                totalSweepDp >= fastMinTravelDp &&
                deltaFromAnchor < 0f
            ) {
                firedFullDeleteInCurrentSweep = true
                anchorPx = xPx
                lastActionTimeMs = timeMs
                return SmartDeleteAction.DeleteAll
            }

            if (firedFullDeleteInCurrentSweep) {
                if (xPx < anchorPx) anchorPx = xPx
                return null
            }

            val stepDp = if (charMode) {
                if (speedTier == SwipeSpeedTier.SLOW) charSlowStepDp else charMediumStepDp
            } else {
                if (speedTier == SwipeSpeedTier.SLOW) slowStepDp else mediumStepDp
            }
            val stepPx = stepDp * safeDensity
            val minIntervalMs = if (charMode) {
                if (speedTier == SwipeSpeedTier.SLOW) charSlowMinIntervalMs else charMediumMinIntervalMs
            } else {
                if (speedTier == SwipeSpeedTier.SLOW) slowMinIntervalMs else mediumMinIntervalMs
            }
            val elapsedMs = if (lastActionTimeMs == 0L) minIntervalMs else (timeMs - lastActionTimeMs)

            if (deltaFromAnchor <= -stepPx && elapsedMs >= minIntervalMs) {
                anchorPx = xPx
                lastActionTimeMs = timeMs
                return SmartDeleteAction.DeleteWord
            }
            return null
        } else {
            // Currently activeDirection == +1 (restoring RIGHT)
            if (deltaFromAnchor <= -reversalPx) {
                activeDirection = -1
                directionStartPx = anchorPx
                anchorPx = xPx
                firedFullDeleteInCurrentSweep = false
                firedFullRestoreInCurrentSweep = false
                lastActionTimeMs = timeMs
                val travelDp = abs(xPx - directionStartPx) / safeDensity
                return if (speedTier == SwipeSpeedTier.FAST && travelDp >= fastMinTravelDp) {
                    firedFullDeleteInCurrentSweep = true
                    SmartDeleteAction.DeleteAll
                } else {
                    SmartDeleteAction.DeleteWord
                }
            }

            if (!canRestore) {
                if (xPx > anchorPx) anchorPx = xPx
                return null
            }

            val totalSweepDp = abs(xPx - directionStartPx) / safeDensity
            if (speedTier == SwipeSpeedTier.FAST &&
                !firedFullRestoreInCurrentSweep &&
                totalSweepDp >= fastRestoreMinTravelDp &&
                deltaFromAnchor > 0f
            ) {
                firedFullRestoreInCurrentSweep = true
                anchorPx = xPx
                lastActionTimeMs = timeMs
                return SmartDeleteAction.RestoreAll
            }

            if (firedFullRestoreInCurrentSweep) {
                if (xPx > anchorPx) anchorPx = xPx
                return null
            }

            val stepDp = if (charMode) {
                if (speedTier == SwipeSpeedTier.SLOW) charSlowStepDp else charMediumStepDp
            } else {
                if (speedTier == SwipeSpeedTier.SLOW) slowStepDp else mediumStepDp
            }
            val stepPx = stepDp * safeDensity
            val minIntervalMs = if (charMode) {
                if (speedTier == SwipeSpeedTier.SLOW) charSlowMinIntervalMs else charMediumMinIntervalMs
            } else {
                if (speedTier == SwipeSpeedTier.SLOW) slowMinIntervalMs else mediumMinIntervalMs
            }
            val elapsedMs = if (lastActionTimeMs == 0L) minIntervalMs else (timeMs - lastActionTimeMs)

            if (deltaFromAnchor >= stepPx && elapsedMs >= minIntervalMs) {
                anchorPx = xPx
                lastActionTimeMs = timeMs
                return SmartDeleteAction.RestoreWord
            }
            return null
        }
    }

    private fun processVerticalMove(
        yPx: Float,
        timeMs: Long,
        canRestore: Boolean,
        safeDensity: Float,
        charMode: Boolean
    ): SmartDeleteAction? {
        val speedDpPerSec = estimateVerticalSpeedDpPerSec(safeDensity)
        val speedTier = classifyVerticalSpeed(speedDpPerSec)
        lastSpeedTier = speedTier

        val deltaFromAnchor = yPx - anchorPx // negative = UP (restore), positive = DOWN (re-delete)
        val reversalPx = verticalReversalGuardDp * safeDensity

        if (activeDirection == 1) {
            // Currently dragging UP (restoring) -> check reversal DOWN (re-delete)
            if (deltaFromAnchor >= reversalPx) {
                activeDirection = -1
                directionStartPx = anchorPx
                anchorPx = yPx
                firedFullDeleteInCurrentSweep = false
                firedFullRestoreInCurrentSweep = false
                lastActionTimeMs = timeMs
                return SmartDeleteAction.DeleteWord
            }

            if (!canRestore) {
                if (yPx < anchorPx) anchorPx = yPx
                return null
            }

            // Fast upward flick -> restore all remaining deleted words
            val totalSweepDp = abs(yPx - directionStartPx) / safeDensity
            if (speedTier == SwipeSpeedTier.FAST &&
                !firedFullRestoreInCurrentSweep &&
                totalSweepDp >= fastVerticalRestoreMinTravelDp &&
                deltaFromAnchor < 0f
            ) {
                firedFullRestoreInCurrentSweep = true
                anchorPx = yPx
                lastActionTimeMs = timeMs
                return SmartDeleteAction.RestoreAll
            }

            if (firedFullRestoreInCurrentSweep) {
                if (yPx < anchorPx) anchorPx = yPx
                return null
            }

            val stepDp = if (charMode) {
                if (speedTier == SwipeSpeedTier.SLOW) charVerticalSlowStepDp else charVerticalMediumStepDp
            } else {
                if (speedTier == SwipeSpeedTier.SLOW) verticalSlowStepDp else verticalMediumStepDp
            }
            val stepPx = stepDp * safeDensity
            val minIntervalMs = if (charMode) {
                if (speedTier == SwipeSpeedTier.SLOW) charVerticalSlowMinIntervalMs else charVerticalMediumMinIntervalMs
            } else {
                if (speedTier == SwipeSpeedTier.SLOW) verticalSlowMinIntervalMs else verticalMediumMinIntervalMs
            }
            val elapsedMs = if (lastActionTimeMs == 0L) minIntervalMs else (timeMs - lastActionTimeMs)

            if (deltaFromAnchor <= -stepPx && elapsedMs >= minIntervalMs) {
                anchorPx = yPx
                lastActionTimeMs = timeMs
                return SmartDeleteAction.RestoreWord
            }
            return null
        } else {
            // Currently dragging DOWN (re-deleting after upward restore) -> check reversal back UP
            if (deltaFromAnchor <= -reversalPx) {
                activeDirection = 1
                directionStartPx = anchorPx
                anchorPx = yPx
                firedFullDeleteInCurrentSweep = false
                firedFullRestoreInCurrentSweep = false
                if (!canRestore) return null
                lastActionTimeMs = timeMs
                return SmartDeleteAction.RestoreWord
            }

            val stepDp = if (charMode) {
                if (speedTier == SwipeSpeedTier.SLOW) charVerticalSlowStepDp else charVerticalMediumStepDp
            } else {
                if (speedTier == SwipeSpeedTier.SLOW) verticalSlowStepDp else verticalMediumStepDp
            }
            val stepPx = stepDp * safeDensity
            val minIntervalMs = if (charMode) {
                if (speedTier == SwipeSpeedTier.SLOW) charVerticalSlowMinIntervalMs else charVerticalMediumMinIntervalMs
            } else {
                if (speedTier == SwipeSpeedTier.SLOW) verticalSlowMinIntervalMs else verticalMediumMinIntervalMs
            }
            val elapsedMs = if (lastActionTimeMs == 0L) minIntervalMs else (timeMs - lastActionTimeMs)

            if (deltaFromAnchor >= stepPx && elapsedMs >= minIntervalMs) {
                anchorPx = yPx
                lastActionTimeMs = timeMs
                return SmartDeleteAction.DeleteWord
            }
            return null
        }
    }

    private fun classifyHorizontalSpeed(speedDpPerSec: Float): SwipeSpeedTier = when {
        speedDpPerSec >= fastSpeedThresholdDpPerSec -> SwipeSpeedTier.FAST
        speedDpPerSec >= mediumSpeedThresholdDpPerSec -> SwipeSpeedTier.MEDIUM
        else -> SwipeSpeedTier.SLOW
    }

    private fun classifyVerticalSpeed(speedDpPerSec: Float): SwipeSpeedTier = when {
        speedDpPerSec >= verticalFastSpeedThresholdDpPerSec -> SwipeSpeedTier.FAST
        speedDpPerSec >= verticalMediumSpeedThresholdDpPerSec -> SwipeSpeedTier.MEDIUM
        else -> SwipeSpeedTier.SLOW
    }

    private fun recordSample(xPx: Float, yPx: Float, timeMs: Long) {
        velocitySamples.addLast(Sample(xPx, yPx, timeMs))
        while (velocitySamples.size > 5) {
            velocitySamples.removeFirst()
        }
        while (velocitySamples.size > 2 && timeMs - velocitySamples.first().timeMs > 140L) {
            velocitySamples.removeFirst()
        }
    }

    private fun estimateHorizontalSpeedDpPerSec(density: Float): Float {
        if (velocitySamples.size < 2) return 0f
        val first = velocitySamples.first()
        val last = velocitySamples.last()
        val dtMs = (last.timeMs - first.timeMs).coerceAtLeast(1L)
        val dxDp = abs(last.xPx - first.xPx) / density
        return (dxDp * 1000f) / dtMs.toFloat()
    }

    private fun estimateVerticalSpeedDpPerSec(density: Float): Float {
        if (velocitySamples.size < 2) return 0f
        val first = velocitySamples.first()
        val last = velocitySamples.last()
        val dtMs = (last.timeMs - first.timeMs).coerceAtLeast(1L)
        val dyDp = abs(last.yPx - first.yPx) / density
        return (dyDp * 1000f) / dtMs.toFloat()
    }
}
