plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.kolla.tweaks"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.kolla.tweaks"
        minSdk = 26
        targetSdk = 35
        // Bump for every release: Vector auto-hot-reload marks running targets stale by versionCode.
        versionCode = 2
        versionName = "2.0.0"
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            // Keeps the module DEX small: Vector reads every classesN.dex into SharedMemory
            // on each module load and maps all of it in every scoped process.
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources {
            // Keep META-INF/xposed/* in the APK (module.prop, java_init.list, scope.list).
            merges += "META-INF/xposed/*"
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // Compile-only: Vector's framework classloader supplies io.github.libxposed.api.* at runtime.
    // Never switch to implementation(): Vector rejects modules that bundle the API classes.
    // Vendored classes.jar of io.github.libxposed:api:102.0.0 (AAR requires compileSdk 37).
    compileOnly(files("libs/libxposed-api-102.0.0.jar"))

    // App-side libxposed service client (XposedService, XposedServiceHelper, XposedProvider).
    // Vendored classes.jar from io.github.libxposed:service:102.0.0 and :interface:102.0.0:
    // the published AARs declare minCompileSdk=37 and AGP 8.7.3 / compileSdk 35 refuses them.
    implementation(
        files(
            "libs/libxposed-service-102.0.0.jar",
            "libs/libxposed-interface-102.0.0.jar",
        )
    )

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Unit tests exercise the hooked-process host against the real libxposed API interfaces.
    testImplementation(files("libs/libxposed-api-102.0.0.jar"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("org.json:json:20240303")
}
