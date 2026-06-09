# Changelog

## [1.12.0] — 2026-06-09

### Removed
- **Slot system** — `Slot.kt`, `SlotStore.kt`, `SlotSnapshotManager.kt` dihapus.
  Single profile via `ProfileStore` saja, tidak ada lagi multi-persona.
- **QUICK_SWITCH / FULL_SWITCH** — ritual mode slot-switching dihapus.
- **syncSettingsGlobal()** — `sed -i` pada `/data/system/users/0/settings_*.xml` korup saat
  `system_server` berjalan. Device name / bluetooth name dipatch via `service.sh` saja.

### Changed
- **RitualRunner** — menggunakan `ProfileStore` langsung, tanpa slot loading/saving.
- **RitualActivity** — tidak ada parameter `slotId`.
- **PostBootInstallerActivity** — tanpa SlotStore / SlotSnapshotManager; install APK
  dari backup dir langsung.
- **RitualWidget** — menggunakan ProfileStore, bukan SlotStore.
- **HomeViewModel** — single `profile: SpoofProfile`, tanpa slot CRUD / snapshot state.
- **HomeScreen** — tanpa slots / active-slot UI. Ditambahkan **Reinstall toggle (Switch)**
  untuk mengaktifkan backup & reinstall APK target.
- **InjectorApp Shell** — flags `0` + timeout `5s` (dari `FLAG_MOUNT_MASTER` / 10s)
  untuk mencegah deadlock shell session setelah reboot.
- **scripts/realme.sh** — dibersihkan dari atribusi pihak ketiga, diganti dengan
  namespace `injector_` / `INJECTOR_`.
- **xiaomi.sh** — banner diganti dengan Injector branding, bersih dari atribusi
  KangTutorial.

### Added
- **Reinstall toggle** — on/off Switch di HomeScreen, persist di SharedPreferences.
- **Accounts di SpoofProfile** — `accounts: List<AccountInfo>` dipindah dari Slot
  ke Profile agar data survive.

### Fixed
- **Shell session deadlock** — setelah reboot, `PostBootInstallerActivity` tidak
  lagi memegang shell session dengan `FLAG_MOUNT_MASTER`.
- **Widget problem loading** — setelah update APK, widget perlu dihapus & ditambah
  ulang (cache provider).

---

## [1.11.0] — 2026-05-xx

### Added
- **Auto-install APK** — PostBootInstallerActivity menginstall APK target setelah
  reboot dari backup dir.
- **6 Brand Generator** — Samsung, Vivo, Xiaomi, OPPO, Realme, Nubia dengan format
  model/device/incremental autentik per brand.
- **Random profile generator** — SpoofGenerator + BrandProfileFactory untuk
  menghasilkan identitas acak dengan format realistis.
- **Compose UI** — HomeScreen dengan Material 3, status card, build info, identifier,
  toggle panel, coverage expandable.

### Changed
- Migrasi dari slot-based ke profile-based (transisi).
- Widget quick-launch ritual dengan 7 brand button + refresh.
- Target keyword resolver untuk Quick Add (tokopedia, tiktok, shopee, dll).

---

## [1.10.0] — Initial release
- Core ritual engine: generate → wipe → backup → module → reboot.
- Magisk module creator (system.prop, post-fs-data.sh, service.sh).
- Denylist management untuk Magisk.
- Wipe engine: force-stop, pm clear, data rm, forensic cleanup.
- Standalone script: `scripts/realme.sh` (Realme RMX5313).
