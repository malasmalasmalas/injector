# Kotlin serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class io.injector.**$$serializer { *; }
-keepclassmembers class io.injector.** {
    *** Companion;
}
-keepclasseswithmembers class io.injector.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# libsu — uses reflection to load native shell helper
-keep class com.topjohnwu.superuser.** { *; }
-dontwarn com.topjohnwu.superuser.**

# AndroidViewModel — Compose viewModel() factory uses reflection on (Application) ctor
-keepclassmembers class * extends androidx.lifecycle.AndroidViewModel {
    <init>(android.app.Application);
}
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    <init>();
}

# Activities, Services, Receivers — manifest-referenced, must keep
-keep class io.injector.ui.MainActivity { *; }
-keep class io.injector.ui.RitualActivity { *; }
-keep class io.injector.ui.PostBootInstallerActivity { *; }
-keep class io.injector.widget.RitualWidget { *; }
-keep class io.injector.widget.BootReceiver { *; }
-keep class io.injector.InjectorApp { *; }

# Compose Material Icons — let R8 tree-shake unused icons.
# Each icon is a separate top-level `val` with stable references; R8 full
# mode resolves them fine without a blanket keep rule. The previous
# `-keep class androidx.compose.material.icons.**` was retaining the entire
# extended icon set (~2-4 MB) for the 11 icons we actually use.

# Keep SpoofProfile data class (serialized to JSON in Magisk module)
-keep class io.injector.common.SpoofProfile { *; }
-keep class io.injector.common.SpoofProfile$Companion { *; }

