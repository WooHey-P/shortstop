plugins {
    alias(libs.plugins.android.application)
}

// 배포하지 않는 테스트 앱. 패키지 이름이 같아야 view id가 Instagram과 똑같이 보인다.
android {
    namespace = "fixture"
    compileSdk {
        version = release(36) { minorApiLevel = 1 }
    }
    defaultConfig {
        applicationId = "com.instagram.android"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "fixture"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { checkReleaseBuilds = false; abortOnError = false }
}
