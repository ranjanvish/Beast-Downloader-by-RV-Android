import java.util.Properties
plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
 namespace = "com.rv.bistdownloader"
 compileSdk = 36
 defaultConfig {
  applicationId = "com.rv.bistdownloader"
  minSdk = 33
  targetSdk = 36
  versionCode = 4
  versionName = "1.0.3"
  ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86") }
  testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
 }
 signingConfigs { create("localRelease") {
  val props = Properties().apply { val f = rootProject.file("signing/release.properties"); if(f.exists()) f.inputStream().use { load(it) } }
  storeFile = rootProject.file("signing/bist-release.p12")
  storePassword = props.getProperty("storePassword")
  keyAlias = "bist"
  keyPassword = props.getProperty("storePassword")
 } }
 buildTypes {
  release { isMinifyEnabled = false; isDebuggable = false; signingConfig = signingConfigs.getByName("localRelease") }
 }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
 packaging { jniLibs { useLegacyPackaging = true }; resources.excludes += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*") }
}
dependencies {
 implementation("com.squareup.okhttp3:okhttp:4.12.0")
 implementation("androidx.media3:media3-datasource-okhttp:1.8.0")
 implementation("com.google.guava:guava:33.8.0-android")
 implementation("androidx.core:core-ktx:1.16.0")
 implementation("androidx.activity:activity-ktx:1.10.1")
 implementation("androidx.webkit:webkit:1.13.0")
 implementation("androidx.documentfile:documentfile:1.0.1")
 implementation("androidx.media3:media3-exoplayer:1.8.0")
 implementation("androidx.media3:media3-exoplayer-hls:1.8.0")
 implementation("androidx.media3:media3-exoplayer-dash:1.8.0")
 implementation("androidx.media3:media3-ui:1.8.0")
 testImplementation("junit:junit:4.13.2")
}
