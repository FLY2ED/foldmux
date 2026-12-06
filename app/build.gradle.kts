import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// 릴리스 서명 키는 저장소에 넣지 않는다. 루트에 keystore.properties가 있을 때만 서명하고,
// 없으면 서명 없는 APK가 나온다. 적는 법은 keystore.properties.example.
val keystore = rootProject.file("keystore.properties").takeIf { it.exists() }
    ?.let { file -> Properties().apply { file.inputStream().use(::load) } }

android {
    namespace = "io.github.fly2ed.foldmux"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.fly2ed.foldmux"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = rootProject.file(keystore.getProperty("storeFile"))
            storePassword = keystore.getProperty("storePassword")
            keyAlias = keystore.getProperty("keyAlias")
            keyPassword = keystore.getProperty("keyPassword")
        }
    }

    buildTypes {
        debug { buildConfigField("boolean", "DEV_TOOLS", "true") }
        release {
            buildConfigField("boolean", "DEV_TOOLS", "false")
            signingConfig = signingConfigs.findByName("release")
        }
        // 폴드에 자동 반영할 때 쓰는 빌드. 디버그 표시를 꺼서 애니메이션 속도가 실제 앱과 비슷하다.
        create("dev") {
            initWith(getByName("debug"))
            isDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("debug")
            buildConfigField("boolean", "DEV_TOOLS", "true")
        }
    }

    packaging {
        // BouncyCastle 묶음에 같은 이름의 설명 파일이 여러 개 들어 있다.
        resources.excludes += listOf("META-INF/versions/9/OSGI-INF/MANIFEST.MF", "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*")
        // termux의 libtermux.so는 기기 안에서 셸을 띄울 때만 쓴다. 우리는 SSH로만 붙어 쓰지 않고,
        // 4KB 정렬로 빌드돼 있어 16KB 페이지 기기에서 호환 경고가 뜬다.
        jniLibs.excludes += "**/libtermux.so"
    }

    // 에뮬레이터가 색 계산에 android.graphics.Color를 써서, JVM 테스트에서는 기본값(0)을 돌려주게 한다.
    testOptions { unitTests.isReturnDefaultValues = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.adaptive)
    implementation(libs.compose.unstyled)
    implementation(libs.haze)
    implementation(libs.haze.glass)
    implementation(libs.sshj)
    implementation(libs.termux.emulator)
    implementation(libs.termux.view)
    implementation(libs.coroutines.android)
    implementation(libs.bcprov)
    debugImplementation(libs.compose.ui.tooling)
    testImplementation(libs.junit)
}
