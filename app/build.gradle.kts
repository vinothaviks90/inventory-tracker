import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    // Generate Room implementations as Kotlin (compiled in-process by kotlinc)
    // instead of Java, which would require a forked javac worker process.
    arg("room.generateKotlin", "true")
}

android {
    namespace = "ca.inventorytracker"
    compileSdk = 35

    // Stable signing (v1.0.5+): the sandbox's Android debug key is ephemeral
    // (regenerated whenever the build VM is replaced), and Android refuses to
    // update an app whose signature changed — v1.0.3/v1.0.4 would not install
    // over v1.0.2 for exactly that reason. All builds are therefore signed
    // with the dedicated keystore in ~/workspace/tools/ (credentials in
    // inventorytracker-signing.properties next to it). Falls back to the
    // default debug key only when that file is absent (e.g. a standalone
    // source build outside this workspace).
    signingConfigs {
        create("stable") {
            val propsFile = file("/home/hatch/workspace/tools/inventorytracker-signing.properties")
            if (propsFile.exists()) {
                val props = Properties().apply { propsFile.inputStream().use { load(it) } }
                storeFile = file("/home/hatch/workspace/tools/inventorytracker.jks")
                storePassword = props.getProperty("storePassword")
                keyAlias = "inventorytracker"
                keyPassword = props.getProperty("keyPassword")
            }
        }
    }
    buildTypes {
        getByName("debug") {
            val stable = signingConfigs.getByName("stable")
            if (stable.storeFile?.exists() == true) signingConfig = stable
        }
        getByName("release") {
            val stable = signingConfigs.getByName("stable")
            if (stable.storeFile?.exists() == true) signingConfig = stable
        }
    }

    defaultConfig {
        applicationId = "ca.inventorytracker"
        minSdk = 26
        targetSdk = 35
        versionCode = 6
        versionName = "1.0.5"
        multiDexEnabled = true
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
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
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("org.apache.poi:poi-ooxml:5.2.5")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// Compile Java sources in-process instead of in a forked compiler daemon.
tasks.withType<JavaCompile>().configureEach {
    options.isFork = false
}
