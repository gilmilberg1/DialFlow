plugins {
    alias(libs.plugins.app)
    alias(libs.plugins.compose)
}
android {
    namespace = "flow"
    compileSdk = 37
    defaultConfig {
        applicationId = "app.dialflow.android"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1"
    }
    buildFeatures { compose = true }
    testOptions.unitTests.isIncludeAndroidResources = true
}
dependencies {
    implementation(platform(libs.bom))
    implementation(libs.activity)
    implementation(libs.navigation)
    implementation(libs.material)
    implementation(libs.icons)
    implementation(libs.preview)
    debugImplementation(libs.tooling)
    testImplementation(libs.junit)
}
