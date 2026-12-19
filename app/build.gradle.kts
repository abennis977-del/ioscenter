plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.ioscenter"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.ioscenter"
        minSdk = 24
        // targetSdk 28 عمداً: يسمح بتشغيل الواي فاي والبلوتوث مباشرة من التطبيق
        // ويُبقي رؤية كل التطبيقات (لعرض أيقونات الإشعارات) بدون أذونات إضافية.
        targetSdk = 28
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
        abortOnError = false
        checkReleaseBuilds = false
    }
}
