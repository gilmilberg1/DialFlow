plugins {
    alias(libs.plugins.app)
    alias(libs.plugins.compose)
    alias(libs.plugins.ksp)
}
android {
    namespace = "flow"
    providers.environmentVariable("DIALFLOW_DEBUG_KEYSTORE").orNull?.let { path ->
        signingConfigs.getByName("debug").storeFile = file(path)
    }
    compileSdk = 37
    defaultConfig {
        applicationId = "app.dialflow.android"
        manifestPlaceholders["launcherLabel"] = "DialFlow"
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        targetSdk = 37
        versionCode = 23
        versionName = "0.6.2"
    }
    buildTypes {
        debug {
            if (providers.gradleProperty("sidePreview").orNull == "true") {
                applicationIdSuffix = ".preview"
                versionNameSuffix = "-preview.7"
                manifestPlaceholders["launcherLabel"] = "DialFlow Preview"
            }
        }
        // The delivered build is not debuggable, because debuggable Compose drops frames during the drag.
        // Gradle signs it with the throwaway debug key for tests. Delivery replaces that signature, see SIGNING.md.
        release {
            // Smaller and faster from the first start on. The emulator drives exactly this build, so what R8 breaks shows there.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    buildFeatures { compose = true }
    sourceSets.getByName("androidTest").assets.srcDir("src/test/resources/portraits")
    testOptions.unitTests.isIncludeAndroidResources = true
}
dependencies {
    androidTestImplementation(libs.runner)
    androidTestImplementation(libs.androidjunit)
    implementation(libs.room)
    ksp(libs.compiler)
    implementation(libs.phone)
    implementation(libs.coil)
    implementation(libs.lifecycle)
    implementation(libs.store)
    testImplementation(libs.robo)
    implementation(platform(libs.bom))
    implementation(libs.activity)
    implementation(libs.material)
    implementation(libs.icons)
    implementation(libs.preview)
    debugImplementation(libs.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.uitest)
    debugImplementation(libs.uitestmanifest)
}
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
tasks.withType<Test>().configureEach {
    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
    addTestListener(object : TestListener {
        override fun beforeSuite(suite: TestDescriptor) = Unit
        override fun beforeTest(test: TestDescriptor) = Unit
        override fun afterTest(test: TestDescriptor, result: TestResult) = Unit
        override fun afterSuite(suite: TestDescriptor, result: TestResult) {
            if (suite.parent == null) println("Tests ${result.testCount}, passed ${result.successfulTestCount}, failed ${result.failedTestCount}, skipped ${result.skippedTestCount}")
        }
    })
    systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
    listOf("https.proxyHost", "https.proxyPort", "javax.net.ssl.trustStore", "user.home").forEach { key ->
        System.getProperty(key)?.let { systemProperty(key, it) }
    }
}
