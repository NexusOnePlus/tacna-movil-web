import java.io.File
import java.net.URI

plugins {
    id("com.android.application") version "8.9.2"
}

/** Lee una clave de un .env local; no imprime valores ni se versiona. */
fun envValue(file: File, key: String): String {
    if (!file.isFile) return ""
    val prefix = "$key="
    return file.readLines()
        .asSequence()
        .map { it.trim().removePrefix("export ").trim() }
        .firstOrNull { it.startsWith(prefix) }
        ?.substringAfter(prefix)
        ?.trim()
        ?.trim('"', '\'')
        .orEmpty()
}

android {
    namespace = "pro.glook.tacnamovil.rastreo"
    compileSdk = 35

    defaultConfig {
        applicationId = "pro.glook.tacnamovil.rastreo"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "0.2.0"

        val endpoint = providers.gradleProperty("rastreoEndpoint")
            .orElse("https://tacna-panel.glook.pro/api/rastreo").get()
        val url = URI(endpoint)
        require(url.scheme == "https" && url.host != null && url.userInfo == null)

        // Misma configuración que el panel: ../.env es tacna-movil-web/.env.
        // -PsupabaseUrl / -PsupabaseAnonKey tienen prioridad.
        val envFile = rootProject.file("../.env")
        val supabaseUrl = providers.gradleProperty("supabaseUrl")
            .orElse(envValue(envFile, "VITE_SUPABASE_URL"))
            .get()
        val supabaseAnonKey = providers.gradleProperty("supabaseAnonKey")
            .orElse(envValue(envFile, "VITE_SUPABASE_ANON_KEY"))
            .get()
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
