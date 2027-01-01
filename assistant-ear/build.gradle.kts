plugins {
    alias(libs.plugins.android.application)
}

// Only for the emulator walk: a speech recognizer that plays back awkward behaviour. Never given to anyone.
android {
    namespace = "com.cahangir.fakeear"
    compileSdk = 37
    defaultConfig { applicationId = "com.cahangir.fakeear"; minSdk = 33; targetSdk = 37; versionCode = 1; versionName = "1" }
    // "ear" is the pretend recognizer, "chat" a pretend WhatsApp under its name, so that the assistant meets what it meets on a phone.
    flavorDimensions += "what"
    productFlavors { create("ear") { dimension = "what" }; create("chat") { dimension = "what"; applicationId = "com.whatsapp" } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
