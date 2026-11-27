import groovy.json.JsonOutput
import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val releaseProperties = Properties().apply {
    rootProject.file("release.properties").inputStream().use { load(it) }
}
val releaseVersionCode = releaseProperties.getProperty("versionCode").toInt()
val releaseVersionName = releaseProperties.getProperty("versionName")
require(releaseVersionCode in 1..2_100_000_000) { "Invalid versionCode" }
require(releaseVersionName.matches(Regex("""\d+\.\d+\.\d+"""))) { "Use a stable versionName: X.Y.Z" }
val githubRepository = providers.gradleProperty("githubRepository")
    .orElse(providers.environmentVariable("GITHUB_REPOSITORY"))
    .getOrElse(releaseProperties.getProperty("githubRepository", "")).trim()
require(githubRepository.isEmpty() || githubRepository.matches(Regex("""[A-Za-z0-9-]+/[A-Za-z0-9_.-]+"""))) {
    "githubRepository must be owner/repository"
}
val keystorePath = providers.environmentVariable("ANDROID_KEYSTORE_PATH").orNull
val keystorePassword = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD").orNull
val signingKeyAlias = providers.environmentVariable("ANDROID_KEY_ALIAS").orNull
val signingKeyPassword = providers.environmentVariable("ANDROID_KEY_PASSWORD").orNull

android {
    namespace = "com.homehub.widget"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.homehub.widget"
        minSdk = 31
        targetSdk = 36
        versionCode = releaseVersionCode
        versionName = releaseVersionName
        buildConfigField("String", "GITHUB_REPOSITORY", "\"$githubRepository\"")
    }

    signingConfigs {
        create("githubRelease") {
            if (!keystorePath.isNullOrBlank()) storeFile = file(keystorePath)
            storePassword = keystorePassword
            keyAlias = signingKeyAlias
            keyPassword = signingKeyPassword
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("githubRelease")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    val validateReleaseConfig = tasks.register("validateReleaseConfig") {
        doLast {
            require(githubRepository.isNotEmpty()) { "Set githubRepository or GITHUB_REPOSITORY for release builds" }
            require(listOf(keystorePath, keystorePassword, signingKeyAlias, signingKeyPassword).all { !it.isNullOrBlank() }) {
                "Set ANDROID_KEYSTORE_PATH, ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS and ANDROID_KEY_PASSWORD"
            }
            require(file(requireNotNull(keystorePath)).isFile) { "Release keystore does not exist" }
            val tag = providers.environmentVariable("GITHUB_REF_NAME").orNull
            if (providers.environmentVariable("GITHUB_REF_TYPE").orNull == "tag") {
                require(tag == "v$releaseVersionName") { "Tag must match versionName: v$releaseVersionName" }
            }
        }
    }
    tasks.matching { it.name == "preReleaseBuild" }.configureEach {
        dependsOn(validateReleaseConfig)
    }

    tasks.register("prepareRelease") {
        dependsOn("assembleRelease")
        doLast {
            val apk = layout.buildDirectory.file("outputs/apk/release/app-release.apk").get().asFile
            val destination = layout.buildDirectory.dir("github-release").get().asFile
            destination.mkdirs()
            apk.copyTo(destination.resolve("HomeHubWidget.apk"), overwrite = true)
            val sha256 = MessageDigest.getInstance("SHA-256").digest(apk.readBytes())
                .joinToString("") { "%02x".format(it) }
            val manifest = mapOf(
                "versionCode" to releaseVersionCode,
                "versionName" to releaseVersionName,
                "applicationId" to android.defaultConfig.applicationId,
                "minSdk" to android.defaultConfig.minSdk,
                "apk" to "HomeHubWidget.apk",
                "size" to apk.length(),
                "sha256" to sha256,
            )
            destination.resolve("update.json").writeText(JsonOutput.prettyPrint(JsonOutput.toJson(manifest)) + "\n")
        }
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    lint {
        // Glance's resource ColorProvider is library-restricted but is the only way to get live dynamic colors.
        disable += "RestrictedApi"
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.12.01")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.4")

    implementation("androidx.glance:glance-appwidget:1.2.0")
    implementation("androidx.work:work-runtime-ktx:2.11.0")
    implementation("com.caverock:androidsvg-aar:1.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20251224")
    testImplementation("org.robolectric:robolectric:4.16.1")
}
