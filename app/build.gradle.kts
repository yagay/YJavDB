plugins {
 id("com.android.application")
 id("org.jetbrains.kotlin.android")
 id("org.jetbrains.kotlin.plugin.compose")
}
val buildBranch = providers.environmentVariable("GITHUB_REF_NAME").orElse("test").get()
val buildRevision = providers.environmentVariable("GITHUB_SHA").orElse("local").get().take(8)
fun buildLiteral(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
 namespace = "com.yagay.yjavdb"
 compileSdk = 35
 defaultConfig { applicationId = "com.yagay.yjavdb"; minSdk = 26; targetSdk = 34; versionCode = 16; versionName = "0.9.7-test"; buildConfigField("String", "BUILD_BRANCH", buildLiteral(buildBranch)); buildConfigField("String", "BUILD_REVISION", buildLiteral(buildRevision)) }
 buildTypes { release { isMinifyEnabled = false }; debug { versionNameSuffix = "-debug" } }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
 buildFeatures { compose = true; buildConfig = true }
 testOptions {
  unitTests.isIncludeAndroidResources = true
  unitTests.all { test ->
   test.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
   test.testLogging {
    exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    showCauses = true
    showStackTraces = true
   }
  }
 }
}
dependencies {
 implementation("androidx.activity:activity-compose:1.9.3")
 implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
 implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
 implementation(platform("androidx.compose:compose-bom:2024.11.00"))
 implementation("androidx.compose.ui:ui")
 implementation("androidx.compose.foundation:foundation")
 implementation("androidx.compose.material3:material3")
 implementation("androidx.compose.material:material-icons-extended")
 implementation("io.coil-kt:coil-compose:2.7.0")
 implementation("com.squareup.okhttp3:okhttp:4.12.0")
 implementation("org.jsoup:jsoup:1.18.3")
 testImplementation("junit:junit:4.13.2")
 testImplementation("org.robolectric:robolectric:4.14.1")
}
