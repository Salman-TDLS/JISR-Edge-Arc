plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.jisrstudio.edgearc"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "com.jisrstudio.edgearc"
        minSdk = 31
        targetSdk = 36
        versionCode = 16
        versionName = "1.0.0"
    }
    // Keep the established GitHub package ID so 0.8.2–0.8.4 can update in place.
    // Sign the GitHub build separately with the existing distribution key.
    buildTypes {
        create("github") {
            initWith(getByName("release"))
            applicationIdSuffix = ".preview082"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { buildConfig = false }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16.1")
}

tasks.withType<Test>().configureEach {
    systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
}
