import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Токен бэкенда лежит в local.properties (файл в .gitignore, в репозиторий не попадает):
//   backend.token=<ваш токен>
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val backendToken: String = localProperties.getProperty("backend.token", "").trim()
val yandexClientId: String = localProperties.getProperty(
    "yandex.client.id",
    "0d0970774e284fa8ba9ff70b6b06479a",
).trim()

android {
    namespace = "ru.kurbanov.weatherlog"
    compileSdk = 35

    defaultConfig {
        applicationId = "ru.kurbanov.weatherlog"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "BACKEND_URL", "\"https://hive.mrdekk.ru/todo/\"")
        buildConfigField("String", "BACKEND_TOKEN", "\"$backendToken\"")
        manifestPlaceholders["YANDEX_CLIENT_ID"] = yandexClientId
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
    // Экспортированные схемы Room нужны MigrationTestHelper в androidTest.
    sourceSets {
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

// Room экспортирует схему базы в app/schemas/<версия>.json — эти файлы коммитим в git.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// logback-android нужен только на устройстве. В unit-тестах на JVM он не запускается:
// там SLF4J без реализации молча превращается в заглушку.
configurations.configureEach {
    if (name.contains("UnitTest", ignoreCase = true)) {
        exclude(group = "com.github.tony19", module = "logback-android")
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.gson)
    implementation(libs.yandex.auth)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material3)

    implementation(libs.slf4j.api)
    implementation(libs.logback.android)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.org.json)

    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.kotlinx.coroutines.android)
}
