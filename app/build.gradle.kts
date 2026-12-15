import groovy.json.JsonSlurper
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// js/ generates these from the vendored upstream (`npm run build` in js/)
val generatedAssets = listOf("preload.js", "config-defaults.json", "identity.json")
val assetsDir = layout.projectDirectory.dir("src/main/assets")

// the port's own version; the full versionName also carries the upstream VacuumTube version
val portVersionCode = 1
val portVersion = "0.1.0"

val upstreamVersion: String = assetsDir.file("identity.json").asFile.let { file ->
    if (file.exists()) {
        @Suppress("UNCHECKED_CAST")
        (JsonSlurper().parse(file) as Map<String, Any>)["version"] as String
    } else {
        "unknown"
    }
}

// release signing: a properties file outside the repo (storeFile, storePassword, keyAlias,
// keyPassword), named by -PvtKeystore=<path> or the VT_KEYSTORE environment variable.
// Without one, release builds are signed with the debug key (fine for your own sideloading).
val releaseKeystore = ((findProperty("vtKeystore") as String?) ?: System.getenv("VT_KEYSTORE"))
    ?.let { file(it) }
    ?.takeIf { it.isFile }
    ?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }

android {
    namespace = "io.github.ellisjm69.vacuumtube"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.ellisjm69.vacuumtube"
        minSdk = 24
        targetSdk = 36
        versionCode = portVersionCode
        versionName = "$portVersion+vt$upstreamVersion"

        buildConfigField("String", "PORT_VERSION", "\"$portVersion\"")
        buildConfigField("String", "PROJECT_URL", "\"https://github.com/ellisjm69/VacuumTube-AndroidTV\"")
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore.getProperty("storeFile"))
                storePassword = releaseKeystore.getProperty("storePassword")
                keyAlias = releaseKeystore.getProperty("keyAlias")
                keyPassword = releaseKeystore.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            // -PvtReleaseTest installs the minified build next to an existing one, for checking it on a device
            if (findProperty("vtReleaseTest") != null) applicationIdSuffix = ".releasetest"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(libs.androidx.activity)
    implementation(libs.androidx.core)
    implementation(libs.androidx.webkit)

    testImplementation(libs.junit)
    testImplementation(libs.orgjson)
}

// fail early with a useful message instead of shipping an app with no preload
val checkGeneratedAssets = tasks.register("checkGeneratedAssets") {
    val files = generatedAssets.map { assetsDir.file(it).asFile }
    inputs.files(files).optional()
    doLast {
        val missing = files.filterNot { it.exists() }.map { it.name }
        if (missing.isNotEmpty()) {
            throw GradleException(
                "Missing generated assets: ${missing.joinToString()}. Run `npm ci && npm run build` in js/ first."
            )
        }
    }
}

tasks.named("preBuild") {
    dependsOn(checkGeneratedAssets)
}
