// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Assinatura release: credenciais em keystore.properties (NUNCA commitar)
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(FileInputStream(keystorePropertiesFile))
}

// Credenciais OAuth opcionais para nuvem (lidas de local.properties; NUNCA commitar)
val localPropertiesFile = rootProject.file("local.properties")
val localProperties = Properties()
if (localPropertiesFile.exists()) {
    localProperties.load(FileInputStream(localPropertiesFile))
}
fun localPropQuoted(key: String): String {
    val raw = localProperties.getProperty(key, "").trim()
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
    return "\"$raw\""
}

android {
    namespace = "com.dfdx047.liquidfiles"
    compileSdk = 35
    ndkVersion = "28.2.13676358"

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    defaultConfig {
        applicationId = "com.dfdx047.liquidfiles"
        minSdk = 29
        targetSdk = 35
        versionCode = 10
        versionName = "0.6.2-beta"

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }

        buildConfigField("String", "CLOUD_GOOGLE_CLIENT_ID", localPropQuoted("CLOUD_GOOGLE_CLIENT_ID"))
        buildConfigField("String", "CLOUD_ONEDRIVE_CLIENT_ID", localPropQuoted("CLOUD_ONEDRIVE_CLIENT_ID"))
        buildConfigField("String", "CLOUD_DROPBOX_CLIENT_ID", localPropQuoted("CLOUD_DROPBOX_CLIENT_ID"))
    }

    signingConfigs {
        create("release") {
            if (keystorePropertiesFile.exists()) {
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (keystorePropertiesFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests.all {
            // Harness de bancada (ApkToolsHarnessTest / ArchiveHarnessTest): pasta de entrada opcional.
            it.systemProperty("lf.apk.dir", System.getProperty("lf.apk.dir") ?: "")
            it.systemProperty("lf.archive.dir", System.getProperty("lf.archive.dir") ?: "")
            it.maxHeapSize = "1g"
        }
    }

    buildFeatures {
        compose = true
        aidl = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/INDEX.LIST",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
                "META-INF/*.SF",
                "META-INF/*.DSA",
                "META-INF/*.RSA",
            )
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.09.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.documentfile:documentfile:1.1.0")
    implementation("androidx.work:work-runtime-ktx:2.10.5") // automação: regras periódicas

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Shizuku (modo ADB/root via servidor Shizuku) — Maven Central
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")

    // Fase 2 — motor de compactação/extração multi-formato (Maven Central)
    implementation("org.apache.commons:commons-compress:1.27.1")   // 7z, tar, tar.gz, tar.bz2, tar.xz, tar.lz4, zip
    implementation("org.tukaani:xz:1.10")                           // LZMA2/XZ (exigido pelo 7z e tar.xz)
    implementation("net.lingala.zip4j:zip4j:2.11.5")                // ZIP com senha AES-256

    // Etapa 1 — base para as próximas etapas (lixeira, miniaturas, rotas tipadas)
    implementation("androidx.datastore:datastore-preferences:1.1.7") // preferências reativas (base da Etapa 2)
    implementation("io.coil-kt.coil3:coil-compose:3.3.0")            // Coil 3 — carregamento de imagens/miniaturas
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0") // rotas tipadas/serialização

    // Rede local (clientes SMB2/3 e FTP/FTPS)
    implementation("com.hierynomus:smbj:0.13.0")
    implementation("commons-net:commons-net:3.11.1")

    // Armazenamento em Nuvem (OkHttp REST/WebDAV/S3 + Custom Tabs OAuth 2.0 PKCE + Google Drive nativo)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.browser:browser:1.8.0")
    implementation("com.google.android.gms:play-services-auth:21.3.0")

    // Ferramentas APK: assinatura v1/v2/v3 oficial do Android
    implementation("com.android.tools.build:apksig:8.7.3")

    // libarchive (JNI) — leitura de RAR v4/RAR5 e .tar.zst (Maven Central)
    implementation("me.zhanghai.android.libarchive:library:1.1.6")

    testImplementation("junit:junit:4.13.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
}