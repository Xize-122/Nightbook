import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) file.inputStream().use(::load)
}

android {
    namespace = "com.nazuna.nightbook"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.nightbook.journal"
        minSdk = 26
        targetSdk = 34
        versionCode = 22
        versionName = "0.5.1.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        val storePath = localProps.getProperty("NIGHTBOOK_PUBLIC_STORE_FILE")
            ?: System.getenv("NIGHTBOOK_PUBLIC_STORE_FILE")
        if (!storePath.isNullOrBlank() && file(storePath).isFile) {
            create("release") {
                storeFile = file(storePath)
                storePassword = localProps.getProperty("NIGHTBOOK_PUBLIC_STORE_PASSWORD")
                    ?: System.getenv("NIGHTBOOK_PUBLIC_STORE_PASSWORD") ?: ""
                keyAlias = localProps.getProperty("NIGHTBOOK_PUBLIC_KEY_ALIAS")
                    ?: System.getenv("NIGHTBOOK_PUBLIC_KEY_ALIAS") ?: ""
                keyPassword = localProps.getProperty("NIGHTBOOK_PUBLIC_KEY_PASSWORD")
                    ?: System.getenv("NIGHTBOOK_PUBLIC_KEY_PASSWORD") ?: ""
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    sourceSets.getByName("androidTest").assets.srcDir("schemas")

    buildFeatures {
        compose = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.room:room-testing:2.6.1")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.navigation:navigation-compose:2.7.7")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("io.coil-kt:coil-compose:2.6.0")
    implementation("androidx.exifinterface:exifinterface:1.4.2")
}
