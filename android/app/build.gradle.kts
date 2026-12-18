plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.kotlin)
    alias(libs.plugins.compose)
}
android {
    namespace = "ai.onnxruntime.example.objectdetection"
    compileSdk = 35
    defaultConfig {
        applicationId = "ai.onnxruntime.example.objectdetection"
        minSdk = 24
        targetSdk = 35
        versionCode = 11
        versionName = "1.9.1"
    }
    buildFeatures { compose = true }
    val lab = providers.gradleProperty("motionLab").orNull == "true"
    if (lab || providers.gradleProperty("parallelDebug").orNull == "true") {
        buildTypes.getByName("debug") {
            applicationIdSuffix = if (lab) ".motionlab" else ".preview"
        }
    }
    androidResources { noCompress += listOf("onnx", "ort", "tflite") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(libs.material)
    implementation(libs.activity)
    implementation(libs.navigation)
    implementation(libs.lifecycle)
    implementation(libs.viewmodel)
    implementation(libs.coroutines)
    implementation(libs.camera2)
    implementation(libs.binding)
    implementation(libs.preview)
    implementation(libs.ort)
    implementation(libs.litert.core)
    implementation(libs.litert.gpu)
    implementation(libs.litert.gpu.api)
    testImplementation(libs.junit)
}
