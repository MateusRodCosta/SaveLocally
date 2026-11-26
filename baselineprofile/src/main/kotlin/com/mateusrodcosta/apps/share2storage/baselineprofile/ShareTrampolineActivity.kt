/*
 *     Copyright (C) 2026 Mateus Rodrigues Costa
 *
 *     This program is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU Affero General Public License as
 *     published by the Free Software Foundation, either version 3 of the
 *     License, or (at your option) any later version.
 *
 *     This program is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU Affero General Public License for more details.
 *
 *     You should have received a copy of the GNU Affero General Public License
 *     along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.mateusrodcosta.apps.share2storage.baselineprofile

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Minimal foreground trampoline activity in the self-instrumenting `:baselineprofile` APK.
 *
 * Starting this activity via `am start -W` brings `:baselineprofile` into the foreground so it can
 * dispatch `ACTION_SEND` / `ACTION_SEND_MULTIPLE` intents carrying [android.os.Parcelable]
 * `EXTRA_STREAM` URIs, [android.content.ClipData], and private
 * [androidx.core.content.FileProvider] URI grants without being stripped by `Intent.toUri(...)` or
 * blocked by Android 14+ Background Activity Launch (BAL) restrictions.
 */
class ShareTrampolineActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dispatchPendingShareIntent()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        dispatchPendingShareIntent()
    }

    private fun dispatchPendingShareIntent() {
        wasInvoked = true
        try {
            consumePendingIntent()?.let(::startActivity)
        } catch (t: Throwable) {
            lastError = t.stackTraceToString()
        } finally {
            finish()
        }
    }

    internal companion object {
        @Volatile
        private var pendingShareIntent: Intent? = null

        @Volatile
        var wasInvoked: Boolean = false
            private set

        @Volatile
        var lastError: String? = null
            private set

        fun prepareLaunch(intent: Intent) {
            wasInvoked = false
            lastError = null
            pendingShareIntent = intent
        }

        private fun consumePendingIntent(): Intent? {
            val intent = pendingShareIntent
            pendingShareIntent = null
            return intent
        }
    }
}
