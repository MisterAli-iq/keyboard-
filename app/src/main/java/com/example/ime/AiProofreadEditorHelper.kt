package com.example.ime

import android.os.Build
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import kotlin.math.abs

/**
 * Reliable, cross-OEM text reading, text replacement, and editor-restart preservation
 * utilities for the (Ai) full-text proofread workflow.
 *
 * Designed to work consistently across strict/custom InputConnections (Samsung One UI,
 * Xiaomi MIUI/HyperOS, Oppo ColorOS, Chromium/WebViews, Jetpack Compose TextFields,
 * WhatsApp, Telegram, Instagram, and older Android versions).
 */
internal object AiProofreadEditorHelper {

    private val CURSOR_READ_STEP_SIZES = intArrayOf(16_000, 4_000, 1_000, 256)
    private const val EXTRACTED_MAX_CHARS = 20_000
    private const val EXTRACTED_MAX_LINES = 200
    private const val SURROUNDING_MAX_CHARS = 16_000

    data class EditorIdentity(
        val packageName: String?,
        val fieldId: Int,
        val inputType: Int
    ) {
        fun isSameEditor(other: EditorIdentity?): Boolean {
            if (other == null) return false
            return packageName == other.packageName &&
                fieldId == other.fieldId &&
                inputType == other.inputType
        }

        companion object {
            fun from(info: EditorInfo?): EditorIdentity? {
                if (info == null) return null
                return EditorIdentity(
                    packageName = info.packageName,
                    fieldId = info.fieldId,
                    inputType = info.inputType
                )
            }
        }
    }

    /**
     * Decides whether an in-flight AI proofread job or active proofread session should survive
     * an `onStartInput` / `onStartInputView` callback.
     *
     * Many OEM keyboards hosts (Samsung One UI, MIUI/HyperOS, ColorOS) and chat/browser apps
     * trigger `onStartInput(restarting = true)` during focus ticks, ActionMode popups, or right
     * after bulk text replacement. Preserving state when restarting on the same editor (or while
     * inside the replacement guard window) stops the AI job and undo/alternatives session from
     * being silently killed mid-flight.
     */
    fun shouldPreserveProofreadStateOnRestart(
        restarting: Boolean,
        previousEditor: EditorIdentity?,
        incomingEditor: EditorIdentity?,
        hasActiveJobOrSession: Boolean,
        isWithinReplaceGuard: Boolean
    ): Boolean {
        if (!hasActiveJobOrSession) return false
        val sameEditor = previousEditor != null && (
            incomingEditor == null || previousEditor.isSameEditor(incomingEditor)
        )
        if (!sameEditor) return false
        return restarting || isWithinReplaceGuard
    }

    /**
     * Reads the full text of the active editor using a multi-strategy cascade:
     * 1. `getExtractedText` with explicit positive `hintMaxChars` / `hintMaxLines`.
     * 2. API 31+ `getSurroundingText(16_000, 16_000, 0)` (single atomic IPC call).
     * 3. Stepped `getTextBeforeCursor` + `getSelectedText` + `getTextAfterCursor`
     *    (`16_000 -> 4_000 -> 1_000 -> 256`) for editors that reject large IPC buffer lengths.
     * 4. Fallback to [fallbackRecentContext] if the editor blocks all cursor/extracted reads.
     */
    fun readAllEditorText(
        ic: InputConnection,
        fallbackRecentContext: String = ""
    ): String {
        val extracted = try {
            val req = ExtractedTextRequest().apply {
                hintMaxChars = EXTRACTED_MAX_CHARS
                hintMaxLines = EXTRACTED_MAX_LINES
            }
            ic.getExtractedText(req, 0)?.text?.toString()
        } catch (_: Throwable) {
            null
        }
        if (!extracted.isNullOrEmpty()) {
            return extracted
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val surrounding = try {
                ic.getSurroundingText(SURROUNDING_MAX_CHARS, SURROUNDING_MAX_CHARS, 0)
                    ?.text
                    ?.toString()
            } catch (_: Throwable) {
                null
            }
            if (!surrounding.isNullOrEmpty()) {
                return surrounding
            }
        }

        val before = safeGetTextBeforeCursor(ic)
        val selected = safeGetSelectedText(ic)
        val after = safeGetTextAfterCursor(ic)
        val combined = before + selected + after
        if (combined.isNotEmpty()) {
            return combined
        }

        return fallbackRecentContext.trim()
    }

    /**
     * Replaces all text in the active editor with [newText].
     *
     * Key cross-device guarantees:
     * - Finishes any active composing span cleanly first.
     * - Measures surrounding lengths safely (API 31+ `getSurroundingText` or stepped cursor reads).
     * - Uses atomic `beginBatchEdit` + `deleteSurroundingText` + `commitText` whenever cursor spans
     *   are readable (avoids triggering OEM ActionMode selection popups).
     * - When cursor queries are blocked by a strict editor, performs `selectAll` **OUTSIDE**
     *   `beginBatchEdit()` before calling `commitText(newText, 1)` (required on Chromium/WebView,
     *   Compose `BasicTextField`, Samsung One UI, and MIUI/HyperOS).
     */
    fun replaceAllEditorText(
        ic: InputConnection,
        newText: String
    ): Boolean {
        return try {
            try {
                ic.finishComposingText()
            } catch (_: Throwable) {
            }

            val spans = readCursorSpanLengths(ic)
            if (spans.hasAny) {
                ic.beginBatchEdit()
                try {
                    ic.finishComposingText()
                    when {
                        spans.selectedLen > 0 && spans.beforeLen == 0 && spans.afterLen == 0 -> {
                            ic.commitText(newText, 1)
                        }
                        else -> {
                            if (spans.selectedLen > 0) {
                                ic.commitText("", 1)
                            }
                            if (spans.beforeLen > 0 || spans.afterLen > 0) {
                                ic.deleteSurroundingText(spans.beforeLen, spans.afterLen)
                            }
                            ic.commitText(newText, 1)
                        }
                    }
                    true
                } finally {
                    try {
                        ic.endBatchEdit()
                    } catch (_: Throwable) {
                    }
                }
            } else {
                // Perform selectAll OUTSIDE beginBatchEdit() so strict WebView / OEM editors apply it
                try {
                    ic.performContextMenuAction(android.R.id.selectAll)
                } catch (_: Throwable) {
                }
                ic.commitText(newText, 1)
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    internal data class CursorSpanLengths(
        val beforeLen: Int,
        val selectedLen: Int,
        val afterLen: Int
    ) {
        val hasAny: Boolean get() = beforeLen > 0 || selectedLen > 0 || afterLen > 0
    }

    internal fun readCursorSpanLengths(ic: InputConnection): CursorSpanLengths {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val surrounding = try {
                ic.getSurroundingText(SURROUNDING_MAX_CHARS, SURROUNDING_MAX_CHARS, 0)
            } catch (_: Throwable) {
                null
            }
            if (surrounding != null) {
                val textLen = surrounding.text.length
                val selStart = surrounding.selectionStart.coerceIn(0, textLen)
                val selEnd = surrounding.selectionEnd.coerceIn(0, textLen)
                val minSel = minOf(selStart, selEnd)
                val maxSel = maxOf(selStart, selEnd)
                val selectedLen = abs(maxSel - minSel)
                val beforeLen = minSel
                val afterLen = (textLen - maxSel).coerceAtLeast(0)
                if (beforeLen > 0 || selectedLen > 0 || afterLen > 0) {
                    return CursorSpanLengths(beforeLen, selectedLen, afterLen)
                }
            }
        }

        val before = safeGetTextBeforeCursor(ic)
        val selected = safeGetSelectedText(ic)
        val after = safeGetTextAfterCursor(ic)
        return CursorSpanLengths(
            beforeLen = before.length,
            selectedLen = selected.length,
            afterLen = after.length
        )
    }

    private fun safeGetTextBeforeCursor(ic: InputConnection): String {
        for (limit in CURSOR_READ_STEP_SIZES) {
            val res = try {
                ic.getTextBeforeCursor(limit, 0)?.toString()
            } catch (_: Throwable) {
                null
            }
            if (res != null) return res
        }
        return ""
    }

    private fun safeGetSelectedText(ic: InputConnection): String {
        return try {
            ic.getSelectedText(0)?.toString().orEmpty()
        } catch (_: Throwable) {
            ""
        }
    }

    private fun safeGetTextAfterCursor(ic: InputConnection): String {
        for (limit in CURSOR_READ_STEP_SIZES) {
            val res = try {
                ic.getTextAfterCursor(limit, 0)?.toString()
            } catch (_: Throwable) {
                null
            }
            if (res != null) return res
        }
        return ""
    }
}
