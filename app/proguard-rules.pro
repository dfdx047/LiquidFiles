# =============================================================
# LiquidFiles — Regras ProGuard/R8 para build Release (minify)
# Regras de keep seguras para evitar crash em release.
# =============================================================

# ---------- Motor Nativo JNI (libliquidfiles_archive.so — NEON / Multi-core) ----------
-keep class com.dfdx047.liquidfiles.data.archive.NativeArchiveBridge { *; }
-keep interface com.dfdx047.liquidfiles.data.archive.NativeProgressCallback { *; }

# ---------- Shizuku (binder/AIDL — carregado por reflection) ----------
-keep class rikka.shizuku.** { *; }
-keep interface rikka.shizuku.** { *; }
-dontwarn rikka.shizuku.**

# Serviço AIDL de arquivos via Shizuku (Stub/asInterface e UserService via reflection)
-keep class com.dfdx047.liquidfiles.shizuku.** { *; }
-keep interface com.dfdx047.liquidfiles.shizuku.** { *; }
-keep class com.dfdx047.liquidfiles.data.backend.shizuku.LiquidFilesUserService { *; }

# ---------- ZIP com senha AES-256 (zip4j — usa reflection p/ cifras) ----------
-keep class net.lingala.zip4j.** { *; }
-dontwarn net.lingala.zip4j.**

# ---------- Commons Compress (7z/TAR — registra compressores via reflection) ----------
-keep class org.apache.commons.compress.** { *; }
-keep interface org.apache.commons.compress.** { *; }
-dontwarn org.apache.commons.compress.**

# ---------- XZ for Java (LZMA2/XZ exigido por 7z e tar.xz) ----------
-keep class org.tukaani.xz.** { *; }
-dontwarn org.tukaani.xz.**

# ---------- Kotlin Coroutines ----------
# Regra oficial recomendada (campos volatile usados internamente)
-keepclassmembers class kotlinx.coroutines.** { volatile <fields>; }
-keep class kotlinx.coroutines.** { *; }
-dontwarn kotlinx.coroutines.**

# ---------- Android/Compose (defesas extras) ----------
# Classes referenciadas pelo Manifest (Activity/Service/Provider) já são
# preservadas automaticamente pelo AGP; mantemos apenas Parcelable/Enum.
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Mensagens de stack trace legíveis em crash (release)
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ---------- kotlinx.serialization (SavedSafFolder, TrashItem, ArchiveJournal) ----------
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.dfdx047.liquidfiles.**$$serializer { *; }
-keepclassmembers class com.dfdx047.liquidfiles.** {
    *** Companion;
}
-keepclasseswithmembers class com.dfdx047.liquidfiles.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# ---------- Coil 3 ----------
-dontwarn coil3.**

# ---------- Rede Local (SMBJ / Apache Commons Net / BouncyCastle) ----------
-keep class com.dfdx047.liquidfiles.data.network.** { *; }
-keep class com.dfdx047.liquidfiles.data.update.** { *; }
-keep class com.hierynomus.** { *; }
-dontwarn com.hierynomus.**
-keep class net.engio.mbassy.** { *; }
-dontwarn net.engio.mbassy.**
-keep class org.apache.commons.net.** { *; }
-dontwarn org.apache.commons.net.**
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn org.slf4j.**
-dontwarn javax.naming.**
-dontwarn javax.security.**

# ---------- Nuvem (OkHttp / WebDAV / S3 / OAuth PKCE) ----------
-keep class com.dfdx047.liquidfiles.data.cloud.** { *; }
-keep interface com.dfdx047.liquidfiles.data.cloud.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn com.google.android.gms.**

# ---------- Ferramentas APK (apksig / AXML / DocProvider) ----------
-keep class com.dfdx047.liquidfiles.data.apk.** { *; }
-keep class com.android.apksig.** { *; }
-dontwarn com.android.apksig.**
