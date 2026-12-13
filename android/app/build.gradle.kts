plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.sikorokoro44.cloudopencode"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.sikorokoro44.cloudopencode"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "0.4.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val configuredBaseUrl = System.getenv("CLOUD_BASE_URL") ?: ""
    val configuredHostAllowlist = System.getenv("CLOUD_HOST_ALLOWLIST") ?: ""
    fun buildConfigString(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            // Debug builds stay hermetic unless CI supplies an explicit backend.
            buildConfigField("String", "CLOUD_BASE_URL", buildConfigString(configuredBaseUrl))
            buildConfigField("String", "CLOUD_HOST_ALLOWLIST", buildConfigString(configuredHostAllowlist))
        }
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Public, non-secret endpoint. Release CI overrides this with CLOUD_BASE_URL.
            buildConfigField(
                "String",
                "CLOUD_BASE_URL",
                buildConfigString(configuredBaseUrl.ifBlank { "https://cloud-opencode-backend-52iv.onrender.com" }),
            )
            // Optional comma-separated HTTPS host allowlist. Empty permits any HTTPS host.
            buildConfigField("String", "CLOUD_HOST_ALLOWLIST", buildConfigString(configuredHostAllowlist))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20260814")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}