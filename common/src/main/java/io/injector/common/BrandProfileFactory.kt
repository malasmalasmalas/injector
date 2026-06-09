package io.injector.common

import java.util.Random

/**
 * Programmatic random device profile generator for each brand.
 * EVERYTHING is randomized (model, device, incremental, buildId, host, user, etc.)
 * Only the BRAND name and STRUCTURAL FORMAT are kept authentic.
 *
 * Structure per brand:
 *   Samsung  — SM-{A-Z}{3dig}{A-Z}, incr: {code}{2ALPHA}XX{S/U}{dig}{2ALPHA}{dig}
 *   Vivo     — V{4dig}{A/GA/BA}, device: PD{4dig}, incr: compiler{10dig}
 *   Xiaomi   — {4dig}{3ALPHA}{2dig}C, incr: OS{1-2}.0.{N}.0.{4ALPHA}{3ALPHA}
 *   OPPO     — CPH{4dig}, incr: {A-Z}.{2dig}.{A-Z}.{A-Z}{dig}.{4dig}
 *   Realme   — RMX{4dig}, incr: {A-Z}.{2dig}.{A-Z}{dig}.{6dig}
 *   Nubia    — NX{3dig}J, incr: V{dig}.{2dig}.{dig}B{2dig}
 */
object BrandProfileFactory {

    private val rng = Random()

    fun reseed() {
        rng.setSeed(System.nanoTime() xor Thread.currentThread().id)
    }

    // ── Public entry ──────────────────────────────────────────

    fun generateForBrand(brand: String): SpoofProfile {
        reseed()
        return when (brand.lowercase()) {
            "samsung" -> randomSamsung()
            "vivo" -> randomVivo()
            "xiaomi" -> randomXiaomi()
            "oppo" -> randomOppo()
            "realme" -> randomRealme()
            "nubia" -> randomNubia()
            else -> randomSamsung()
        }
    }

    // ── Samsung ───────────────────────────────────────────────
    // Structure: SM-{A-Z}{3dig}{A-Z}
    // Device:    {3-5 random lowercase alphanum}
    // Incr:      {stripped_code}{2ALPHA}XX{S/U}{dig}{2ALPHA}{dig}

    private fun randomSamsung(): SpoofProfile {
        val s1 = randomUpperAlpha(1)
        val num = rng.nextInt(900) + 100
        val s2 = randomUpperAlpha(1)
        val modelCode = "SM-$s1${num}$s2"
        val stripped = "$s1$num$s2"

        val device = randomAlphaNum(rng.nextInt(3) + 3)
        val deviceGlobal = device + randomAlphaNum(rng.nextInt(3) + 2)

        val region = randomUpperAlpha(2)
        val rel = randomUpperAlpha(1)
        val incremental = "$stripped${region}XX${rel}${rng.nextInt(10)}${randomUpperAlpha(2)}${rng.nextInt(10)}"

        val model = modelCode

        return buildProfile(
            brand = "samsung",
            model = model,
            modelCode = modelCode,
            device = device,
            deviceGlobal = deviceGlobal,
            incremental = incremental,
            androidVersion = randomAndroidVersion()
        )
    }

    // ── Vivo ──────────────────────────────────────────────────
    // Structure: V{4dig}{A/GA/BA}
    // Device:    PD{4dig}
    // Incr:      compiler{10dig}

    private fun randomVivo(): SpoofProfile {
        val num = rng.nextInt(9000) + 1000
        val suffix = listOf("A", "GA", "BA").random(rng)
        val modelCode = "V$num$suffix"
        val device = "PD$num"

        val ts = (0 until 10).map { rng.nextInt(10) }.joinToString("")
        val incremental = "compiler$ts"

        val model = modelCode

        return buildProfile(
            brand = "vivo",
            model = model,
            modelCode = modelCode,
            device = device,
            deviceGlobal = device,
            incremental = incremental,
            androidVersion = randomAndroidVersion()
        )
    }

    // ── Xiaomi ────────────────────────────────────────────────
    // Structure: {4dig}{3ALPHA}{2dig}C
    // Device:    random lowercase 4-7 chars
    // Incr:      OS{1-2}.0.{1-15}.0.{4ALPHA}{3ALPHA}

    private fun randomXiaomi(): SpoofProfile {
        val year = rng.nextInt(4) + 21
        val month = rng.nextInt(12) + 1
        val alpha3 = randomUpperAlpha(3)
        val num2 = rng.nextInt(90) + 10
        val modelCode = "${year}${String.format("%02d", month)}${alpha3}${num2}C"

        val device = randomLowerAlpha(rng.nextInt(4) + 4)
        val deviceGlobal = if (rng.nextBoolean()) "${device}_global" else device

        val osMajor = rng.nextInt(2) + 1
        val osMinor = rng.nextInt(15) + 1
        val regionCode = randomUpperAlpha(4)
        val regionSuffix = randomUpperAlpha(3)
        val incremental = "OS$osMajor.0.$osMinor.0.$regionCode$regionSuffix"

        val subBrand = listOf("Xiaomi", "Redmi", "POCO").random(rng)
        val model = modelCode

        return buildProfile(
            brand = subBrand,
            model = model,
            modelCode = modelCode,
            device = device,
            deviceGlobal = deviceGlobal,
            incremental = incremental,
            androidVersion = randomAndroidVersion()
        )
    }

    // ── OPPO ──────────────────────────────────────────────────
    // Structure: CPH{4dig}
    // Device:    OP{3dig}{2ALPHA}{1dig}
    // Incr:      {A-Z}.{2dig}.{A-Z}.{A-Z}{dig}.{4dig}

    private fun randomOppo(): SpoofProfile {
        val num = rng.nextInt(9000) + 1000
        val modelCode = "CPH$num"

        val devNum = rng.nextInt(900) + 100
        val device = "OP${devNum}${randomUpperAlpha(2)}${rng.nextInt(10)}"

        val incremental = "${randomUpperAlpha(1)}.${String.format("%02d", rng.nextInt(20) + 1)}" +
                ".${randomUpperAlpha(1)}.${randomUpperAlpha(1)}${rng.nextInt(3) + 1}" +
                ".${rng.nextInt(9000) + 1000}"

        val model = modelCode

        return buildProfile(
            brand = "OPPO",
            model = model,
            modelCode = modelCode,
            device = device,
            deviceGlobal = device,
            incremental = incremental,
            androidVersion = randomAndroidVersion()
        )
    }

    // ── Realme ────────────────────────────────────────────────
    // Real device sample: RMX5313 (Realme C61, Unisoc T606)
    //   FP: realme/RMX5313/RE60BA:15/AP3A.240905.015.A2/V.R4T2.1772521042:user/release-keys
    //
    // Structure:
    //   modelCode    RMX{4dig}
    //   device       RE{2dig}{2ALPHA}
    //   buildId      AP{1dig}A.{6dig}.{3dig}[.{1ALPHA}{1dig}]   (Pixel/Realme convention)
    //   incremental  V.R{1dig}T{1dig}.{10dig}                    (firmware ver + ms timestamp)
    //   displayId    {modelCode}export_{release}_{1ALPHA}.{2dig}
    //   hardware     real Unisoc/MediaTek/Snapdragon platform codename
    //   host=unknown user=root  (export ROM convention)

    private fun randomRealme(): SpoofProfile {
        val num = rng.nextInt(9000) + 1000
        val modelCode = "RMX$num"

        val device = "RE${rng.nextInt(90) + 10}${randomUpperAlpha(2)}"

        // Build ID — AP{1d}A.{6d}.{3d} with optional .{A}{d} security patch suffix
        val apMajor = rng.nextInt(4) + 1
        val year = rng.nextInt(4) + 22
        val month = rng.nextInt(12) + 1
        val day = rng.nextInt(28) + 1
        val patch = rng.nextInt(99) + 1
        val suffix = if (rng.nextInt(3) == 0)
            ".${randomUpperAlpha(1)}${rng.nextInt(9) + 1}"
        else ""
        val buildId = "AP${apMajor}A." +
                "${String.format("%02d", year)}${String.format("%02d", month)}${String.format("%02d", day)}." +
                "${String.format("%03d", patch)}$suffix"

        // Incremental: V.R{d}T{d}.{10d} — last group is ms timestamp ÷ 1000 ish
        val rNum = rng.nextInt(9) + 1
        val tNum = rng.nextInt(9) + 1
        val tsBuild = (1_700_000_000L + rng.nextInt(150_000_000)).toString()
        val incremental = "V.R${rNum}T${tNum}.$tsBuild"

        // Real Realme platform codenames — Unisoc / MediaTek only
        // (matches Realme C/Narzo/Note budget lineup which dominates ID market)
        val platform = listOf(
            "ums9230_dhaka",  // Unisoc T606 — Realme C61/C63/Narzo N53
            "ums9620",        // Unisoc T7250 — Realme Note 60
            "ums512",         // Unisoc T610 — Realme C30/C31
            "ums9621",        // Unisoc T612
            "mt6877",         // MediaTek Dimensity 920 — Realme 9 Pro+
            "mt6833",         // MediaTek Dimensity 700 — Realme 8 5G
            "mt6781",         // MediaTek Helio G96 — Realme 9i
            "mt6789",         // MediaTek Dimensity 7050 — Realme 11 Pro
            "mt6855",         // MediaTek Dimensity 7020
            "mt6886",         // MediaTek Dimensity 7200 — Realme 11 Pro+
            "mt6768",         // MediaTek Helio G85 — Realme C25/Narzo
            "mt6769",         // MediaTek Helio G80 — Realme C11
        ).random(rng)

        val androidVer = randomAndroidVersion()

        // Display ID: {modelCode}export_{release}_{A}.{2d}
        val displayId = "${modelCode}export_${androidVer}_${randomUpperAlpha(1)}." +
                String.format("%02d", rng.nextInt(99) + 1)

        return buildProfile(
            brand = "realme",
            model = modelCode,
            modelCode = modelCode,
            device = device,
            deviceGlobal = device,
            incremental = incremental,
            androidVersion = androidVer,
            overrideBuildId = buildId,
            overrideHardware = platform,
            overrideBoard = platform,
            overrideHost = "unknown",
            overrideBuildUser = "root",
            overrideDisplayId = displayId,
            overrideBootloader = "unknown",
        )
    }

    // ── Nubia ─────────────────────────────────────────────────
    // Structure: NX{3dig}J
    // Device:    same as model_code
    // Incr:      V{dig}.{2dig}.{dig}B{2dig}

    private fun randomNubia(): SpoofProfile {
        val num = rng.nextInt(900) + 100
        val modelCode = "NX${num}J"
        val device = modelCode

        val incremental = "V${rng.nextInt(3) + 1}" +
                ".${String.format("%02d", rng.nextInt(30) + 1)}" +
                ".${rng.nextInt(5)}B${String.format("%02d", rng.nextInt(20) + 1)}"

        val model = modelCode

        return buildProfile(
            brand = "nubia",
            model = model,
            modelCode = modelCode,
            device = device,
            deviceGlobal = device,
            incremental = incremental,
            androidVersion = randomAndroidVersion()
        )
    }

    // ── Shared builder ────────────────────────────────────────

    private fun buildProfile(
        brand: String,
        model: String,
        modelCode: String,
        device: String,
        deviceGlobal: String,
        incremental: String,
        androidVersion: Int,
        overrideBuildId: String? = null,
        overrideHardware: String? = null,
        overrideBoard: String? = null,
        overrideHost: String? = null,
        overrideBuildUser: String? = null,
        overrideDisplayId: String? = null,
        overrideBootloader: String? = null,
    ): SpoofProfile {
        // buildId: {2ALPHA}{1dig}{ALPHA}.{6dig}.{3dig} — AOSP structure, fully random
        val buildId = overrideBuildId ?: ("${randomUpperAlpha(2)}${rng.nextInt(10)}${randomUpperAlpha(1)}" +
                ".${String.format("%02d", rng.nextInt(26) + 22)}${String.format("%02d", rng.nextInt(12) + 1)}${String.format("%02d", rng.nextInt(28) + 1)}" +
                ".${String.format("%03d", rng.nextInt(999) + 1)}")

        val fingerprint =
            "$brand/$modelCode/$deviceGlobal:$androidVersion/$buildId/$incremental:user/release-keys"

        val secPatch = run {
            val cal = java.util.Calendar.getInstance()
            cal.add(java.util.Calendar.MONTH, -rng.nextInt(12))
            val dayOptions = listOf(1, 5)
            val day = dayOptions.random(rng)
            String.format(
                "%04d-%02d-%02d",
                cal.get(java.util.Calendar.YEAR),
                cal.get(java.util.Calendar.MONTH) + 1,
                day
            )
        }

        val hardware = overrideHardware ?: randomAlphaNum(rng.nextInt(4) + 5)
        val board = overrideBoard ?: randomAlphaNum(rng.nextInt(4) + 5)
        val buildHost = overrideHost ?: (randomLowerAlpha(rng.nextInt(5) + 4) + "-" +
                randomAlphaNum(rng.nextInt(4) + 3))
        val buildUser = overrideBuildUser ?: randomLowerAlpha(rng.nextInt(5) + 4)

        val displayId = overrideDisplayId
            ?: "$modelCode-user $androidVersion $buildId $incremental release-keys"

        val buildDateMs = System.currentTimeMillis() - rng.nextInt(180).toLong() * 86_400_000L
        val buildDateFmt = java.text.SimpleDateFormat(
            "EEE MMM dd HH:mm:ss zzz yyyy", java.util.Locale.US
        ).format(java.util.Date(buildDateMs))
        val buildDateUtc = (buildDateMs / 1000L).toString()

        val serial = randomHex(8).lowercase()
        val androidId = randomHex(16).lowercase()

        return SpoofProfile(
            enabled = true,
            model = model,
            brand = brand,
            manufacturer = brand.lowercase(),
            modelCode = modelCode,
            device = device,
            deviceGlobal = deviceGlobal,
            incremental = incremental,
            fingerprint = fingerprint,
            buildId = buildId,
            androidVersion = androidVersion,
            buildType = "user",
            buildTags = "release-keys",
            securityPatch = secPatch,
            hardware = hardware,
            board = board,
            bootloader = overrideBootloader ?: incremental,
            host = buildHost,
            buildUser = buildUser,
            displayId = displayId,
            buildDate = buildDateFmt,
            buildDateUtc = buildDateUtc,
            serial = serial,
            androidId = androidId,
        )
    }

    // ── Random helpers ────────────────────────────────────────

    private fun randomAndroidVersion(): Int = listOf(12, 13, 14, 15).random(rng)

    private fun randomUpperAlpha(len: Int): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        return (1..len).map { chars[rng.nextInt(chars.length)] }.joinToString("")
    }

    private fun randomLowerAlpha(len: Int): String {
        val chars = "abcdefghijklmnopqrstuvwxyz"
        return (1..len).map { chars[rng.nextInt(chars.length)] }.joinToString("")
    }

    private fun randomAlphaNum(len: Int): String {
        val chars = "abcdefghijklmnopqrstuvwxyz0123456789"
        return (1..len).map { chars[rng.nextInt(chars.length)] }.joinToString("")
    }

    private fun randomHex(len: Int): String {
        val chars = "0123456789ABCDEF"
        return (1..len).map { chars[rng.nextInt(chars.length)] }.joinToString("")
    }

    private fun <T> List<T>.random(rng: Random): T = this[rng.nextInt(this.size)]
}
