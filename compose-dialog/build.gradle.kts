import com.android.build.api.dsl.LibraryExtension

/**
 * android-compose-dialog
 * Compose アプリ用のダイアログライブラリ。android-dialog（View 版）には依存しない。
 */
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    id("maven-publish")
}

group = "com.github.toyota-m2k"
version = "1.0"

configure<LibraryExtension> {
    namespace = "io.github.toyota32k.compose.dialog"
    compileSdk {
        // Compose 1.13 は 37.1 以上を要求する。compileSdkMinor = 1 では 37.0 のままになるため minorApiLevel で指定する。
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }

    buildFeatures {
        compose = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    testOptions {
        // android-logger (android.util.Log) を単体テストで呼んでも落ちないように
        unitTests.isReturnDefaultValues = true
    }
    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    api(platform(libs.compose.bom))
    api(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    api(libs.activity.compose)
    api(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.android.logger)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

// ./gradlew publishToMavenLocal
publishing {
    publications {
        register<MavenPublication>("release") {
            groupId = "com.github.toyota-m2k"
            artifactId = "android-compose-dialog"
            version = project.findProperty("githubReleaseTag") as String? ?: "LOCAL"
            afterEvaluate {
                from(components["release"])
                // JitPack rewrites the sources entry in .module to "X.jar" (drops "-sources"), so publish that file too.
                artifact(tasks.named("sourceReleaseJar"))
            }
        }
    }
    repositories {
        maven {
            name = "GitHubPackages"
            url = uri("https://maven.pkg.github.com/toyota-m2k/android-compose-dialog")
            credentials {
                username = project.findProperty("gpr.user") as String? ?: System.getenv("USERNAME")
                password = project.findProperty("gpr.token") as String? ?: System.getenv("TOKEN")
            }
        }
    }
}
