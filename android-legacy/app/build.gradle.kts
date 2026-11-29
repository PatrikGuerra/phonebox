plugins { id("com.android.application") }
android {
    namespace = "net.oxog.phonebox.legacy"
    compileSdk = 35
    defaultConfig { applicationId = "net.oxog.phonebox.legacy"; minSdk = 10; targetSdk = 28; versionCode = 1; versionName = "1.0" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_1_8; targetCompatibility = JavaVersion.VERSION_1_8 }
    // Directly installed legacy APK, not distributed through Google Play.
    lint { disable += "ExpiredTargetSdkVersion" }
}
