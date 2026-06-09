#!/system/bin/sh
###############################################################################
# Realme RMX5313 (ums9230_dhaka)
#
# Injector — Realme standalone device spoofer
###############################################################################

set -u

INJECTOR_LOG="/sdcard/injector.log"
: > "$INJECTOR_LOG"

injector_log() {
    local ts="$(date '+%H:%M:%S')"
    local tag="${2:-INFO}"
    echo "[$ts][$tag] $1" | tee -a "$INJECTOR_LOG"
}

injector_step() {
    echo "" | tee -a "$INJECTOR_LOG"
    injector_log "━━━ $1 ━━━" "STEP"
}

injector_die() {
    injector_log "$1" "FATAL"
    exit 1
}

###############################################################################
# Root check
###############################################################################

injector_step "Root check"
if [ "$(id -u)" != "0" ]; then
    injector_die "Not running as root. Re-run with: su -c sh \$0"
fi
injector_log "uid=0 confirmed" "OK"

###############################################################################
# malasmalasmalas entropy + helpers
###############################################################################

injector_rand_hex() {
    local n=$1
    local out=""
    while [ ${#out} -lt "$n" ]; do
        out="$out$(printf '%04x' $RANDOM)"
    done
    printf '%s' "$out" | cut -c1-$n
}

injector_rand_int() {
    local max=$1
    # Two $RANDOM (0..32767) combined → ~1B range, then modulo max.
    # $RANDOM is reliable on Android mksh/toybox sh; /dev/urandom + od -tu4
    # is NOT portable on toybox (only -tx1 is universally supported).
    echo $(( ($RANDOM * 32768 + $RANDOM) % max ))
}

injector_rand_alpha_upper() {
    local letters="ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    local i=$(injector_rand_int 26)
    echo "$letters" | cut -c$((i + 1))
}

injector_days_to_civil() {
    local days=$1
    local z=$((days + 719468))
    local era
    if [ $z -ge 0 ]; then era=$((z / 146097)); else era=$(((z - 146096) / 146097)); fi
    local doe=$((z - era * 146097))
    local yoe=$(((doe - doe/1460 + doe/36524 - doe/146096) / 365))
    local y=$((yoe + era * 400))
    local doy=$((doe - (365 * yoe + yoe/4 - yoe/100)))
    local mp=$(((5 * doy + 2) / 153))
    local d=$((doy - (153 * mp + 2) / 5 + 1))
    local m
    if [ $mp -lt 10 ]; then m=$((mp + 3)); else m=$((mp - 9)); fi
    if [ $m -le 2 ]; then y=$((y + 1)); fi
    INJECTOR_YEAR=$y
    INJECTOR_MONTH=$m
    INJECTOR_DAY=$d
    INJECTOR_DOW=$(((days % 7 + 4 + 7) % 7))
}

injector_tz_offset_seconds() {
    local tz_str=$(date +%z 2>/dev/null)
    [ -z "$tz_str" ] && { echo 0; return; }
    local sign=$(echo "$tz_str" | cut -c1)
    local h=$(echo "$tz_str" | cut -c2-3 | sed 's/^0//')
    local m=$(echo "$tz_str" | cut -c4-5 | sed 's/^0//')
    [ -z "$h" ] && h=0
    [ -z "$m" ] && m=0
    local off=$((h * 3600 + m * 60))
    [ "$sign" = "-" ] && off=$((-off))
    echo $off
}

injector_epoch_to_setdate_arg() {
    local utc_epoch=$1
    local tz_off=$(injector_tz_offset_seconds)
    local local_epoch=$((utc_epoch + tz_off))
    local sec=$((local_epoch % 60))
    local min=$(((local_epoch / 60) % 60))
    local hour=$(((local_epoch / 3600) % 24))
    local days=$((local_epoch / 86400))
    injector_days_to_civil $days
    printf '%02d%02d%02d%02d%04d.%02d' \
        $INJECTOR_MONTH $INJECTOR_DAY $hour $min $INJECTOR_YEAR $sec
}

injector_epoch_to_pretty() {
    local utc_epoch=$1
    local sec=$((utc_epoch % 60))
    local min=$(((utc_epoch / 60) % 60))
    local hour=$(((utc_epoch / 3600) % 24))
    local days=$((utc_epoch / 86400))
    injector_days_to_civil $days
    local dows="Sun Mon Tue Wed Thu Fri Sat"
    local mons="Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec"
    local dow_name=$(echo $dows | cut -d' ' -f$((INJECTOR_DOW + 1)))
    local mon_name=$(echo $mons | cut -d' ' -f$INJECTOR_MONTH)
    printf '%s %s %2d %02d:%02d:%02d UTC %d' \
        "$dow_name" "$mon_name" $INJECTOR_DAY $hour $min $sec $INJECTOR_YEAR
}

###############################################################################
# Generate ritual identity
###############################################################################

injector_step "Generate ritual identity"

INJECTOR_AP_MAJOR=$((1 + $(injector_rand_int 4)))
INJECTOR_YY=$((22 + $(injector_rand_int 4)))
INJECTOR_MM=$((1 + $(injector_rand_int 12)))
INJECTOR_DD=$((1 + $(injector_rand_int 28)))
INJECTOR_PATCH3=$((1 + $(injector_rand_int 999)))
INJECTOR_BUILDID="AP${INJECTOR_AP_MAJOR}A.$(printf '%02d%02d%02d' $INJECTOR_YY $INJECTOR_MM $INJECTOR_DD).$(printf '%03d' $INJECTOR_PATCH3)"
if [ $(injector_rand_int 3) -eq 0 ]; then
    INJECTOR_BUILDID="${INJECTOR_BUILDID}.$(injector_rand_alpha_upper)$((1 + $(injector_rand_int 9)))"
fi

INJECTOR_R_NUM=$((1 + $(injector_rand_int 9)))
INJECTOR_T_NUM=$((1 + $(injector_rand_int 9)))
INJECTOR_TS_BUILD=$((1700000000 + $(injector_rand_int 150000000)))
INJECTOR_INCREMENTAL="V.R${INJECTOR_R_NUM}T${INJECTOR_T_NUM}.${INJECTOR_TS_BUILD}"

INJECTOR_DISPLAYID="RMX5313export_15_$(injector_rand_alpha_upper).$(printf '%02d' $((1 + $(injector_rand_int 99))))"

INJECTOR_MONTHS_BACK=$(injector_rand_int 12)
INJECTOR_SEC_TS=$(($(date +%s) - INJECTOR_MONTHS_BACK * 2592000))
INJECTOR_SEC_DAY=$(echo "1 5" | tr ' ' '\n' | shuf -n1 2>/dev/null || echo 1)
injector_days_to_civil $((INJECTOR_SEC_TS / 86400))
INJECTOR_SECURITY_PATCH="$(printf '%04d-%02d-%02d' $INJECTOR_YEAR $INJECTOR_MONTH $INJECTOR_SEC_DAY)"

INJECTOR_DAYS_BACK=$(injector_rand_int 180)
INJECTOR_BUILD_TS=$(($(date +%s) - INJECTOR_DAYS_BACK * 86400))
INJECTOR_BUILD_DATE="$(injector_epoch_to_pretty $INJECTOR_BUILD_TS)"
INJECTOR_BUILD_DATE_UTC="$INJECTOR_BUILD_TS"

INJECTOR_SERIAL="$(injector_rand_hex 8 | tr 'A-F' 'a-f')"
INJECTOR_ANDROID_ID="$(injector_rand_hex 16 | tr 'A-F' 'a-f')"

INJECTOR_BRAND="realme"
INJECTOR_MODEL="RMX5313"
INJECTOR_PRODUCT="RMX5313"
INJECTOR_DEVICE="RE60BA"
INJECTOR_MANUFACTURER="realme"
INJECTOR_RELEASE="15"
INJECTOR_HOST="unknown"
INJECTOR_BUILD_USER="root"
INJECTOR_BOOTLOADER="unknown"
INJECTOR_BOARD="ums9230_dhaka"
INJECTOR_HARDWARE="ums9230_dhaka"

INJECTOR_FINGERPRINT="${INJECTOR_BRAND}/${INJECTOR_PRODUCT}/${INJECTOR_DEVICE}:${INJECTOR_RELEASE}/${INJECTOR_BUILDID}/${INJECTOR_INCREMENTAL}:user/release-keys"

injector_log "BUILDID      = $INJECTOR_BUILDID"
injector_log "INCREMENTAL  = $INJECTOR_INCREMENTAL"
injector_log "DISPLAYID    = $INJECTOR_DISPLAYID"
injector_log "FINGERPRINT  = $INJECTOR_FINGERPRINT"
injector_log "SECURITY     = $INJECTOR_SECURITY_PATCH"
injector_log "SERIAL       = $INJECTOR_SERIAL"
injector_log "ANDROID_ID   = $INJECTOR_ANDROID_ID"
injector_log "BUILD_DATE   = $INJECTOR_BUILD_DATE"

###############################################################################
# Wipe phase
###############################################################################

INJECTOR_TARGET_PKGS="com.shopee.id com.shopeepay.id"
INJECTOR_SUPPORT_PKGS="com.android.vending com.google.android.gms com.google.android.gsf"
INJECTOR_REINSTALL_PKGS="com.shopee.id com.shopeepay.id"
INJECTOR_BACKUP_DIR="/data/app-lib/Sepr"

injector_step "Wipe [1/14] force-stop + am kill"
for pkg in $INJECTOR_TARGET_PKGS; do
    am force-stop "$pkg" 2>/dev/null
    am kill "$pkg" 2>/dev/null
done
sleep 1

injector_step "Wipe [2/14] pm clear"
for pkg in $INJECTOR_TARGET_PKGS; do
    pm clear "$pkg" >/dev/null 2>&1 && injector_log "pm clear $pkg" "OK"
done
sleep 1
for pkg in $INJECTOR_TARGET_PKGS; do am force-stop "$pkg" 2>/dev/null; done

injector_step "Wipe [3/14] rm -rf internal data dirs"
for pkg in $INJECTOR_TARGET_PKGS; do
    for base in /data/data/$pkg /data/user/0/$pkg /data/user_de/0/$pkg; do
        rm -rf "$base/cache" "$base/code_cache" "$base/no_backup" \
               "$base/files" "$base/databases" "$base/shared_prefs" \
               "$base/lib" 2>/dev/null
        rm -rf "$base/app_"* 2>/dev/null
    done
done

injector_step "Wipe [4/14] external Android/data + obb + media"
for pkg in $INJECTOR_TARGET_PKGS; do
    rm -rf "/storage/emulated/0/Android/data/$pkg" 2>/dev/null
    rm -rf "/storage/emulated/0/Android/obb/$pkg" 2>/dev/null
    rm -rf "/storage/emulated/0/Android/media/$pkg" 2>/dev/null
done

injector_step "Wipe [5-7/14] fingerprint files (dfdata, MMKV, datastore, shpssdk, aegis, luban)"
for pkg in $INJECTOR_TARGET_PKGS; do
    rm -rf /data/data/$pkg/files/web 2>/dev/null
    rm -f /storage/emulated/0/Android/data/$pkg/files/web/dfdata 2>/dev/null
    rm -rf /data/data/$pkg/files/datastore 2>/dev/null
    rm -rf /data/user/0/$pkg/files/datastore 2>/dev/null
    rm -f /data/data/$pkg/files/PersistedInstallation*.json 2>/dev/null
    rm -rf /data/data/$pkg/files/.fcmStorage 2>/dev/null
    rm -rf /data/data/$pkg/files/AFRequestCache 2>/dev/null
    rm -rf /data/data/$pkg/files/AFExceptionsCache 2>/dev/null
    rm -rf /data/data/$pkg/files/.installer 2>/dev/null
    rm -rf /data/data/$pkg/no_backup 2>/dev/null
    rm -rf /data/data/$pkg/code_cache 2>/dev/null
    rm -rf /data/data/$pkg/files/mmkv 2>/dev/null
    rm -rf /data/data/$pkg/files/.mmkv 2>/dev/null
    rm -rf /data/data/$pkg/files/mmkv2 2>/dev/null
    rm -rf /data/data/$pkg/files/.tencent 2>/dev/null
    rm -rf /data/data/$pkg/files/.kkv 2>/dev/null
    rm -rf /data/data/$pkg/files/eternal_id 2>/dev/null
    rm -rf /data/user/0/$pkg/eternal_id 2>/dev/null
    rm -rf /data/data/$pkg/files/dfdata 2>/dev/null
    rm -rf /data/data/$pkg/files/.dfdata 2>/dev/null
    rm -rf /data/data/$pkg/files/sharePrefsCommonV2 2>/dev/null
    rm -rf /data/data/$pkg/files/shpssdk 2>/dev/null
    rm -rf /data/data/$pkg/files/.shpssdk 2>/dev/null
    rm -rf /data/data/$pkg/files/aegis 2>/dev/null
    rm -rf /data/data/$pkg/files/.feniks 2>/dev/null
    rm -rf /data/data/$pkg/files/luban 2>/dev/null
    rm -rf /data/data/$pkg/app_react 2>/dev/null
    rm -rf /data/data/$pkg/files/jsscript 2>/dev/null
done

injector_step "Wipe [8/14] public folders"
for path in /storage/emulated/0/shopeeMedia \
            /storage/emulated/0/ShopeeMedia \
            /storage/emulated/0/Pictures/Shopee \
            /storage/emulated/0/Pictures/.Shopee \
            /storage/emulated/0/Pictures/ShopeePay \
            /storage/emulated/0/Movies/Shopee \
            /storage/emulated/0/DCIM/Shopee \
            /storage/emulated/0/DCIM/ShopeePay \
            /storage/emulated/0/Download/Shopee \
            /storage/emulated/0/Download/ShopeePay \
            /storage/emulated/0/logger \
            /storage/emulated/0/.shopee \
            /storage/emulated/0/.shopeepay \
            /storage/emulated/0/Tencent/MicroMsg/log; do
    rm -rf "$path" 2>/dev/null
done

injector_step "Wipe [9/14] GMS+GSF+Vending pm clear"
for pkg in $INJECTOR_SUPPORT_PKGS; do
    am force-stop "$pkg" 2>/dev/null
    pm clear "$pkg" >/dev/null 2>&1 && injector_log "pm clear $pkg" "OK"
done
sleep 1
rm -f /data/data/com.android.vending/databases/install_referrer.db* 2>/dev/null
rm -f /data/data/com.android.vending/databases/library.db* 2>/dev/null
rm -f /data/data/com.android.vending/databases/finsky.db* 2>/dev/null

injector_step "Wipe [10/14] reset advertising_id + android_id"
settings delete secure advertising_id 2>/dev/null
settings delete secure android_id 2>/dev/null
settings put secure limit_ad_tracking 1 2>/dev/null

injector_step "Wipe [11/14] SSAID full reset"
rm -f /data/system/users/0/settings_ssaid.xml 2>/dev/null
rm -f /data/system/users/0/settings_ssaid.xml.fallback 2>/dev/null

injector_step "Wipe [12/14] MediaDRM/Widevine cert wipe"
find /data/vendor/mediadrm/ -mindepth 1 -delete 2>/dev/null
find /data/mediadrm/ -mindepth 1 -delete 2>/dev/null

injector_step "Wipe [12b] Bluetooth MAC randomize"
INJECTOR_BT_MAC="$(injector_rand_hex 2):$(injector_rand_hex 2):$(injector_rand_hex 2):$(injector_rand_hex 2):$(injector_rand_hex 2):$(injector_rand_hex 2)"
INJECTOR_BT_MAC="$(echo $INJECTOR_BT_MAC | tr 'a-f' 'A-F')"
INJECTOR_BT_CONF="/data/misc/bluedroid/bt_config.conf"
if [ -f "$INJECTOR_BT_CONF" ]; then
    sed -i "s|^Address = .*|Address = $INJECTOR_BT_MAC|" "$INJECTOR_BT_CONF" 2>/dev/null
    sed -i '/^LinkKey =/d' "$INJECTOR_BT_CONF" 2>/dev/null
    sed -i '/^LinkKeyType =/d' "$INJECTOR_BT_CONF" 2>/dev/null
    injector_log "BT MAC -> $INJECTOR_BT_MAC" "OK"
fi

injector_step "Wipe [13/14] keystore targeted wipe"
for pkg in $INJECTOR_TARGET_PKGS com.google.android.gms; do
    INJECTOR_UID="$(stat -c '%u' /data/data/$pkg 2>/dev/null)"
    if [ -n "$INJECTOR_UID" ] && [ "$INJECTOR_UID" != "0" ]; then
        find /data/misc/keystore -name "${INJECTOR_UID}_*" -delete 2>/dev/null
        find /data/misc/keystore/user_0 -name "${INJECTOR_UID}_*" -delete 2>/dev/null
        injector_log "keystore wipe uid=$INJECTOR_UID ($pkg)" "OK"
    fi
done

injector_step "Wipe [13b] boot_count + device_provisioned"
settings put global boot_count 1 2>/dev/null
settings delete global device_provisioned 2>/dev/null
settings put global device_provisioned 1 2>/dev/null

injector_step "Wipe [14/14] risk flags neutralize"
settings put global adb_enabled 0 2>/dev/null
settings put global adb_wifi_enabled 0 2>/dev/null
settings put global development_settings_enabled 0 2>/dev/null
settings put secure mock_location 0 2>/dev/null
settings put secure allow_mock_location 0 2>/dev/null
settings put secure enabled_accessibility_services '' 2>/dev/null
settings put secure accessibility_enabled 0 2>/dev/null
settings put secure touch_exploration_enabled 0 2>/dev/null
settings put global auto_time 0 2>/dev/null
settings put global auto_time_zone 0 2>/dev/null

injector_step "Wipe [+] Magisk/KSU external traces"
for mgr in com.topjohnwu.magisk io.github.huskydg.magisk \
           io.github.vvb2060.magisk me.weishu.kernelsu \
           com.rifsxd.ksunext; do
    rm -rf "/storage/emulated/0/Android/data/$mgr" 2>/dev/null
    rm -rf "/storage/emulated/0/Android/obb/$mgr" 2>/dev/null
done
rm -rf /storage/emulated/0/MagiskManager 2>/dev/null
rm -f /storage/emulated/0/Download/magisk_patched* 2>/dev/null
rm -f /storage/emulated/0/Download/Magisk* 2>/dev/null

injector_step "Wipe [+] forensic logs"
rm -rf /data/anr/* 2>/dev/null
rm -rf /data/tombstones/* 2>/dev/null
rm -rf /data/system/dropbox/* 2>/dev/null
rm -rf /data/log/* 2>/dev/null
rm -rf /data/misc/recovery/* 2>/dev/null
rm -rf /data/misc/logd 2>/dev/null
rm -f /sys/fs/pstore/console-ramoops* 2>/dev/null

injector_step "Wipe [+] Frida/objection traces"
rm -f /data/local/tmp/.frida* 2>/dev/null
rm -f /data/local/tmp/frida-* 2>/dev/null
rm -f /data/local/tmp/re.frida.* 2>/dev/null
rm -f /data/local/tmp/lspatch* 2>/dev/null
rm -f /data/local/tmp/objection* 2>/dev/null
for name in fs fserver frida-server frida-agent gum-js-loop; do
    rm -f "/data/local/tmp/$name" 2>/dev/null
done
rm -f /data/data/com.termux/files/home/frida* 2>/dev/null
rm -f /data/data/com.termux/files/home/.frida* 2>/dev/null

injector_step "Wipe [+] recovery + magisk_patched"
rm -rf /cache/recovery/last_log /cache/recovery/last_install 2>/dev/null
rm -rf /cache/recovery/openrecoveryscript /cache/magisk* 2>/dev/null
rm -rf /cache/recovery/log /data/cache/recovery/* 2>/dev/null

###############################################################################
# Backup + uninstall
###############################################################################

injector_step "Backup APKs -> $INJECTOR_BACKUP_DIR"
rm -rf "$INJECTOR_BACKUP_DIR" 2>/dev/null
mkdir -p "$INJECTOR_BACKUP_DIR"
chmod 0700 "$INJECTOR_BACKUP_DIR"

for pkg in $INJECTOR_REINSTALL_PKGS; do
    INJECTOR_APK_LIST="$(pm path $pkg 2>/dev/null | sed 's/^package://')"
    if [ -z "$INJECTOR_APK_LIST" ]; then
        injector_log "skip $pkg (not installed)" "WARN"
        continue
    fi
    INJECTOR_PKG_DIR="$INJECTOR_BACKUP_DIR/$pkg"
    mkdir -p "$INJECTOR_PKG_DIR"
    i=0
    for apk in $INJECTOR_APK_LIST; do
        cp -f "$apk" "$INJECTOR_PKG_DIR/${i}.apk" && i=$((i + 1))
    done
    injector_log "backed up $i APK(s) for $pkg" "OK"
    pm uninstall "$pkg" >/dev/null 2>&1 && injector_log "uninstalled $pkg" "OK"
    sleep 1
done

###############################################################################
# Magisk module
###############################################################################

INJECTOR_MODULE_ID="injector_spoof"
INJECTOR_MODULE_DIR="/data/adb/modules/$INJECTOR_MODULE_ID"

injector_step "Module create -> $INJECTOR_MODULE_DIR"
mkdir -p "$INJECTOR_MODULE_DIR"

cat > "$INJECTOR_MODULE_DIR/module.prop" <<EOF
id=$INJECTOR_MODULE_ID
name=Injector - Realme Device Spoof (RMX5313)
version=v1.0.0
versionCode=1
author=malasmalasmalas
description=malasmalasmalas — Realme RMX5313 (RE60BA / ums9230_dhaka)
EOF

INJECTOR_DESC="${INJECTOR_PRODUCT}-user ${INJECTOR_RELEASE} ${INJECTOR_BUILDID} ${INJECTOR_INCREMENTAL} release-keys"

cat > "$INJECTOR_MODULE_DIR/system.prop" <<EOF
# malasmalasmalas — system.prop
# Generated: $(date '+%Y-%m-%d %H:%M:%S')

ro.build.fingerprint=$INJECTOR_FINGERPRINT
ro.bootimage.build.fingerprint=$INJECTOR_FINGERPRINT
ro.system.build.fingerprint=$INJECTOR_FINGERPRINT
ro.vendor.build.fingerprint=$INJECTOR_FINGERPRINT
ro.product.build.fingerprint=$INJECTOR_FINGERPRINT
ro.odm.build.fingerprint=$INJECTOR_FINGERPRINT
ro.system_ext.build.fingerprint=$INJECTOR_FINGERPRINT

ro.product.model=$INJECTOR_MODEL
ro.product.system.model=$INJECTOR_MODEL
ro.product.vendor.model=$INJECTOR_MODEL
ro.product.product.model=$INJECTOR_MODEL
ro.product.odm.model=$INJECTOR_MODEL
ro.product.system_ext.model=$INJECTOR_MODEL

ro.product.brand=$INJECTOR_BRAND
ro.product.system.brand=$INJECTOR_BRAND
ro.product.vendor.brand=$INJECTOR_BRAND
ro.product.product.brand=$INJECTOR_BRAND
ro.product.odm.brand=$INJECTOR_BRAND
ro.product.system_ext.brand=$INJECTOR_BRAND

ro.product.manufacturer=$INJECTOR_MANUFACTURER
ro.product.system.manufacturer=$INJECTOR_MANUFACTURER
ro.product.vendor.manufacturer=$INJECTOR_MANUFACTURER
ro.product.product.manufacturer=$INJECTOR_MANUFACTURER
ro.product.odm.manufacturer=$INJECTOR_MANUFACTURER
ro.product.system_ext.manufacturer=$INJECTOR_MANUFACTURER

ro.product.device=$INJECTOR_DEVICE
ro.product.system.device=$INJECTOR_DEVICE
ro.product.vendor.device=$INJECTOR_DEVICE
ro.product.product.device=$INJECTOR_DEVICE
ro.build.product=$INJECTOR_DEVICE

ro.product.name=$INJECTOR_PRODUCT
ro.product.system.name=$INJECTOR_PRODUCT
ro.product.vendor.name=$INJECTOR_PRODUCT
ro.product.product.name=$INJECTOR_PRODUCT
ro.product.odm.name=$INJECTOR_PRODUCT
ro.product.system_ext.name=$INJECTOR_PRODUCT

ro.build.id=$INJECTOR_BUILDID
ro.vendor.build.id=$INJECTOR_BUILDID
ro.system.build.id=$INJECTOR_BUILDID
ro.system_ext.build.id=$INJECTOR_BUILDID
ro.product.build.id=$INJECTOR_BUILDID
ro.odm.build.id=$INJECTOR_BUILDID

ro.build.version.incremental=$INJECTOR_INCREMENTAL
ro.vendor.build.version.incremental=$INJECTOR_INCREMENTAL
ro.system.build.version.incremental=$INJECTOR_INCREMENTAL
ro.system_ext.build.version.incremental=$INJECTOR_INCREMENTAL
ro.product.build.version.incremental=$INJECTOR_INCREMENTAL
ro.odm.build.version.incremental=$INJECTOR_INCREMENTAL
ro.build.PDA=$INJECTOR_INCREMENTAL
ro.bootloader=$INJECTOR_BOOTLOADER

ro.serialno=$INJECTOR_SERIAL
ro.boot.serialno=$INJECTOR_SERIAL

ro.build.version.release=$INJECTOR_RELEASE
ro.build.version.release_or_codename=$INJECTOR_RELEASE

ro.build.description=$INJECTOR_DESC
ro.build.display.id=$INJECTOR_DISPLAYID
ro.build.flavor=${INJECTOR_PRODUCT}-user

ro.build.tags=release-keys
ro.build.type=user
ro.debuggable=0
ro.secure=1
ro.build.selinux=1
ro.boot.verifiedbootstate=green
ro.boot.veritymode=enforcing
vendor.boot.vbmeta.device_state=locked
security.perf_harden=1
ro.allow.mock.location=0
ro.binary.type=user
ro.product_ship=true
ro.build.official.release=true
ro.build.official.developer=false
ro.build.2ndbrand=false
ro.build.characteristics=phone
ro.build.changelist=25957887
ro.config.rm_preload_enabled=1

ro.boot.flash.locked=1
ro.boot.warranty_bit=0
ro.warranty_bit=0
ro.adb.secure=1
ro.boot.realme.lockstate=1
ro.is_ever_orange=0
vendor.boot.verifiedbootstate=green
ro.kernel.qemu=0
ro.kernel.qemu.gles=0

ro.vendor.build.security_patch=$INJECTOR_SECURITY_PATCH
ro.build.version.security_patch=$INJECTOR_SECURITY_PATCH

ro.build.host=$INJECTOR_HOST
ro.bootimage.build.host=$INJECTOR_HOST
ro.system.build.host=$INJECTOR_HOST
ro.vendor.build.host=$INJECTOR_HOST
ro.product.build.host=$INJECTOR_HOST
ro.odm.build.host=$INJECTOR_HOST
ro.system_ext.build.host=$INJECTOR_HOST
ro.build.user=$INJECTOR_BUILD_USER
ro.bootimage.build.user=$INJECTOR_BUILD_USER
ro.system.build.user=$INJECTOR_BUILD_USER
ro.vendor.build.user=$INJECTOR_BUILD_USER
ro.product.build.user=$INJECTOR_BUILD_USER
ro.odm.build.user=$INJECTOR_BUILD_USER
ro.system_ext.build.user=$INJECTOR_BUILD_USER

ro.build.date=$INJECTOR_BUILD_DATE
ro.bootimage.build.date=$INJECTOR_BUILD_DATE
ro.odm.build.date=$INJECTOR_BUILD_DATE
ro.product.build.date=$INJECTOR_BUILD_DATE
ro.system.build.date=$INJECTOR_BUILD_DATE
ro.system_ext.build.date=$INJECTOR_BUILD_DATE
ro.vendor.build.date=$INJECTOR_BUILD_DATE
ro.build.date.utc=$INJECTOR_BUILD_DATE_UTC
ro.bootimage.build.date.utc=$INJECTOR_BUILD_DATE_UTC
ro.odm.build.date.utc=$INJECTOR_BUILD_DATE_UTC
ro.product.build.date.utc=$INJECTOR_BUILD_DATE_UTC
ro.system.build.date.utc=$INJECTOR_BUILD_DATE_UTC
ro.system_ext.build.date.utc=$INJECTOR_BUILD_DATE_UTC
ro.vendor.build.date.utc=$INJECTOR_BUILD_DATE_UTC

ro.product.board=$INJECTOR_BOARD
ro.hardware=$INJECTOR_HARDWARE
EOF
injector_log "system.prop written" "OK"

cat > "$INJECTOR_MODULE_DIR/post-fs-data.sh" <<'PFSEOF'
#!/system/bin/sh
# malasmalasmalas — post-fs-data.sh
MODDIR=${0%/*}
rm -rf /data/misc/injector_spoof 2>/dev/null

injector_check_resetprop() {
    local key="$1"; shift
    local val="$*"
    [ -n "$val" ] && resetprop -n "$key" "$val"
}
injector_replace_resetprop() {
    local key="$1"; local from="$2"; local to="$3"
    local cur
    cur=$(getprop "$key")
    [ -n "$cur" ] && resetprop -n "$key" "$(echo "$cur" | sed "s|$from|$to|g")"
}

injector_check_resetprop persist.sys.usb.config mtp
injector_check_resetprop sys.usb.config mtp
injector_check_resetprop sys.usb.state mtp
injector_check_resetprop persist.sys.usb.reboot.func mtp

for prefix in system vendor system_ext product oem odm vendor_dlkm odm_dlkm bootimage; do
    injector_check_resetprop "ro.${prefix}.build.tags" release-keys
    injector_check_resetprop "ro.${prefix}.build.type" user
    injector_replace_resetprop "ro.${prefix}.build.description" test-keys release-keys
    injector_replace_resetprop "ro.${prefix}.build.description" userdebug user
    injector_replace_resetprop "ro.${prefix}.build.fingerprint" test-keys release-keys
    injector_replace_resetprop "ro.${prefix}.build.fingerprint" userdebug user
    injector_replace_resetprop "ro.${prefix}.build.description" "aosp_" ""
    injector_replace_resetprop "ro.${prefix}.build.fingerprint" "aosp_" ""
    injector_replace_resetprop "ro.product.${prefix}.name" "aosp_" ""
    injector_replace_resetprop "ro.${prefix}.build.description" "lineage_" ""
    injector_replace_resetprop "ro.${prefix}.build.fingerprint" "lineage_" ""
    injector_replace_resetprop "ro.product.${prefix}.name" "lineage_" ""
done

for svc in MagiskService magiskd magisk magisk_post_fs_data zygisk_lp64 zygisk_lp32; do
    cur=$(getprop "init.svc.$svc" 2>/dev/null)
    [ -n "$cur" ] && resetprop --delete "init.svc.$svc" 2>/dev/null
done
PFSEOF
chmod 0755 "$INJECTOR_MODULE_DIR/post-fs-data.sh"

cat > "$INJECTOR_MODULE_DIR/service.sh" <<EOF
#!/system/bin/sh
# malasmalasmalas — service.sh
MODDIR=\${0%/*}
INJECTOR_SVC_LOG="\$MODDIR/service.log"
injector_svc_log() { echo "\$(date '+%H:%M:%S') \$1" >> "\$INJECTOR_SVC_LOG"; }

while [ "\$(getprop sys.boot_completed)" != "1" ]; do sleep 1; done
sleep 5
injector_svc_log "boot completed"

if command -v magisk >/dev/null 2>&1; then
    magisk --denylist enable >/dev/null 2>&1
    for entry in \\
        "com.shopee.id|com.shopee.id" \\
        "com.shopee.id|com.shopee.id:wvvvuvww" \\
        "com.shopee.id|com.shopee.id:safemode" \\
        "com.shopeepay.id|com.shopeepay.id" \\
        "com.shopeepay.id|com.shopeepay.id:wvvvuvww" \\
        "com.shopeepay.id|com.shopeepay.id:wvvvuvww_bank" \\
        "com.google.android.gms|com.google.android.gms.unstable" \\
        "com.google.android.gms|com.google.android.gms" \\
        "com.android.vending|com.android.vending"; do
        pkg="\${entry%|*}"; proc="\${entry#*|}"
        magisk --denylist add "\$pkg" "\$proc" >/dev/null 2>&1
    done
    injector_svc_log "denylist re-applied"
fi

settings put global auto_time 0 2>/dev/null
settings put global auto_time_zone 0 2>/dev/null

INJECTOR_SVC_BACKUP="$INJECTOR_BACKUP_DIR"
if [ -d "\$INJECTOR_SVC_BACKUP" ]; then
    injector_svc_log "auto-installing backed-up APKs"
    for pkg_dir in "\$INJECTOR_SVC_BACKUP"/*/; do
        pkg=\$(basename "\$pkg_dir")
        apks=\$(ls "\$pkg_dir"/*.apk 2>/dev/null)
        cnt=\$(echo "\$apks" | wc -l)
        if [ "\$cnt" -eq 1 ]; then
            pm install -i "com.android.vending" -r \$apks >/dev/null 2>&1 \\
                && injector_svc_log "installed \$pkg (single)" \\
                || injector_svc_log "FAILED \$pkg (single)"
        else
            sid=\$(pm install-create -i "com.android.vending" 2>&1 | grep -oE '[0-9]+' | head -1)
            if [ -n "\$sid" ]; then
                idx=0
                for apk in \$apks; do
                    sz=\$(stat -c%s "\$apk")
                    pm install-write -S \$sz \$sid \$idx "\$apk" >/dev/null 2>&1
                    idx=\$((idx + 1))
                done
                pm install-commit \$sid >/dev/null 2>&1 \\
                    && injector_svc_log "installed \$pkg (split)" \\
                    || injector_svc_log "FAILED \$pkg (split)"
            fi
        fi
        sleep 1
    done
    rm -rf "\$INJECTOR_SVC_BACKUP"
fi

INJECTOR_SVC_SSAID="/data/system/users/0/settings_ssaid.xml"
INJECTOR_SVC_AID="$INJECTOR_ANDROID_ID"
if [ -n "\$INJECTOR_SVC_AID" ] && [ -f "\$INJECTOR_SVC_SSAID" ]; then
    for pkg in com.shopee.id com.shopeepay.id; do
        if grep -q "\$pkg" "\$INJECTOR_SVC_SSAID"; then
            sed -i "/\$pkg/s/value=\\"[^\\"]*\\"/value=\\"\$INJECTOR_SVC_AID\\"/g" "\$INJECTOR_SVC_SSAID"
            sed -i "/\$pkg/s/defaultValue=\\"[^\\"]*\\"/defaultValue=\\"\$INJECTOR_SVC_AID\\"/g" "\$INJECTOR_SVC_SSAID"
            injector_svc_log "SSAID rotated for \$pkg"
        fi
    done
fi

INJECTOR_SVC_NAME="$INJECTOR_BRAND $INJECTOR_MODEL"
settings put global device_name "\$INJECTOR_SVC_NAME" 2>/dev/null
settings put secure bluetooth_name "\$INJECTOR_SVC_NAME" 2>/dev/null
INJECTOR_SVC_BT="/data/misc/bluedroid/bt_config.conf"
[ -f "\$INJECTOR_SVC_BT" ] && sed -i "s|Name = .*|Name = \$INJECTOR_SVC_NAME|g" "\$INJECTOR_SVC_BT"

settings delete secure advertising_id 2>/dev/null
am force-stop com.shopee.id 2>/dev/null
am force-stop com.shopeepay.id 2>/dev/null
injector_svc_log "service.sh complete"
EOF
chmod 0755 "$INJECTOR_MODULE_DIR/service.sh"

cat > "$INJECTOR_MODULE_DIR/injector_profile.json" <<EOF
{
  "BRAND": "$INJECTOR_BRAND",
  "MODEL": "$INJECTOR_MODEL",
  "PRODUCT": "$INJECTOR_PRODUCT",
  "DEVICE": "$INJECTOR_DEVICE",
  "MANUFACTURER": "$INJECTOR_MANUFACTURER",
  "RELEASE": "$INJECTOR_RELEASE",
  "BUILDID": "$INJECTOR_BUILDID",
  "INCREMENTAL": "$INJECTOR_INCREMENTAL",
  "DISPLAYID": "$INJECTOR_DISPLAYID",
  "FINGERPRINT": "$INJECTOR_FINGERPRINT",
  "HOST": "$INJECTOR_HOST",
  "USER": "$INJECTOR_BUILD_USER",
  "BOOT": "$INJECTOR_BOOTLOADER",
  "BOARD": "$INJECTOR_BOARD",
  "HARDWARE": "$INJECTOR_HARDWARE",
  "DATE": "$INJECTOR_BUILD_DATE",
  "UTC": "${INJECTOR_BUILD_DATE_UTC}000",
  "SECURITY_PATCH": "$INJECTOR_SECURITY_PATCH",
  "SERIAL": "$INJECTOR_SERIAL",
  "ANDROID_ID": "$INJECTOR_ANDROID_ID"
}
EOF
chmod 0700 "$INJECTOR_MODULE_DIR/injector_profile.json"

###############################################################################
# Auto-detect & neutralize conflicting modules (system.prop)
#   - Scan /data/adb/modules/*/system.prop
#   - For each key WE own, comment out the same key in other modules
#   - Backup the original once as <system.prop>.malasmalasmalas.bak
###############################################################################

injector_step "Scan other modules for conflicting system.prop"
INJECTOR_MODROOT="/data/adb/modules"
INJECTOR_OUR_SP="$INJECTOR_MODULE_DIR/system.prop"
INJECTOR_SEDFILE="/data/local/tmp/.injector_sed.$$"
INJECTOR_NEUTRALIZE_TAG="# malasmalasmalas-neutralized:"
INJECTOR_CONFLICT_MODS=0
INJECTOR_CONFLICT_KEYS=0

if [ ! -d "$INJECTOR_MODROOT" ]; then
    injector_log "$INJECTOR_MODROOT not found — skipping conflict scan" "WARN"
elif [ ! -f "$INJECTOR_OUR_SP" ]; then
    injector_log "our system.prop missing — skipping conflict scan" "WARN"
else
    : > "$INJECTOR_SEDFILE"
    grep -E '^[a-zA-Z0-9_.]+=' "$INJECTOR_OUR_SP" | cut -d= -f1 | sort -u | \
    while IFS= read -r key; do
        [ -z "$key" ] && continue
        esc=$(printf '%s' "$key" | sed 's/\./\\./g')
        printf 's|^[[:space:]]*\\(%s=.*\\)$|%s \\1|\n' \
            "$esc" "$INJECTOR_NEUTRALIZE_TAG" >> "$INJECTOR_SEDFILE"
    done

    INJECTOR_OWN_KEYS=$(wc -l < "$INJECTOR_SEDFILE" | tr -d ' ')
    injector_log "our module owns $INJECTOR_OWN_KEYS system.prop key(s)" "OK"

    for INJECTOR_MOD_DIR in "$INJECTOR_MODROOT"/*/; do
        [ -d "$INJECTOR_MOD_DIR" ] || continue
        INJECTOR_MOD_NAME=$(basename "$INJECTOR_MOD_DIR")

        # Skip our own module
        [ "$INJECTOR_MOD_NAME" = "$INJECTOR_MODULE_ID" ] && continue

        INJECTOR_OTHER_SP="$INJECTOR_MOD_DIR/system.prop"
        [ -f "$INJECTOR_OTHER_SP" ] || continue

        if [ -f "$INJECTOR_MOD_DIR/disable" ]; then
            injector_log "skip $INJECTOR_MOD_NAME (disabled)"
            continue
        fi
        if [ -f "$INJECTOR_MOD_DIR/remove" ]; then
            injector_log "skip $INJECTOR_MOD_NAME (pending remove)"
            continue
        fi

        INJECTOR_BACKUP_EXISTED=0
        if [ -f "$INJECTOR_OTHER_SP.malasmalasmalas.bak" ]; then
            INJECTOR_BACKUP_EXISTED=1
        else
            cp "$INJECTOR_OTHER_SP" "$INJECTOR_OTHER_SP.malasmalasmalas.bak"
        fi

        INJECTOR_BEFORE=$(grep -c "^$INJECTOR_NEUTRALIZE_TAG" "$INJECTOR_OTHER_SP" 2>/dev/null)
        [ -z "$INJECTOR_BEFORE" ] && INJECTOR_BEFORE=0

        sed -i -f "$INJECTOR_SEDFILE" "$INJECTOR_OTHER_SP" 2>/dev/null

        INJECTOR_AFTER=$(grep -c "^$INJECTOR_NEUTRALIZE_TAG" "$INJECTOR_OTHER_SP" 2>/dev/null)
        [ -z "$INJECTOR_AFTER" ] && INJECTOR_AFTER=0
        INJECTOR_NEW=$((INJECTOR_AFTER - INJECTOR_BEFORE))

        if [ "$INJECTOR_AFTER" -gt 0 ]; then
            INJECTOR_CONFLICT_MODS=$((INJECTOR_CONFLICT_MODS + 1))
            INJECTOR_CONFLICT_KEYS=$((INJECTOR_CONFLICT_KEYS + INJECTOR_NEW))
            injector_log "$INJECTOR_MOD_NAME: $INJECTOR_AFTER key(s) neutralized total (+$INJECTOR_NEW this run)" "OK"
        elif [ "$INJECTOR_BACKUP_EXISTED" -eq 0 ]; then
            rm -f "$INJECTOR_OTHER_SP.malasmalasmalas.bak"
            injector_log "$INJECTOR_MOD_NAME: no conflicts"
        else
            injector_log "$INJECTOR_MOD_NAME: no conflicts (prior backup retained)"
        fi
    done

    rm -f "$INJECTOR_SEDFILE"
    injector_log "summary: $INJECTOR_CONFLICT_KEYS key(s) neutralized across $INJECTOR_CONFLICT_MODS module(s)" "OK"
fi

###############################################################################
# settings_global / settings_secure sync
###############################################################################

injector_step "Sync settings_global / settings_secure"
INJECTOR_SG="/data/system/users/0/settings_global.xml"
if [ -f "$INJECTOR_SG" ]; then
    sed -i "s|\(name=\"device_name\"[^/]*value=\"\)[^\"]*\(\"\)|\1$INJECTOR_MODEL\2|" "$INJECTOR_SG"
    sed -i "s|\(name=\"database_creation_buildid\"[^/]*value=\"\)[^\"]*\(\"\)|\1$INJECTOR_BUILDID\2|" "$INJECTOR_SG"
fi
INJECTOR_SS="/data/system/users/0/settings_secure.xml"
if [ -f "$INJECTOR_SS" ]; then
    sed -i "s|\(name=\"bluetooth_name\"[^/]*value=\"\)[^\"]*\(\"\)|\1$INJECTOR_MODEL\2|" "$INJECTOR_SS"
fi

###############################################################################
# Rewind system date -30 days (toybox-safe)
###############################################################################

injector_step "Rewind system date -30 days"
settings put global auto_time 0 2>/dev/null
settings put global auto_time_zone 0 2>/dev/null

INJECTOR_NOW_S=$(date +%s)
INJECTOR_TARGET_S=$((INJECTOR_NOW_S - 30 * 86400))
INJECTOR_SET_ARG=$(injector_epoch_to_setdate_arg $INJECTOR_TARGET_S)
injector_log "target epoch=$INJECTOR_TARGET_S setdate-arg=$INJECTOR_SET_ARG"

if date "$INJECTOR_SET_ARG" >/dev/null 2>&1; then
    INJECTOR_NEW_S=$(date +%s)
    INJECTOR_DIFF=$((INJECTOR_NOW_S - INJECTOR_NEW_S))
    if [ $INJECTOR_DIFF -gt 86400 ]; then
        injector_log "date rewound: now=$(date) (delta=${INJECTOR_DIFF}s)" "OK"
    else
        injector_log "date returned 0 but clock didn't move" "WARN"
    fi
else
    injector_log "date $INJECTOR_SET_ARG FAILED" "ERR"
fi

###############################################################################
# Reboot
###############################################################################

injector_step "DONE — rebooting in 5s"
injector_log "Module: $INJECTOR_MODULE_DIR"
injector_log "Log:    $INJECTOR_LOG"
sleep 5
sync
reboot
