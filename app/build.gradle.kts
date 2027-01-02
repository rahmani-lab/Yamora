plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.rahmanilab.yamora"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.rahmanilab.yamora"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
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
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        // B2.4e: the performance-verification build (docs/engineering/B2.4_COMPLETION_REPORT.md, "Release-like
        // benchmark build"). Release-like for the runtime: NOT debuggable, so ART runs it as it runs a release app (its
        // fast interpreter and optimizing JIT; a debuggable app gets neither). Its own application id and name, so it
        // installs beside every other Yamora with its own data and can never read, overwrite or delete theirs. Signed
        // with the local debug key so it can be installed for measurement; never distributed. R8 is off so the
        // in-process benchmarks can call the app's code; R8 usually makes code faster, so its figures are conservative.
        create("benchmark") {
            initWith(getByName("release"))
            applicationIdSuffix = ".benchmark"
            versionNameSuffix = "-benchmark"
            isDebuggable = false
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }

    // The instrumented tests run against the debug build unless -Pyamora.testBuildType=benchmark selects the benchmark
    // build (B2.4e); CI and the device checklists name it explicitly.
    testBuildType = (project.findProperty("yamora.testBuildType") as String?) ?: "debug"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
        }
    }

    // Test-only: the committed Room schema files (app/schemas) are packaged as androidTest assets so
    // MigrationTestHelper can build databases from the real exported schemas. No effect on the app APK.
    sourceSets {
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
        // The genuine Lexico 1a files (B2.0.3), shared with the JVM tests: assets path "lexico-v1a/…".
        getByName("androidTest").assets.srcDir("$projectDir/src/test/resources/legacy")
        // The benchmark build carries the debug build's process-termination test service, which the instrumented
        // sources reference (never started by the app itself); see src/benchmark/AndroidManifest.xml.
        getByName("benchmark").java.srcDir("$projectDir/src/debug/java")
    }
}

// The JVM target for Kotlin (M3a): Kotlin 2.2+ removed android { kotlinOptions }; the same target, through compilerOptions.
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// Export the Room schema so migrations can be validated and tracked in version control.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    // Core
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)

    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.navigation.compose)

    // Room
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // DataStore + WorkManager
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)

    // Image loading
    implementation(libs.coil.compose)

    // Native Android 12+ splash screen (with backport)
    implementation(libs.androidx.core.splashscreen)

    // Installs the app's Baseline Profile (src/main/baseline-prof.txt, B2.4e) where the store does not, e.g. a sideloaded
    // APK: written on first launch, compiled by Android's background optimization. 1.4.0+ supports API 35 and later.
    implementation(libs.androidx.profileinstaller)

    // On-device (offline) translation — no API key; language models are downloaded once
    implementation(libs.mlkit.translate)

    // Serialization (Room type converters)
    implementation(libs.kotlinx.serialization.json)

    // Unit tests
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    // Instrumented tests
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.room.testing)

    // Debug tooling
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    // The benchmark build (B2.4e) hosts the Compose benchmarks' test activity, as the debug build does. The same
    // artifact and version (from the BOM): no new dependency.
    "benchmarkImplementation"(libs.androidx.compose.ui.test.manifest)
}

// Security constraints for build tooling only (KSP processor classpaths and AGP test tooling); app classpaths untouched.
apply(from = rootProject.file("gradle/security-constraints.gradle.kts"))
