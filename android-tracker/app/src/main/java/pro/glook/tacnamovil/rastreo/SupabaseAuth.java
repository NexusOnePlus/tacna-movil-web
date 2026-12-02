package pro.glook.tacnamovil.rastreo;

import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import javax.net.ssl.HttpsURLConnection;

/**
 * Sesión del conductor contra Supabase Auth.
 *
 * Guarda access_token, refresh_token y vencimiento en SharedPreferences. El
 * access token vive una hora; se renueva 60 s antes de vencer. Sin sesión, el
 * Supabase rechaza la publicación en el canal.
 */
final class SupabaseAuth {
    private static final String KEY_ACCESS = "access_token";
    private static final String KEY_REFRESH = "refresh_token";
    private static final String KEY_EXPIRES = "expires_at";
    private static final String KEY_USER = "user_id";
    private static final String KEY_EMAIL = "email";

    private final SharedPreferences prefs;

    SupabaseAuth(SharedPreferences prefs) {
        this.prefs = prefs;
    }

    String email() {
        return prefs.getString(KEY_EMAIL, "");
    }

    String userId() {
        return prefs.getString(KEY_USER, "");
    }

    boolean hasSession() {
        return !prefs.getString(KEY_REFRESH, "").isEmpty();
    }

    void signIn(String email, String password) throws IOException {
        JSONObject body = new JSONObject();
        try {
            body.put("email", email);
            body.put("password", password);
        } catch (JSONException error) {
            throw new IOException("No se pudo preparar el inicio de sesión.", error);
        }
        store(postToken("password", body));
        prefs.edit().putString(KEY_EMAIL, email).apply();
    }

    synchronized String accessToken() throws IOException {
        String token = prefs.getString(KEY_ACCESS, "");
        long expiresAt = prefs.getLong(KEY_EXPIRES, 0L);
        if (!token.isEmpty() && System.currentTimeMillis() < expiresAt - 60_000L) {
            return token;
        }
        return refresh();
    }

    synchronized String refresh() throws IOException {
        String refreshToken = prefs.getString(KEY_REFRESH, "");
        if (refreshToken.isEmpty()) {
            throw new IOException("Sesión expirada. Vuelve a entrar.");
        }
        JSONObject body = new JSONObject();
        try {
            body.put("refresh_token", refreshToken);
        } catch (JSONException error) {
            throw new IOException("No se pudo renovar la sesión.", error);
        }
        return store(postToken("refresh_token", body));
    }

    void signOut() {
        prefs.edit().clear().apply();
    }

    private String store(JSONObject response) throws IOException {
        try {
            String access = response.getString("access_token");
            String refresh = response.optString(KEY_REFRESH, prefs.getString(KEY_REFRESH, ""));
            long expiresIn = response.optLong("expires_in", 3600L);
            JSONObject user = response.optJSONObject("user");
            String userId = user != null ? user.optString("id", userId()) : userId();

            prefs.edit()
                .putString(KEY_ACCESS, access)
                .putString(KEY_REFRESH, refresh)
                .putLong(KEY_EXPIRES, System.currentTimeMillis() + expiresIn * 1000L)
                .putString(KEY_USER, userId)
                .apply();
            return access;
        } catch (JSONException error) {
            throw new IOException("Respuesta de sesión inválida.", error);
        }
    }

    private JSONObject postToken(String grantType, JSONObject body) throws IOException {
        if (BuildConfig.SUPABASE_URL.isEmpty() || BuildConfig.SUPABASE_ANON_KEY.isEmpty()) {
            throw new IOException("Falta configurar Supabase en la compilación.");
        }

        String base = BuildConfig.SUPABASE_URL.endsWith("/")
                ? BuildConfig.SUPABASE_URL.substring(0, BuildConfig.SUPABASE_URL.length() - 1)
                : BuildConfig.SUPABASE_URL;

        HttpsURLConnection connection = null;
        try {
            URL url = new URL(base + "/auth/v1/token?grant_type=" + grantType);
            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);

            connection = (HttpsURLConnection) url.openConnection();
            connection.setConnectTimeout(6_000);
            connection.setReadTimeout(8_000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("apikey", BuildConfig.SUPABASE_ANON_KEY);
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setFixedLengthStreamingMode(payload.length);
            connection.setDoOutput(true);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(payload);
            }

            int code = connection.getResponseCode();
            boolean ok = code >= 200 && code < 300;
            String text = read(ok ? connection.getInputStream() : connection.getErrorStream());

            JSONObject json;
            try {
                json = new JSONObject(text);
            } catch (JSONException error) {
                throw new IOException("Respuesta inesperada del servidor (" + code + ").", error);
            }
            if (!ok) {
                throw new IOException(message(json, code));
            }
            return json;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String read(InputStream stream) throws IOException {
        if (stream == null) return "";
        try (InputStream input = stream; ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
            byte[] chunk = new byte[1024];
            int read;
            while ((read = input.read(chunk)) != -1) {
                buffer.write(chunk, 0, read);
            }
            return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static String message(JSONObject json, int code) {
        String message = json.optString("error_description", "");
        if (message.isEmpty()) message = json.optString("msg", "");
        if (message.isEmpty()) message = json.optString("message", "");
        if (message.isEmpty()) message = json.optString("error", "");
        return message.isEmpty() ? "Error de sesión (" + code + ")." : message;
    }
}
