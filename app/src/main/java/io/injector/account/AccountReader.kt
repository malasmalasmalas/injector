package io.injector.account

import com.topjohnwu.superuser.Shell
import io.injector.common.AccountInfo

/**
 * Best-effort account info extractor. Reads target apps' shared_prefs files
 * via root shell and grep/sed for plaintext email/phone/userId fields. We do
 * NOT attempt to decrypt encrypted blobs or call AccountManager — almost every
 * target app encrypts its session token, so the only field we can reliably
 * surface is the username/phone the user typed at login (often left in plain
 * sentinel keys for analytics).
 *
 * Output is always best-effort. Any field we can't pin down stays empty so the
 * user can override it manually in the slot editor.
 */
object AccountReader {

    /**
     * Read all known target packages and return AccountInfo per package.
     * Packages not installed are returned with empty fields + autoDetected=false
     * so the UI can still render a manual entry row.
     */
    fun readAll(packages: List<String>): List<AccountInfo> {
        if (!isRoot()) return packages.map { AccountInfo(packageName = it) }
        val now = System.currentTimeMillis()
        return packages.map { pkg ->
            val info = readSingle(pkg) ?: AccountInfo(packageName = pkg)
            if (info.email.isNotEmpty() || info.phone.isNotEmpty() || info.userId.isNotEmpty()) {
                info.autoDetected = true
                info.lastDetectedAt = now
            }
            info
        }
    }

    fun readSingle(pkg: String): AccountInfo? {
        if (!isRoot()) return null
        // Skip packages that aren't installed — `pm path` is the cheapest probe.
        val pathRes = Shell.cmd("pm path $pkg").exec()
        if (!pathRes.isSuccess || pathRes.out.none { it.startsWith("package:") }) {
            return AccountInfo(packageName = pkg)
        }

        val info = AccountInfo(packageName = pkg)
        // Cast a wide net across plausible shared_prefs locations. grep returns
        // matching lines from any XML file under /data/data/$pkg/shared_prefs.
        val prefRoots = listOf(
            "/data/data/$pkg/shared_prefs",
            "/data/user/0/$pkg/shared_prefs",
        )
        for (root in prefRoots) {
            if (!Shell.cmd("[ -d '$root' ]").exec().isSuccess) continue
            // Email — quoted "value=...@..." or name="email" patterns.
            if (info.email.isEmpty()) {
                info.email = grepFirst(
                    root,
                    """value="[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""""
                )?.removeSurroundingQuotedValue().orEmpty()
            }
            // Phone — 8 to 15 digit run, often with country code prefix.
            if (info.phone.isEmpty()) {
                info.phone = grepFirst(
                    root,
                    """name="(phone|mobile|user_phone|loginPhone)"[^>]*value="\+?[0-9]{8,15}""""
                )?.removeSurroundingQuotedValue().orEmpty()
            }
            // userId — common sentinel keys.
            if (info.userId.isEmpty()) {
                info.userId = grepFirst(
                    root,
                    """name="(userid|user_id|uid|userId|loginUserId)"[^>]*value="[0-9A-Za-z_-]+""""
                )?.removeSurroundingQuotedValue().orEmpty()
            }
        }
        return info
    }

    /**
     * Run `grep -hEr` in the given dir, return the first matching captured
     * `value="..."` substring. Returns null if no match. Errors swallowed.
     */
    private fun grepFirst(dir: String, regex: String): String? {
        // -h: no filename, -E: extended regex, -r: recursive, -o: only matching part
        // We pipe through head -n1 to bound output.
        val cmd = "grep -hEro '$regex' '$dir' 2>/dev/null | head -n1"
        val res = Shell.cmd(cmd).exec()
        return res.out.firstOrNull()?.takeIf { it.isNotBlank() }
    }

    /** "value=\"foo\"" → "foo"; everything else returns the raw string. */
    private fun String.removeSurroundingQuotedValue(): String {
        val match = Regex("""value="([^"]+)"""").find(this) ?: return this
        return match.groupValues.getOrNull(1).orEmpty()
    }

    private fun isRoot(): Boolean = try {
        val r = Shell.cmd("id").exec()
        r.isSuccess && r.out.any { it.contains("uid=0") }
    } catch (_: Throwable) {
        false
    }
}
