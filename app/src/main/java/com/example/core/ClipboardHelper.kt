package com.example.core

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Build
import android.os.PersistableBundle

object ClipboardHelper {
    const val LEGACY_IS_SENSITIVE_EXTRA = "android.content.extra.IS_SENSITIVE"
    const val AUTO_CLEAR_DELAY_MS = 45_000L

    fun buildClipData(label: String, value: String, isSensitive: Boolean = false): ClipData {
        val clip = ClipData.newPlainText(label, value)
        if (isSensitive) {
            clip.description.extras = PersistableBundle().apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                } else {
                    putBoolean(LEGACY_IS_SENSITIVE_EXTRA, true)
                }
            }
        }
        return clip
    }

    fun isMarkedSensitive(description: ClipDescription?): Boolean {
        val extras = description?.extras ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) ||
                extras.getBoolean(LEGACY_IS_SENSITIVE_EXTRA, false)
        } else {
            extras.getBoolean(LEGACY_IS_SENSITIVE_EXTRA, false)
        }
    }

    fun clearIfMatches(cm: ClipboardManager?, expectedValue: String): Boolean {
        if (cm == null) return false
        val current = runCatching { cm.primaryClip?.getItemAt(0)?.text?.toString() }.getOrNull()
        if (current != expectedValue) return false
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                cm.clearPrimaryClip()
            } else {
                cm.setPrimaryClip(ClipData.newPlainText("", ""))
            }
            true
        }.getOrDefault(false)
    }
}
