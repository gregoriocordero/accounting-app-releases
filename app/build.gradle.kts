import org.gradle.api.execution.TaskExecutionGraph
import org.gradle.kotlin.dsl.closureOf
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Version from -PappVersion=MAJOR.MINOR.PATCH (scripts/release.sh passes the release version). versionCode must only grow,
// or Android refuses to install the update over the old app and the user would lose the data.
val appVersion: String = (findProperty("appVersion") as String?) ?: "1.0.0"
val appVersionCode: Int = run {
    val parts = Regex("""(\d+)\.(\d+)\.(\d+)""").matchEntire(appVersion)?.destructured
        ?: throw GradleException("appVersion '$appVersion' must be MAJOR.MINOR.PATCH with numbers only, e.g. 1.2.3")
    val (major, minor, patch) = parts.toList().map { it.toLong() }
    if (minor >= 100 || patch >= 100) {
        throw GradleException("appVersion '$appVersion': minor and patch must be below 100 (versionCode = major*10000 + minor*100 + patch)")
    }
    val code = major * 10000 + minor * 100 + patch
    if (code > Int.MAX_VALUE) throw GradleException("appVersion '$appVersion' gives a versionCode above ${Int.MAX_VALUE}")
    code.toInt()
}

// Release signing comes only from these env vars. There is no fallback to the debug key.
val releaseSigningVars = listOf("RELEASE_KEYSTORE_FILE", "RELEASE_KEYSTORE_PASSWORD", "RELEASE_KEY_ALIAS", "RELEASE_KEY_PASSWORD")
val missingReleaseVars = releaseSigningVars.filter { System.getenv(it).isNullOrEmpty() }

gradle.taskGraph.whenReady(
    closureOf<TaskExecutionGraph> {
        if (missingReleaseVars.isNotEmpty() && allTasks.any { it.name.matches(Regex("(assemble|bundle|install)Release")) }) {
            throw GradleException(
                "Release build needs signing env vars that are not set: ${missingReleaseVars.joinToString(", ")}. " +
                    "Debug builds do not need them. See .github/workflows/release.yml.",
            )
        }
    },
)

android {
    namespace = "app.accounting"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.accounting"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersion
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
