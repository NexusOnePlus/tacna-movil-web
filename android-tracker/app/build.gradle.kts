import java.net.URI

plugins {
    id("com.android.application") version "8.9.2"
}

android {
    namespace = "pro.glook.tacnamovil.rastreo"
    compileSdk = 35

    defaultConfig {
        applicationId = "pro.glook.tacnamovil.rastreo"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.2.0"

        val endpoint = providers.gradleProperty("rastreoEndpoint")
            .orElse("https://tacna-panel.glook.pro/api/rastreo").get()
        val url = URI(endpoint)
        require(url.scheme == "https" && url.host != null && url.userInfo == null)

        // Se pasan con -PsupabaseUrl=... -PsupabaseAnonKey=...; no se versionan.
        val supabaseUrl = providers.gradleProperty("supabaseUrl").orElse("").get()
        val supabaseAnonKey = providers.gradleProperty("supabaseAnonKey").orElse("").get()
        if (supabaseUrl.isNotEmpty()) {
            val authUrl = URI(supabaseUrl)
            require(authUrl.scheme == "https" && authUrl.host != null && authUrl.userInfo == null)
        }

        buildConfigField("String", "RASTREO_ENDPOINT", "\"$endpoint\"")
        buildConfigField("String", "SUPABASE_URL", "\"$supabaseUrl\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"$supabaseAnonKey\"")
    }

    buildFeatures { buildConfig = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
