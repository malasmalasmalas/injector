# Injector

**Android device identity spoofer** — ubah identitas perangkat (model, brand,
fingerprint, serial, dll) untuk bypass deteksi aplikasi, unlock fitur premium,
dan reset jejak tracking.

> ⚠ **Root required** — Magisk / KernelSU / APatch dengan Zygisk.

## Fitur

- **6 Brand Generator** — Samsung / Vivo / Xiaomi / OPPO / Realme / Nubia
- **Randomize otomatis** — model, brand, serial, androidId, fingerprint, buildId,
  security patch, build date, incremental — semua realistic format per brand
- **Ritual pipeline** → randomize → wipe traces → backup APK → uninstall →
  tulis Magisk module → reboot
- **Reinstall backup otomatis** — setelah reboot, APK target diinstall kembali
  (toggle on/off di HomeScreen)
- **Per-partisi overlay** — `system.prop` mencakup semua partisi
  (system, vendor, product, odm, system_ext)
- **Forensic wipe** — GMS/GSF/Vending, SSAID, advertising ID, MediaDRM,
  Bluetooth MAC/GATT, keystore, boot_count, Magisk traces, Frida traces,
  TWRP logs, `.*` dot files
- **Denylist built-in** — Shopee + GMS + GSF + Vending, plus `gms.unstable`
  untuk Play Integrity
- **Widget quick-launch** — 6 brand + Wipe Only dari home screen
- **Accounts detector** — auto-detect email/phone/userId dari shared_prefs
  target apps

## Cara Pakai

1. **Install APK** — build release atau download rilis terbaru
2. **Buka Injector** → atur target apps
3. **Tap "Ritual"** → pilih brand → konfirmasi
4. **Reboot otomatis** — setelah boot, APK target terinstall & device
   ter-spoof

### Mode Ritual

| Mode | Fungsi |
|------|--------|
| Wipe Only | Bersihkan data & jejak tanpa spoof |
| Samsung / Vivo / Xiaomi / OPPO / Realme / Nubia | Spoof ke brand tersebut + wipe |

## Struktur Project

```
├── app/                        # Android App (Kotlin + Compose)
│   ├── account/                # Account reader
│   ├── apps/                   # Installed apps reader
│   ├── magisk/                 # Magisk module creator
│   ├── ritual/                 # Ritual engine (wipe, backup, runner)
│   ├── storage/                # ProfileStore
│   ├── ui/                     # Compose UI + Widget
│   └── widget/                 # Home screen widget
├── common/                     # Shared module
│   └── src/.../common/         # SpoofProfile, BrandProfileFactory,
│                                 SpoofGenerator, Constants
├── scripts/
│   ├── realme.sh               # Standalone Realme spoofer
│   └── xiaomi.sh               # Standalone Xiaomi spoofer
├── xiaomi.sh                   # Root-level Xiaomi script
└── CHANGELOG.md
```

## Build

```bash
./gradlew assembleRelease
# APK: app/build/outputs/apk/release/app-release.apk
```

## Security Notes

- **Jangan edit `/data/system/users/0/settings_*.xml`** saat system_server
  berjalan — file XML korup. Gunakan `settings put` command atau `service.sh`
  yang berjalan sebelum system_server lock.
- Gunakan **Magisk DenyList** untuk apps yang deteksi root.
- Untuk Play Integrity, pastikan `gms.unstable` ada di denylist.

## License

Apache 2.0
