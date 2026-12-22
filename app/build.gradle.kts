import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

val releaseKeystorePath = System.getenv("ANDROID_KEYSTORE_PATH")

android {
    namespace = "top.himenosena.yinyangorb"
    compileSdk = 36

    defaultConfig {
        applicationId = "top.himenosena.yinyangorb"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = false
        }
    }

    signingConfigs {
        if (!releaseKeystorePath.isNullOrBlank()) {
            create("release") {
                storeFile = file(releaseKeystorePath)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
            all {
                it.systemProperty("robolectric.dependency.repo.url", "https://maven.aliyun.com/repository/public")
                it.systemProperty("robolectric.dependency.repo.id", "aliyun")
                it.systemProperty("robolectric.graphicsMode", "NATIVE")
                it.jvmArgs("-Xmx2048m")
            }
        }
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/LICENSE.md",
                "META-INF/LICENSE-notice.md",
                "META-INF/AL2.0",
                "META-INF/LGPL2.1"
            )
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.material)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.mlkit.text.chinese)
    implementation(libs.mlkit.text.japanese)

    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.test.junit)
    testImplementation(libs.androidx.test.espresso.core)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)

    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
}

// ---------------------------------------------------------------------------
// Static checks (R1/R2/R3) wired into `check`.
// ---------------------------------------------------------------------------
val mainJavaRoot = layout.projectDirectory.dir("src/main/java/top/himenosena/yinyangorb")

fun registerSourceCheck(
    taskName: String,
    directory: String,
    forbidden: Regex,
    message: String
) = tasks.register(taskName) {
    val root = mainJavaRoot
    val projectRoot = layout.projectDirectory.asFile
    doLast {
        val dir = root.dir(directory).asFile
        val offenders = dir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { file -> file.readLines().any { forbidden.containsMatchIn(it) } }
            .map { it.relativeTo(projectRoot).path.replace('\\', '/') }
            .toList()
        if (offenders.isNotEmpty()) {
            throw GradleException("$message: ${offenders.joinToString()}")
        }
    }
}

val checkCoreNoAndroid = registerSourceCheck(
    taskName = "checkCoreNoAndroid",
    directory = "core",
    forbidden = Regex("^\\s*import\\s+(android|androidx)\\."),
    message = "R1 violation: core.* must not import android/androidx"
)

val checkPlatformNoThresholds = registerSourceCheck(
    taskName = "checkPlatformNoThresholds",
    directory = "platform",
    forbidden = Regex("\\b(12|500|3000|5|100)\\b"),
    message = "R2 violation: platform.* must not contain business thresholds (12/500/3000/5/100)"
)

val checkUiNoPlatform = registerSourceCheck(
    taskName = "checkUiNoPlatform",
    directory = "ui",
    forbidden = Regex("top\\.himenosena\\.yinyangorb\\.platform"),
    message = "R3 violation: ui.* must not import platform.*"
)

tasks.named("check") {
    dependsOn(checkCoreNoAndroid, checkPlatformNoThresholds, checkUiNoPlatform)
}
