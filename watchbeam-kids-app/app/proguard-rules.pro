# Keep WatchBeam, libadb-android, SPAKE2 JNI, Conscrypt, apksig, and required BouncyCastle crypto classes
-keep class com.joe.watchbeam.** { *; }
-keep class io.github.muntashirakon.adb.** { *; }
-keep class org.conscrypt.** { *; }
-keep class com.android.apksig.** { *; }
-keep class org.bouncycastle.crypto.digests.SHA256Digest { *; }
-keep class org.bouncycastle.crypto.engines.AESEngine { *; }
-keep class org.bouncycastle.crypto.generators.HKDFBytesGenerator { *; }
-keep class org.bouncycastle.crypto.modes.GCMBlockCipher { *; }
-keep class org.bouncycastle.crypto.modes.GCMModeCipher { *; }
-keep class org.bouncycastle.crypto.params.** { *; }
-keep class org.bouncycastle.util.encoders.Base64 { *; }

# Keep JavascriptInterface methods for WatchFaceRunnerActivity WebView bridge
-keepattributes *Annotation*
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Optional JVM/Android APIs safe to ignore in R8
-dontwarn org.conscrypt.**
-dontwarn com.android.apksig.**
-dontwarn javax.naming.**
-dontwarn java.lang.instrument.**
-dontwarn org.bouncycastle.**
