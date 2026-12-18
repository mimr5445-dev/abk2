# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# ─────────────────────────────────────────────────────────────────
# EnginePreview release rules (R8 shrink + obfuscate)
# ─────────────────────────────────────────────────────────────────

# Readable crash logs in the smoke test and in the field
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# The in-app update system must survive R8 untouched: it is the component
# that downloads delta patches, verifies signatures and installs updates.
-keep class com.example.update.** { *; }

# ViewModels are instantiated reflectively by the default ViewModel factory
-keepclassmembers class * extends androidx.lifecycle.ViewModel { <init>(...); }
-keepclassmembers class * extends androidx.lifecycle.AndroidViewModel { <init>(...); }

# Manifest entry points (also auto-kept by AAPT, kept here explicitly for safety)
-keep class androidx.core.content.FileProvider { *; }

# Filament engine + glTF loader are JNI-heavy: keep all native-facing classes
-keep class com.google.android.filament.** { *; }
-keep class com.google.android.filament.gltfio.** { *; }
-dontwarn com.google.android.filament.**
