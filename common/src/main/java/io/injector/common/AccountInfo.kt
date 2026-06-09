package io.injector.common

import kotlinx.serialization.Serializable

/**
 * Per-app account info attached to a slot. Either auto-detected (root read of
 * the app's shared_prefs / DB) or manually entered by the user. Manual values
 * always win — once user types something, auto-detect leaves it alone.
 */
@Serializable
data class AccountInfo(
    /** Target package this account belongs to (e.g. "com.shopee.id"). */
    var packageName: String = "",
    /** Friendly label for the account (e.g. "Main", "Backup"). User-editable. */
    var label: String = "",
    /** Email or username. May be empty if not detected/entered. */
    var email: String = "",
    /** Phone number. May be empty. */
    var phone: String = "",
    /** Numeric / opaque user id from the app side, if detected. */
    var userId: String = "",
    /** Free-text note (e.g. password hint, marketplace tag). User-only. */
    var note: String = "",
    /** True if any field was filled by AccountReader; false if user-only. */
    var autoDetected: Boolean = false,
    /** Last successful auto-read epoch ms, 0 if never. */
    var lastDetectedAt: Long = 0L,
)
