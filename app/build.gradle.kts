plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
val appVersion = "1.1.0"
val appVersionCode = 10001
val keyPass = rootProject.file("keystore/password.txt").takeIf { it.exists() }?.readText()?.trim()
android {
    namespace = "com.polemarxos.horizontag"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.polemarxos.horizontag"
        minSdk = 29; targetSdk = 36
        versionCode = appVersionCode; versionName = appVersion
    }
    androidResources { noCompress += "bin" }
    if (keyPass != null) signingConfigs.create("release") {
        storeFile = rootProject.file("keystore/release.jks"); storePassword = keyPass; keyAlias = "horizontag"; keyPassword = keyPass
    }
    buildTypes { release {
        isMinifyEnabled = true; isShrinkResources = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        if (keyPass != null) signingConfig = signingConfigs.getByName("release")
    } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildFeatures { compose = true; buildConfig = true }
    testOptions { unitTests.isReturnDefaultValues = true; unitTests.isIncludeAndroidResources = true }
    lint { ignoreTestSources = true }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
base.archivesName.set("HorizonTag-$appVersion")
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.2")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    val camerax = "1.4.2"
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    if (project.hasProperty("screenshots")) {
        testImplementation("org.robolectric:robolectric:4.18.1")
        testImplementation("io.github.takahirom.roborazzi:roborazzi:1.81.0")
        testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.81.0")
        testImplementation("androidx.compose.ui:ui-test-junit4")
        debugImplementation("androidx.compose.ui:ui-test-manifest")
    }
}
if (project.hasProperty("screenshots")) android.sourceSets.getByName("test").kotlin.srcDir("src/screens/java")
tasks.withType<Test>().configureEach {
    maxHeapSize = "3g"
    testLogging { events("passed", "failed"); showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
    if (project.hasProperty("screenshots")) systemProperty("roborazzi.test.record", "true")
    System.getenv("PACKS")?.let { systemProperty("packs", it) }
    systemProperty("assets", file("src/main/assets").absolutePath)
    System.getenv("ROBOLECTRIC_REPO")?.let { systemProperty("robolectric.dependency.repo.url", it) }
}
