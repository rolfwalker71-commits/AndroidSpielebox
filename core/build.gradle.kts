plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Spielserver für das Spiel übers Internet; für Tests z. B. -PhubUrl=ws://10.0.2.2:5467/ws (nur Debug erlaubt ws://).
val hubUrl = providers.gradleProperty("hubUrl").getOrElse("wss://gamehub.rolfwalker.ch/ws")

android {
    namespace = "ch.rolfwalker.spielebox.core"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig {
        minSdk = 26
        buildConfigField("String", "HUB_URL", "\"$hubUrl\"")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}

// Test mit echtem Hub nur, wenn HUB_TEST_URL gesetzt ist; ein anderer Wert führt die Tests neu aus.
tasks.withType<Test>().configureEach {
    inputs.property("hubTestUrl", providers.environmentVariable("HUB_TEST_URL").getOrElse(""))
}

dependencies {

    val bom = platform("androidx.compose:compose-bom:2026.11.01")
    api(bom)
    api("androidx.core:core-ktx:1.19.1")
    api("androidx.activity:activity-compose:1.13.0")
    api("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    api("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    api("androidx.compose.ui:ui")
    api("androidx.compose.foundation:foundation")
    api("androidx.compose.material3:material3")
    api("androidx.compose.material:material-icons-extended")
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    testImplementation("junit:junit:4.13.2")
}
