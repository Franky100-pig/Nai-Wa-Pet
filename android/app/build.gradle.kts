plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "site.franky.naiwapet"
    compileSdk = 34

    defaultConfig {
        applicationId = "site.franky.naiwapet"
        minSdk = 26
        targetSdk = 33
        versionCode = 1
        versionName = "0.1.0"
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
}

// 每次构建前把仓库根目录的 renderer 同步进 assets —— 一份代码，两边用，不会漂移
val syncRenderer = tasks.register<Sync>("syncRenderer") {
    from(rootProject.projectDir.resolve("../renderer"))
    into(layout.projectDirectory.dir("src/main/assets/renderer"))
}

tasks.named("preBuild").configure {
    dependsOn(syncRenderer)
}
