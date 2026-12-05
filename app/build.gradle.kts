plugins {
 id("com.android.application")
 id("org.jetbrains.kotlin.android")
 id("org.jetbrains.kotlin.plugin.compose")
}
val buildBranch = providers.environmentVariable("GITHUB_REF_NAME").orElse("test").get()
val buildRevision = providers.environmentVariable("GITHUB_SHA").orElse("local").get().take(8)
fun buildLiteral(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
 namespace = "com.yagay.javcatalog"
 compileSdk = 35
 defaultConfig { applicationId = "com.yagay.javcatalog"; minSdk = 26; targetSdk = 34; versionCode = 10; versionName = "0.9.1-test"; buildConfigField("String", "BUILD_BRANCH", buildLiteral(buildBranch)); buildConfigField("String", "BUILD_REVISION", buildLiteral(buildRevision)) }
 buildTypes { release { isMinifyEnabled = false }; debug { applicationIdSuffix = ".debug"; versionNameSuffix = "-debug" } }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
 buildFeatures { compose = true; buildConfig = true }
}
dependencies {
 implementation("androidx.activity:activity-compose:1.9.3")
 implementation(platform("androidx.compose:compose-bom:2024.11.00"))
 implementation("androidx.compose.ui:ui")
 implementation("androidx.compose.foundation:foundation")
 implementation("androidx.compose.material3:material3")
 implementation("androidx.compose.material:material-icons-extended")
 implementation("io.coil-kt:coil-compose:2.7.0")
 testImplementation("junit:junit:4.13.2")
}
