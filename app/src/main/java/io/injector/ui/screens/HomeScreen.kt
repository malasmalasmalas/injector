package io.injector.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Cached
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.injector.apps.InstalledApp
import io.injector.apps.InstalledAppsReader
import io.injector.common.AccountInfo
import io.injector.common.Constants
import io.injector.common.SpoofProfile
import io.injector.ritual.RitualMode
import io.injector.ui.HomeUiState
import io.injector.ui.HomeViewModel
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(viewModel: HomeViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    val snackbarHost = remember { SnackbarHostState() }
    val context = androidx.compose.ui.platform.LocalContext.current

    var brandPickerOpen by remember { mutableStateOf(false) }
    var editAccountOpen by remember { mutableStateOf<AccountInfo?>(null) }
    var appPickerOpen by remember { mutableStateOf(false) }
    var targetPickerOpen by remember { mutableStateOf(false) }
    var keywordAddOpen by remember { mutableStateOf(false) }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let {
            snackbarHost.showSnackbar(it)
            viewModel.clearStatus()
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        "Injector",
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.5.sp
                    )
                },
                actions = {
                    IconButton(onClick = { /* TODO settings */ }) {
                        Icon(Icons.Outlined.Settings, contentDescription = "Settings")
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHost) },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                ReinstallAppsCard(
                    profile = state.profile,
                    reinstallEnabled = state.reinstallEnabled,
                    accounts = state.profile.accounts,
                    onToggleReinstall = viewModel::setReinstallEnabled,
                    onSelectClick = { appPickerOpen = true },
                    onAccountClick = { pkg ->
                        val info = state.profile.accounts.firstOrNull { it.packageName == pkg }
                            ?: AccountInfo(packageName = pkg)
                        editAccountOpen = info
                    },
                    onDetectAccounts = viewModel::refreshAccounts,
                    onWipeCache = viewModel::wipeCache,
                )
            }
            item {
                TargetAppsCard(
                    targetPackages = state.profile.targetPackages,
                    onSelectClick = { targetPickerOpen = true },
                    onQuickAdd = { keywordAddOpen = true },
                )
            }
            item { StatusCard(state) }
            item {
                ActionsCard(
                    isRolling = state.isRolling,
                    spoofEnabled = state.profile.enabled,
                    onRandomize = { brandPickerOpen = true },
                    onApply = viewModel::applyToModule,
                    onToggleEnabled = viewModel::toggleEnabled,
                )
            }
            item {
                RitualLauncherCard { mode ->
                    val intent = android.content.Intent(context, io.injector.ui.RitualActivity::class.java).apply {
                        putExtra(RitualMode.EXTRA_MODE, mode.name)
                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }
            }
            item { BuildInfoCard(state.profile) }
            item { IdentifierCard(state.profile, state.rollingFields, state.isRolling) }
            item { ToggleCard(state.profile, viewModel::setRandomToggle) }
            item { CoverageCard() }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }

    if (brandPickerOpen) {
        BrandPickerDialog(
            initialVersion = state.profile.overrideAndroidVersion,
            onDismiss = { brandPickerOpen = false },
            onPick = { brand, version ->
                brandPickerOpen = false
                if (version != state.profile.overrideAndroidVersion) {
                    viewModel.setOverrideAndroidVersion(version)
                }
                viewModel.randomize(brand, version)
            }
        )
    }

    if (appPickerOpen) {
        AppPickerDialog(
            title = "Reinstall Apps",
            initialSelected = state.profile.reinstallPackages.toSet(),
            onDismiss = { appPickerOpen = false },
            onSave = { pkgs ->
                viewModel.setReinstallPackages(pkgs.toList())
                appPickerOpen = false
            }
        )
    }

    if (targetPickerOpen) {
        AppPickerDialog(
            title = "Target Apps",
            initialSelected = state.profile.targetPackages.toSet(),
            onDismiss = { targetPickerOpen = false },
            onSave = { pkgs ->
                viewModel.setTargetPackages(pkgs.toList())
                targetPickerOpen = false
            }
        )
    }

    if (keywordAddOpen) {
        KeywordAddDialog(
            currentPackages = state.profile.targetPackages,
            onDismiss = { keywordAddOpen = false },
            onSave = { pkgs ->
                viewModel.setTargetPackages(pkgs)
                keywordAddOpen = false
            }
        )
    }

    editAccountOpen?.let { info ->
        AccountEditorDialog(
            info = info,
            onDismiss = { editAccountOpen = null },
            onSave = { updated ->
                viewModel.updateAccount(updated)
                editAccountOpen = null
            }
        )
    }

    if (state.showOnboarding) {
        OnboardingDialog(
            onDismiss = { viewModel.dismissOnboarding() },
            onConfirmReinstall = { enabled ->
                viewModel.setReinstallEnabled(enabled)
                viewModel.dismissOnboarding()
            }
        )
    }
}

// ─────────────────── Status Card ───────────────────

@Composable
private fun StatusCard(state: HomeUiState) {
    SectionCard(title = "Status", icon = Icons.Outlined.Shield) {
        StatusRow(
            "Root access",
            if (state.rootAvailable) "GRANTED" else "MISSING",
            ok = state.rootAvailable
        )
        StatusRow(
            "Magisk module",
            when {
                !state.moduleInstalled -> "NOT INSTALLED"
                !state.moduleEnabled -> "DISABLED"
                else -> "ACTIVE"
            },
            ok = state.moduleInstalled && state.moduleEnabled
        )
        StatusRow(
            "Spoofing",
            if (state.profile.enabled) "ENABLED" else "DISABLED",
            ok = state.profile.enabled
        )
        val targetSummary = remember(state.profile.targetPackages) {
            val pkgs = state.profile.targetPackages
            if (pkgs.isEmpty()) "none set" else "${pkgs.size} app(s)"
        }
        StatusRow(
            "Targets",
            targetSummary,
            ok = state.profile.targetPackages.isNotEmpty()
        )
    }
}

@Composable
private fun StatusRow(label: String, value: String, ok: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        AssistChip(
            onClick = {},
            label = { Text(value, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = {
                Icon(
                    if (ok) Icons.Outlined.CheckCircle else Icons.Outlined.Warning,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (ok) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error
                )
            },
            colors = AssistChipDefaults.assistChipColors(
                containerColor = if (ok)
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                else
                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
            )
        )
    }
}

// ─────────────────── Actions Card ───────────────────

@Composable
private fun ActionsCard(
    isRolling: Boolean,
    spoofEnabled: Boolean,
    onRandomize: () -> Unit,
    onApply: () -> Unit,
    onToggleEnabled: () -> Unit,
) {
    SectionCard(title = "Actions", icon = Icons.Outlined.Bolt) {
        Button(
            onClick = onRandomize,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessLow
                    )
                ),
            enabled = !isRolling,
            shape = MaterialTheme.shapes.large,
        ) {
            AnimatedContent(
                targetState = isRolling,
                transitionSpec = {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                },
                label = "randomize_label",
            ) { rolling ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (rolling) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text("Rolling…", style = MaterialTheme.typography.labelLarge)
                    } else {
                        Icon(
                            Icons.Outlined.Casino,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text("Randomize Identity", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        FilledTonalButton(
            onClick = onApply,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = MaterialTheme.shapes.large,
        ) {
            Icon(
                Icons.Outlined.Cloud,
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.IconSize)
            )
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text("Apply to Magisk Module")
        }
        Spacer(Modifier.height(4.dp))
        OutlinedButton(
            onClick = onToggleEnabled,
            modifier = Modifier.fillMaxWidth().height(46.dp),
            shape = MaterialTheme.shapes.large,
        ) {
            Crossfade(
                targetState = spoofEnabled,
                label = "spoof_toggle",
                animationSpec = tween(180),
            ) { enabled ->
                Text(if (enabled) "Disable Spoofing" else "Enable Spoofing")
            }
        }
    }
}

// ─────────────────── Coverage Card ───────────────────

@Composable
private fun CoverageCard() {
    var expanded by remember { mutableStateOf(false) }
    SectionCard(title = "What's Spoofed", icon = Icons.Outlined.Fingerprint) {
        Text(
            "Tap to view full coverage",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = { expanded = !expanded }) {
            Crossfade(
                targetState = expanded,
                label = "coverage_toggle",
                animationSpec = tween(180),
            ) { open ->
                Text(if (open) "Hide details" else "Show details")
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(220)) + expandVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            ),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(180)),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CoverageGroup(
                    "Build identity (system.prop)",
                    listOf(
                        "ro.product.model / brand / manufacturer / device / name",
                        "ro.product.* across system / vendor / odm / product / system_ext",
                        "ro.build.fingerprint / id / incremental / display.id",
                        "ro.build.version.release / security_patch",
                        "ro.hardware / ro.product.board (XKatrina random)",
                        "ro.bootloader (= incremental, OEM-style)",
                        "ro.build.host / user / date / date.utc",
                    )
                )
                CoverageGroup(
                    "Identifiers (Magisk)",
                    listOf(
                        "ro.serialno / ro.boot.serialno (system.prop)",
                        "Settings.Secure ANDROID_ID per-target package (service.sh sed)",
                    )
                )
                CoverageGroup(
                    "Wipe (RitualWipe)",
                    listOf(
                        "pm clear + force-stop target apps",
                        "Internal data dirs (databases, shared_prefs, files, cache)",
                        "External storage (Android/data, obb, media)",
                        "AppsFlyer, Firebase IID, Google Ad ID, AppSetID",
                        "GMS / Play install_referrer.db, Settings.Secure advertising_id",
                        "settings_ssaid.xml — full SSAID reset",
                    )
                )
            }
        }
    }
}

@Composable
private fun CoverageGroup(title: String, items: List<String>) {
    Column(modifier = Modifier.padding(top = 8.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(4.dp))
        items.forEach { item ->
            Row(modifier = Modifier.padding(vertical = 1.dp)) {
                Text("• ", color = MaterialTheme.colorScheme.primary)
                Text(
                    item,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

// ─────────────────── Build Info Card ───────────────────

@Composable
private fun BuildInfoCard(profile: SpoofProfile) {
    SectionCard(title = "Build Info", icon = Icons.Outlined.Memory) {
        InfoLine("Model", profile.model)
        InfoLine("Brand", profile.brand)
        InfoLine("Manufacturer", profile.manufacturer)
        InfoLine("Device", profile.device)
        InfoLine("Fingerprint", profile.fingerprint, mono = true)
        InfoLine("Android", if (profile.androidVersion > 0) profile.androidVersion.toString() else "")
        InfoLine("Build ID", profile.buildId, mono = true)
        InfoLine("Incremental", profile.incremental, mono = true)
        InfoLine("Security Patch", profile.securityPatch, mono = true)
    }
}

// ─────────────────── Identifier Card ───────────────────

@Composable
private fun IdentifierCard(
    profile: SpoofProfile,
    rolling: Map<String, String>,
    isRolling: Boolean
) {
    SectionCard(title = "Identifiers", icon = Icons.Outlined.Storage) {
        AnimatedField("Serial", rolling["serial"] ?: profile.serial, isRolling)
        AnimatedField("Android ID", rolling["androidId"] ?: profile.androidId, isRolling)
    }
}

// ─────────────────── Toggle Card ───────────────────

@Composable
private fun ToggleCard(
    profile: SpoofProfile,
    onChange: (String, Boolean) -> Unit,
) {
    SectionCard(title = "Random Toggles", icon = Icons.Outlined.Tune) {
        Text(
            "ON = field is freshly randomized each time. OFF = keep current value.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        ToggleRow("Random Model", profile.randomModel) { onChange("model", it) }
        ToggleRow("Random Brand", profile.randomBrand) { onChange("brand", it) }
        ToggleRow("Random Serial", profile.randomSerial) { onChange("serial", it) }
        ToggleRow("Random Android ID", profile.randomAndroidId) { onChange("androidId", it) }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

// ─────────────────── Reinstall Apps Card ───────────────────

@Composable
private fun ReinstallAppsCard(
    profile: SpoofProfile,
    reinstallEnabled: Boolean,
    accounts: List<AccountInfo>,
    onToggleReinstall: (Boolean) -> Unit,
    onSelectClick: () -> Unit,
    onAccountClick: (String) -> Unit,
    onDetectAccounts: () -> Unit,
    onWipeCache: () -> Unit,
) {
    SectionCard(title = "Backup & Reinstall", icon = Icons.Outlined.Apps) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    if (reinstallEnabled) "${profile.reinstallPackages.size} app(s) selected"
                    else "Reinstall disabled",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    if (reinstallEnabled) "Apps will be backed up, uninstalled, then reinstalled after reboot."
                    else "Wipe-only mode — no APK backup.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = reinstallEnabled,
                onCheckedChange = onToggleReinstall,
            )
        }
        AnimatedVisibility(visible = reinstallEnabled) {
            Column {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = onSelectClick,
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            Icons.Outlined.Apps,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text("Select")
                    }
                    OutlinedButton(
                        onClick = onWipeCache,
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            Icons.Outlined.Cached,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text("Cache")
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDetectAccounts) {
                        Icon(
                            Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Detect accounts", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Spacer(Modifier.height(6.dp))
                val selected = profile.reinstallPackages
                val accountByPkg = remember(accounts) { accounts.associateBy { it.packageName } }
                AnimatedContent(
                    targetState = selected.isEmpty(),
                    transitionSpec = {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                    },
                    label = "reinstall_state",
                ) { empty ->
                    if (empty) {
                        Text(
                            "No apps selected — brand rituals will run in identity-only mode.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Column(modifier = Modifier.animateContentSize()) {
                            selected.forEach { pkg ->
                                ReinstallAppRow(
                                    pkg = pkg,
                                    account = accountByPkg[pkg],
                                    onAccount = { onAccountClick(pkg) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReinstallAppRow(
    pkg: String,
    account: AccountInfo?,
    onAccount: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val (label, icon) = remember(pkg) { resolveAppMeta(context, pkg) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            ),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    androidx.compose.foundation.Image(
                        bitmap = icon,
                        contentDescription = null,
                        modifier = Modifier.size(36.dp)
                    )
                } else {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(36.dp),
                    ) {}
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        pkg,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val accountSummary = remember(account) {
                        listOfNotNull(
                            account?.label?.takeIf { it.isNotEmpty() },
                            account?.email?.takeIf { it.isNotEmpty() },
                            account?.phone?.takeIf { it.isNotEmpty() },
                            account?.userId?.takeIf { it.isNotEmpty() }?.let { "id=$it" },
                        ).joinToString(" · ")
                    }
                    if (accountSummary.isNotEmpty()) {
                        Text(
                            "account: $accountSummary",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.padding(start = 46.dp, top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                TextButton(
                    onClick = onAccount,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                ) {
                    Icon(
                        Icons.Outlined.AccountCircle,
                        contentDescription = "Account",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Account", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

private fun resolveAppLabel(context: android.content.Context, pkg: String): String {
    return try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Throwable) {
        pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
    }
}

private fun resolveAppMeta(
    context: android.content.Context,
    pkg: String
): Pair<String, androidx.compose.ui.graphics.ImageBitmap?> {
    return try {
        val pm = context.packageManager
        val info = pm.getApplicationInfo(pkg, 0)
        val label = pm.getApplicationLabel(info).toString()
        val drawable = pm.getApplicationIcon(info)
        val bmp = drawableToBitmap(drawable)
        label to bmp
    } catch (_: Throwable) {
        resolveAppLabel(context, pkg) to null
    }
}

private fun drawableToBitmap(d: android.graphics.drawable.Drawable): androidx.compose.ui.graphics.ImageBitmap {
    if (d is android.graphics.drawable.BitmapDrawable && d.bitmap != null) {
        return d.bitmap.asImageBitmap()
    }
    val size = 96
    val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    d.setBounds(0, 0, size, size)
    d.draw(canvas)
    return bmp.asImageBitmap()
}

// ─────────────────── Account editor dialog ───────────────────

@Composable
private fun AccountEditorDialog(
    info: AccountInfo,
    onDismiss: () -> Unit,
    onSave: (AccountInfo) -> Unit,
) {
    var label by remember { mutableStateOf(info.label) }
    var email by remember { mutableStateOf(info.email) }
    var phone by remember { mutableStateOf(info.phone) }
    var userId by remember { mutableStateOf(info.userId) }
    var note by remember { mutableStateOf(info.note) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val pkgLabel = remember(info.packageName) { resolveAppLabel(context, info.packageName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text("Edit account — $pkgLabel", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label (e.g. Main, Backup)") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email / username") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = userId,
                    onValueChange = { userId = it },
                    label = { Text("User ID") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note") },
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    info.copy(
                        label = label,
                        email = email,
                        phone = phone,
                        userId = userId,
                        note = note,
                    )
                )
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

// ─────────────────── Building blocks ───────────────────

@Composable
private fun SectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            ),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp).padding(6.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
            )
            content()
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String, mono: Boolean = false, maxChars: Int = 80) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(
            label,
            modifier = Modifier.padding(end = 8.dp).width(140.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value.take(maxChars).ifEmpty { "—" },
            style = MaterialTheme.typography.bodySmall,
            fontFamily = if (mono) FontFamily.Monospace else null,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun AnimatedField(label: String, value: String, isRolling: Boolean, maxChars: Int = 80) {
    val rollingAlpha by animateFloatAsState(
        targetValue = if (isRolling) 1f else 0f,
        animationSpec = tween(180),
        label = "rolling"
    )
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(
            label,
            modifier = Modifier.padding(end = 8.dp).width(140.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value.take(maxChars).ifEmpty { "—" },
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = if (rollingAlpha > 0f)
                MaterialTheme.colorScheme.primary
            else
                MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

// ─────────────────── Brand picker dialog ───────────────────

@Composable
private fun BrandPickerDialog(
    initialVersion: Int,
    onDismiss: () -> Unit,
    onPick: (String?, Int) -> Unit,
) {
    var selectedVersion by remember { mutableStateOf(initialVersion) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text("Pick a brand", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Android version (0 = random):",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val versions = listOf(0, 12, 13, 14, 15)
                    versions.forEach { v ->
                        FilterChip(
                            selected = selectedVersion == v,
                            onClick = { selectedVersion = v },
                            label = { Text(if (v == 0) "Random" else "Android $v") },
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                HorizontalDivider()
                Spacer(Modifier.height(4.dp))
                BrandRow("Random", "Pick from any brand") { onPick(null, selectedVersion) }
                BrandRow("Samsung", "Galaxy S/A/Note series") { onPick("samsung", selectedVersion) }
                BrandRow("Vivo", "Vivo / iQOO") { onPick("vivo", selectedVersion) }
                BrandRow("Xiaomi", "Mi, Redmi, POCO") { onPick("xiaomi", selectedVersion) }
                BrandRow("OPPO", "CPH-series") { onPick("oppo", selectedVersion) }
                BrandRow("Realme", "RMX-series") { onPick("realme", selectedVersion) }
                BrandRow("Nubia", "NX-series") { onPick("nubia", selectedVersion) }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun BrandRow(name: String, sub: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            Text(
                sub,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ─────────────────── App picker dialog ───────────────────

@Composable
private fun AppPickerDialog(
    title: String = "Select Apps",
    initialSelected: Set<String>,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(initialSelected) }
    var includeSystem by remember { mutableStateOf(false) }

    val apps by produceState<List<InstalledApp>?>(null, includeSystem) {
        value = null
        value = withContext(kotlinx.coroutines.Dispatchers.IO) {
            InstalledAppsReader.readAll(context, includeSystem = includeSystem)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = {
            Column {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(
                    "${selected.size} selected",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search by name or pkg") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Show system apps",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = includeSystem,
                        onCheckedChange = { includeSystem = it }
                    )
                }
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 6.dp),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                )
                AnimatedContent(
                    targetState = apps,
                    transitionSpec = {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                    },
                    label = "app_picker_state",
                ) { list ->
                    if (list == null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(strokeWidth = 2.dp)
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "Reading installed apps…",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        val q = query.trim().lowercase()
                        val filtered = if (q.isEmpty()) list else list.filter {
                            it.label.lowercase().contains(q) || it.pkg.lowercase().contains(q)
                        }
                        if (filtered.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "No matches",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.height(380.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                items(filtered, key = { it.pkg }) { app ->
                                    val isSelected = app.pkg in selected
                                    Surface(
                                        onClick = {
                                            selected = if (isSelected)
                                                selected - app.pkg
                                            else
                                                selected + app.pkg
                                        },
                                        color = if (isSelected)
                                            MaterialTheme.colorScheme.primaryContainer
                                        else
                                            MaterialTheme.colorScheme.surface,
                                        shape = MaterialTheme.shapes.small,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(8.dp),
                                        ) {
                                            Checkbox(
                                                checked = isSelected,
                                                onCheckedChange = null,
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            if (app.icon != null) {
                                                androidx.compose.foundation.Image(
                                                    bitmap = app.icon,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(28.dp)
                                                )
                                            } else {
                                                Surface(
                                                    shape = MaterialTheme.shapes.small,
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                    modifier = Modifier.size(28.dp),
                                                ) {}
                                            }
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    app.label,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    app.pkg,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(selected) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

// ─────────────────── Target Apps Card ───────────────────

@Composable
private fun TargetAppsCard(
    targetPackages: List<String>,
    onSelectClick: () -> Unit,
    onQuickAdd: () -> Unit,
) {
    SectionCard(title = "Target Apps", icon = Icons.Outlined.Shield) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "${targetPackages.size} app(s) targeted",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    "Apps to wipe & spoof during ritual. Tap Quick Add for keyword search, " +
                        "or Select to pick from installed apps.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = onQuickAdd,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text("Quick Add")
            }
            FilledTonalButton(
                onClick = onSelectClick,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Outlined.Apps, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text("Select")
            }
        }
        if (targetPackages.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            targetPackages.forEach { pkg ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                ) {
                    Text(
                        pkg,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

// ─────────────────── Onboarding Dialog ───────────────────

@Composable
private fun OnboardingDialog(
    onDismiss: () -> Unit,
    onConfirmReinstall: (Boolean) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text("Welcome to Injector", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "This tool lets you spoof device identity to reset app fingerprints. " +
                        "First, set up your targets:",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "1. Add target apps (the apps you want to reset identity for)",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "2. Select reinstall apps (apps to backup & auto-reinstall after reboot)",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "3. Pick a brand & Android version to generate a new device identity",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "4. Run a brand ritual to apply everything",
                    style = MaterialTheme.typography.bodySmall,
                )
                HorizontalDivider()
                Text(
                    "Enable APK reinstall?",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    "If enabled, target apps will be backed up, uninstalled, " +
                        "and reinstalled with Play Store attribution after reboot. " +
                        "Disable for wipe-only mode.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Button(
                        onClick = { onConfirmReinstall(true) },
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Text("Enable")
                    }
                    OutlinedButton(
                        onClick = { onConfirmReinstall(false) },
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Text("Disable")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Later") }
        }
    )
}

// ─────────────────── Keyword Add Dialog ───────────────────

@Composable
private fun KeywordAddDialog(
    currentPackages: List<String>,
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit,
) {
    var keyword by remember { mutableStateOf("") }
    var resolvedPackages by remember { mutableStateOf<List<String>>(emptyList()) }
    var selected by remember(currentPackages) { mutableStateOf(currentPackages.toMutableSet()) }

    fun doResolve() {
        val lower = keyword.trim().lowercase()
        val static = io.injector.common.TargetKeywordMap.resolveStatic(lower)
        resolvedPackages = if (static.isNotEmpty()) static
        else if (lower.isNotEmpty()) listOf(lower) else emptyList()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text("Quick Add by Keyword", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Type a keyword (e.g. tiktok, shopee, lazada, dana) to resolve matching package names, or type a full package name directly.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = keyword,
                    onValueChange = {
                        keyword = it
                        doResolve()
                    },
                    label = { Text("Keyword or package name") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (resolvedPackages.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Resolved: ${resolvedPackages.size} package(s)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    resolvedPackages.forEach { pkg ->
                        val isSel = pkg in selected
                        Surface(
                            onClick = {
                                selected = (if (isSel) selected - pkg else selected + pkg).toMutableSet()
                            },
                            color = if (isSel) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surface,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(8.dp),
                            ) {
                                Checkbox(checked = isSel, onCheckedChange = null)
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    pkg,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                        }
                    }
                } else if (keyword.isNotBlank()) {
                    Text(
                        "No known match. You can still type a full package name above.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (selected.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${selected.size} package(s) selected total",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val final = selected.toMutableSet()
                    if (resolvedPackages.isEmpty() && keyword.trim().isNotBlank()) {
                        final.add(keyword.trim())
                    }
                    onSave(final.toList().sorted())
                }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

// ─────────────────── Ritual Launcher Card ───────────────────

@Composable
private fun RitualLauncherCard(onPick: (RitualMode) -> Unit) {
    SectionCard(title = "Ritual", icon = Icons.Outlined.Bolt) {
        Text(
            "Brand modes generate a fresh identity, then run the full ritual.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        val displayModes = listOf(
            RitualMode.WIPE_ONLY,
            RitualMode.BRAND_SAMSUNG,
            RitualMode.BRAND_VIVO,
            RitualMode.BRAND_OPPO,
            RitualMode.BRAND_XIAOMI,
            RitualMode.BRAND_REALME,
            RitualMode.BRAND_NUBIA,
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            displayModes.forEach { mode ->
                Card(
                    onClick = { onPick(mode) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            mode.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            mode.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private inline fun <T> androidx.compose.foundation.lazy.LazyListScope.items(
    items: List<T>,
    noinline key: (T) -> Any,
    crossinline itemContent: @Composable (T) -> Unit,
) {
    items(items.size, { i -> key(items[i]) }) { i -> itemContent(items[i]) }
}
