import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Release signing comes only from these env vars. There is no fallback to the debug key.
// Without them the release APK is unsigned, as F-Droid needs.
val releaseSigningVars = listOf("RELEASE_KEYSTORE_FILE", "RELEASE_KEYSTORE_PASSWORD", "RELEASE_KEY_ALIAS", "RELEASE_KEY_PASSWORD")
val missingReleaseVars = releaseSigningVars.filter { System.getenv(it).isNullOrEmpty() }

android {
    namespace = "app.accounting"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.gregoriocordero.accounting"
        minSdk = 26
        targetSdk = 36
        // Plain literals: F-Droid reads them with a regular expression and never runs this file.
        // The code is major*10000 + minor*100 + patch. It must only grow, or Android refuses the update.
        versionCode = 30002
        versionName = "3.0.2"
    }

    // This block is encrypted with a Google key, F-Droid's scanner reports it.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    signingConfigs {
        if (missingReleaseVars.isEmpty()) {
            create("release") {
                storeFile = file(System.getenv("RELEASE_KEYSTORE_FILE"))
                storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Git state would make the APK differ between two builds of the same source.
            vcsInfo.include = false
            if (missingReleaseVars.isEmpty()) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

// Room writes one JSON per schema version here; CI fails if the committed files change without a new version.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// The store changelogs (fastlane/metadata, one text per version code and language) go into the APK as assets, for the
// What's new dialog (update/WhatsNew.kt). Only the .txt files: the store pictures stay out.
abstract class ChangelogAssets : DefaultTask() {
    @get:InputDirectory
    abstract val source: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copyTexts() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        for (locale in listOf("en-US", "it-IT")) {
            val files = source.get().asFile.resolve("$locale/changelogs").listFiles { f -> f.name.endsWith(".txt") }
                ?: throw GradleException("No changelogs for $locale")
            val target = out.resolve("changelogs/$locale").apply { mkdirs() }
            files.forEach { it.copyTo(target.resolve(it.name)) }
        }
    }
}

val changelogAssets = tasks.register<ChangelogAssets>("changelogAssets") {
    source.set(rootProject.layout.projectDirectory.dir("fastlane/metadata/android"))
    outputDir.set(layout.buildDirectory.dir("generated/changelogAssets"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(changelogAssets, ChangelogAssets::outputDir)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    // App lock. biometric 1.4.0 needs compileSdk 36.1; 1.1.0 is the newest stable that builds with compileSdk 36.
    implementation(libs.androidx.biometric)
    // biometric 1.1.0 brings fragment 1.2.5, whose FragmentActivity rejects the request codes of registerForActivityResult; 1.3+ does not.
    implementation(libs.androidx.fragment)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
