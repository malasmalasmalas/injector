package io.injector.storage

import android.content.Context
import io.injector.common.SpoofProfile
import java.io.File

/**
 * Persistent JSON store for SpoofProfile.
 * Single file at ${filesDir}/spoof_profile.json
 */
class ProfileStore(context: Context) {
    private val file: File = File(context.filesDir, "spoof_profile.json")

    fun load(): SpoofProfile {
        return try {
            if (!file.exists()) SpoofProfile()
            else SpoofProfile.parse(file.readText())
        } catch (_: Throwable) {
            SpoofProfile()
        }
    }

    fun save(profile: SpoofProfile) {
        try {
            file.writeText(profile.toString())
        } catch (_: Throwable) {
            // best-effort
        }
    }
}
