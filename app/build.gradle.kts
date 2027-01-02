plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    // The package of OwnTV, which soso tv grew from: the library looks some classes up under this name.
    namespace = "tv.own.owntv"
    compileSdk = 37

    defaultConfig {
        applicationId = "tv.soso.player"
        minSdk = 26
        targetSdk = 36
        // The workflow gives both, from the file VERSION. Anything built elsewhere counts as newer than every release.
        versionCode = System.getenv("VERSION_CODE")?.toInt() ?: 99999
        versionName = System.getenv("VERSION_NAME") ?: "99.99.99"
    }

    // Televisions are ARM. The other flavor is for the simulated ones, so that no download carries both.
    flavorDimensions += "abi"
    productFlavors {
        create("standard") { ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") } }
        create("x86_64") { ndk { abiFilters += "x86_64" } }
    }

    buildTypes {
        // Comes out unsigned: the key is kept outside the repository.
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // The languages of the pages. Without this, the libraries bring about eighty.
    androidResources { localeFilters += listOf("fr", "en") }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // The native libraries come stripped already.
    packaging { jniLibs { keepDebugSymbols += "**/*.so" } }

    testOptions { unitTests.isReturnDefaultValues = true }

    lint {
        fatal += "PluralsCandidate"
        disable += listOf("UnsafeOptInUsageError", "PropertyEscape")
    }
}

dependencies {
    // OwnTV's libraries: sources, database and settings, then the player. They always share one version.
    implementation(libs.owntv.core)
    implementation(libs.owntv.player.core)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.paging)
    implementation(libs.androidx.work.runtime)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.tv.material)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)

    implementation(libs.okhttp)
    implementation(libs.zxing.core) // the code to scan with a phone
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    implementation(platform(libs.koin.bom))
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)

    testImplementation(libs.junit)
    testImplementation(libs.org.json) // Android's own is an empty shell outside a device
}
