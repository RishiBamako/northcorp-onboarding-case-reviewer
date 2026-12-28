import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

val dotEnv = Properties().apply {
    val file = rootProject.file(".env")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

fun configValue(key: String, default: String): String =
    System.getenv(key)?.takeIf { it.isNotBlank() }
        ?: dotEnv.getProperty(key)?.takeIf { it.isNotBlank() }
        ?: localProps.getProperty(key)?.takeIf { it.isNotBlank() }
        ?: default

fun quoted(value: String): String =
    "\"${value.replace("\\", "\\\\").replace("\"", "\\\"")}\""

android {
    namespace = "com.northcorp.casereviewer.app"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.northcorp.casereviewer"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "LLM_BASE_URL", quoted(configValue("LLM_BASE_URL", "")))
        buildConfigField("String", "LLM_API_KEY", quoted(configValue("LLM_API_KEY", "")))
        buildConfigField("String", "LLM_MODEL", quoted(configValue("LLM_MODEL", "gpt-4o-mini")))
        buildConfigField("int", "AGENT_MAX_RETRIES", configValue("AGENT_MAX_RETRIES", "2"))
        buildConfigField("long", "AGENT_TIMEOUT_MS", configValue("AGENT_TIMEOUT_MS", "15000") + "L")
        buildConfigField("long", "AGENT_RETRY_BACKOFF_MS", configValue("AGENT_RETRY_BACKOFF_MS", "150") + "L")
        buildConfigField("int", "AGENT_MAX_STEPS", configValue("AGENT_MAX_STEPS", "30"))
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:domain"))
    implementation(project(":core:database"))
    implementation(project(":core:network"))
    implementation(project(":core:datastore"))
    implementation(project(":core:designsystem"))
    implementation(project(":feature:cases"))
    implementation(project(":feature:review"))
    implementation(project(":feature:history"))
    implementation(project(":feature:settings"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
}
