plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// GitHub Actions 빌드 번호를 버전으로 사용 → 새 APK를 덮어 설치할 수 있음
val buildNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "com.sise.widget"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.sise.widget"
        minSdk = 26
        targetSdk = 34
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
    }

    // 고정 서명키: 빌드가 바뀌어도 서명이 같아서 삭제 없이 업데이트 설치 가능
    signingConfigs {
        create("fixed") {
            storeFile = file("keystore/sise-widget.jks")
            storePassword = "sisewidget"
            keyAlias = "sise"
            keyPassword = "sisewidget"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("fixed")
        }
        debug {
            signingConfig = signingConfigs.getByName("fixed")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
