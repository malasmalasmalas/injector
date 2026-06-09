package io.injector.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.topjohnwu.superuser.Shell
import io.injector.account.AccountReader
import io.injector.common.AccountInfo
import io.injector.common.Constants
import io.injector.common.SpoofGenerator
import io.injector.common.SpoofProfile
import io.injector.magisk.MagiskModuleCreator
import io.injector.ritual.RitualWipe
import io.injector.storage.ProfileStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HomeUiState(
    val profile: SpoofProfile = SpoofProfile(),
    val isRolling: Boolean = false,
    val rollingFields: Map<String, String> = emptyMap(),
    val moduleInstalled: Boolean = false,
    val moduleEnabled: Boolean = false,
    val rootAvailable: Boolean = false,
    val statusMessage: String? = null,
    val showOnboarding: Boolean = false,
    val reinstallEnabled: Boolean = false,
)

class HomeViewModel(app: Application) : AndroidViewModel(app) {

    private val store = ProfileStore(app)
    private val module = MagiskModuleCreator(app)

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private val prefs = app.getSharedPreferences("injector_prefs", android.content.Context.MODE_PRIVATE)

    init {
        viewModelScope.launch {
            val profile = withContext(Dispatchers.IO) { store.load() }
            val installed = withContext(Dispatchers.IO) { module.isInstalled() }
            val enabled = withContext(Dispatchers.IO) { module.isEnabled() }
            val root = withContext(Dispatchers.IO) {
                try {
                    val r = Shell.cmd("id").exec()
                    r.isSuccess && r.out.any { it.contains("uid=0") }
                } catch (_: Throwable) {
                    false
                }
            }
            val firstLaunch = !prefs.getBoolean("onboarding_done", false)
            val reinstallEnabled = prefs.getBoolean("reinstall_enabled", false)
            _state.value = _state.value.copy(
                profile = profile,
                moduleInstalled = installed,
                moduleEnabled = enabled,
                rootAvailable = root,
                showOnboarding = firstLaunch,
                reinstallEnabled = reinstallEnabled,
            )
        }
    }

    fun dismissOnboarding() {
        prefs.edit().putBoolean("onboarding_done", true).apply()
        _state.value = _state.value.copy(showOnboarding = false)
    }

    // ── Reinstall toggle ──────────────────────────────────────

    fun setReinstallEnabled(enabled: Boolean) {
        val pkgs = if (enabled) _state.value.profile.targetPackages else emptyList()
        commitReinstallPackages(pkgs)
        prefs.edit().putBoolean("reinstall_enabled", enabled).apply()
        _state.value = _state.value.copy(reinstallEnabled = enabled)
    }

    // ── Identity randomize ────────────────────────────────────

    fun randomize(brand: String? = null, androidVersion: Int = 0) {
        if (_state.value.isRolling) return
        viewModelScope.launch {
            val context = getApplication<Application>()
            val existing = _state.value.profile

            val target = withContext(Dispatchers.IO) {
                SpoofGenerator.applyTogglePolicy(
                    fresh = SpoofGenerator.generate(context, brand, androidVersion),
                    existing = existing
                )
            }

            _state.value = _state.value.copy(isRolling = true)
            val frames = 12
            for (i in 1..frames) {
                val rolling = mutableMapOf<String, String>()
                rolling["serial"] = SpoofGenerator.randomSerial()
                rolling["androidId"] = SpoofGenerator.randomAndroidId()
                _state.value = _state.value.copy(rollingFields = rolling)
                delay(50L + (i * 5L))
            }

            target.accounts = existing.accounts
            withContext(Dispatchers.IO) { store.save(target) }
            _state.value = _state.value.copy(
                profile = target,
                isRolling = false,
                rollingFields = emptyMap(),
                statusMessage = "Identity randomized — apply or run a ritual to persist"
            )
        }
    }

    // ── Magisk module ─────────────────────────────────────────

    fun applyToModule() {
        val profile = _state.value.profile
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { module.createOrUpdate(profile, profile.targetPackages) }
            val installed = withContext(Dispatchers.IO) { module.isInstalled() }
            val enabled = withContext(Dispatchers.IO) { module.isEnabled() }
            _state.value = _state.value.copy(
                moduleInstalled = installed,
                moduleEnabled = enabled,
                statusMessage = if (ok) "Module updated. Reboot to apply props." else "Failed to write module (root?)"
            )
        }
    }

    fun toggleEnabled() {
        viewModelScope.launch {
            val profile = _state.value.profile
            val newEnabled = !profile.enabled
            val updated = profile.copy().apply { enabled = newEnabled }
            withContext(Dispatchers.IO) {
                if (newEnabled) {
                    module.createOrUpdate(updated, updated.targetPackages)
                    module.enable()
                } else {
                    module.disable()
                }
                store.save(updated)
            }
            val installed = withContext(Dispatchers.IO) { module.isInstalled() }
            val enabled = withContext(Dispatchers.IO) { module.isEnabled() }
            _state.value = _state.value.copy(
                profile = updated,
                moduleInstalled = installed,
                moduleEnabled = enabled,
                statusMessage = if (newEnabled) "Spoofing enabled — reboot to apply"
                else "Spoofing disabled — reboot to remove"
            )
        }
    }

    // ── Random toggles ─────────────────────────────────────────

    fun setRandomToggle(field: String, value: Boolean) {
        val p = _state.value.profile.copy()
        when (field) {
            "model" -> p.randomModel = value
            "brand" -> p.randomBrand = value
            "serial" -> p.randomSerial = value
            "androidId" -> p.randomAndroidId = value
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.save(p) }
            _state.value = _state.value.copy(profile = p)
        }
    }

    // ── Reinstall packages ────────────────────────────────────

    fun setReinstallPackages(packages: List<String>) {
        commitReinstallPackages(packages.distinct())
    }

    // ── Target packages ────────────────────────────────────────

    fun setTargetPackages(packages: List<String>) {
        val profile = _state.value.profile.copy().apply { targetPackages = packages.distinct() }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.save(profile) }
            _state.value = _state.value.copy(profile = profile)
        }
    }

    // ── Override Android version ───────────────────────────────

    fun setOverrideAndroidVersion(version: Int) {
        val profile = _state.value.profile.copy().apply { overrideAndroidVersion = version }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.save(profile) }
            _state.value = _state.value.copy(profile = profile)
        }
    }

    private fun commitReinstallPackages(packages: List<String>) {
        val profile = _state.value.profile.copy().apply { reinstallPackages = packages }
        val accountSet = profile.accounts.associateBy { it.packageName }.toMutableMap()
        val keep = packages.toSet()
        for (pkg in packages) accountSet.getOrPut(pkg) { AccountInfo(packageName = pkg) }
        profile.accounts = accountSet.values.filter { it.packageName in keep }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.save(profile) }
            _state.value = _state.value.copy(profile = profile)
        }
    }

    // ── Account info ───────────────────────────────────────────

    fun updateAccount(info: AccountInfo) {
        val profile = _state.value.profile
        val merged = profile.accounts.filterNot { it.packageName == info.packageName } + info
        val updated = profile.copy(accounts = merged)
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.save(updated) }
            _state.value = _state.value.copy(profile = updated)
        }
    }

    fun refreshAccounts() {
        val profile = _state.value.profile
        viewModelScope.launch {
            _state.value = _state.value.copy(statusMessage = "Reading accounts…")
            val pkgs = profile.reinstallPackages
            val detected = withContext(Dispatchers.IO) { AccountReader.readAll(pkgs) }
            val byPkg = profile.accounts.associateBy { it.packageName }.toMutableMap()
            for (d in detected) {
                val existing = byPkg[d.packageName] ?: AccountInfo(packageName = d.packageName)
                val merged = existing.copy(
                    email = if (existing.email.isNotEmpty()) existing.email else d.email,
                    phone = if (existing.phone.isNotEmpty()) existing.phone else d.phone,
                    userId = if (existing.userId.isNotEmpty()) existing.userId else d.userId,
                    autoDetected = existing.autoDetected || d.autoDetected,
                    lastDetectedAt = if (d.lastDetectedAt > 0) d.lastDetectedAt else existing.lastDetectedAt,
                )
                byPkg[d.packageName] = merged
            }
            val updated = profile.copy(accounts = byPkg.values.toList())
            withContext(Dispatchers.IO) { store.save(updated) }
            _state.value = _state.value.copy(
                profile = updated,
                statusMessage = "Account info refreshed"
            )
        }
    }

    // ── Cache wipe ─────────────────────────────────────────────

    fun wipeCache() {
        val profile = _state.value.profile
        viewModelScope.launch {
            _state.value = _state.value.copy(statusMessage = "Clearing cache…")
            val pkgs = profile.targetPackages.ifEmpty { profile.reinstallPackages }
            val ok = withContext(Dispatchers.IO) {
                RitualWipe.cacheWipe(pkgs)
            }
            _state.value = _state.value.copy(
                statusMessage = if (ok) "Cache cleared for ${pkgs.size} app(s)"
                else "Cache wipe failed (root?)"
            )
        }
    }

    fun clearStatus() {
        _state.value = _state.value.copy(statusMessage = null)
    }
}
