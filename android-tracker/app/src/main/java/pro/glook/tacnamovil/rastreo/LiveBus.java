package pro.glook.tacnamovil.rastreo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import javax.net.ssl.HttpsURLConnection;

/** Bus asignado al conductor, resuelto con su JWT contra `my_bus`. */
final class LiveBus {
    final String id;
    final String plate;
    final String routeId;
    final String routeNumber;
    final String busType;
    final String direction;

    private LiveBus(
            String id,
            String plate,
            String routeId,
            String routeNumber,
            String busType,
            String direction) {
        this.id = id;
        this.plate = plate;
        this.routeId = routeId;
        this.routeNumber = routeNumber;
        this.busType = busType;
        this.direction = direction;
    }

    static LiveBus load(String token) throws IOException {
        String base = baseUrl();
        if (base.isEmpty() || BuildConfig.SUPABASE_ANON_KEY.isEmpty()) {
            throw new IOException("Falta configurar Supabase en la compilación.");
        }

        JSONObject row = first(base + "/rest/v1/my_bus?select=id,plate,route_id,bus_type,direction&limit=1", token);
        if (row == null) return null;

        String routeId = row.optString("route_id", "");
        String routeNumber = "";
        if (!routeId.isEmpty()) {
            JSONObject route = first(
                    base + "/rest/v1/routes?select=short_code&id=eq." + routeId + "&limit=1", token);
            if (route != null) routeNumber = route.optString("short_code", "");
        }

        return new LiveBus(
                row.optString("id", ""),
                row.optString("plate", ""),
                routeId,
                routeNumber,
                row.optString("bus_type", ""),
                row.optString("direction", ""));
    }

    JSONObject payload(double lat, double lng) throws JSONException {
        return new JSONObject()
                .put("bus_id", id)
                .put("route_id", routeId)
                .put("route_number", routeNumber)
                .put("plate", plate)
                .put("bus_type", busType.isEmpty() ? JSONObject.NULL : busType)
                .put("direction", direction.isEmpty() ? JSONObject.NULL : direction)
                .put("lat", lat)
                .put("lng", lng)
                .put("heading", 0)
                .put("speed", 0)
                .put("updated_at", Instant.now().toString());
    }

    static String baseUrl() {
        String url = BuildConfig.SUPABASE_URL;
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private static JSONObject first(String url, String token) throws IOException {
        HttpsURLConnection connection = null;
        try {
            connection = (HttpsURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(6_000);
            connection.setReadTimeout(8_000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("GET");
            connection.setRequestProperty("apikey", BuildConfig.SUPABASE_ANON_KEY);
            connection.setRequestProperty("Authorization", "Bearer " + token);

            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IOException("Flota no disponible (" + code + ").");
            }

            JSONArray rows = new JSONArray(read(connection.getInputStream()));
            return rows.length() == 0 ? null : rows.getJSONObject(0);
        } catch (JSONException error) {
            throw new IOException("Respuesta de flota inválida.", error);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String read(InputStream stream) throws IOException {
        try (InputStream input = stream; ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
            byte[] chunk = new byte[1024];
            int count;
            while ((count = input.read(chunk)) != -1) {
                buffer.write(chunk, 0, count);
            }
            return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
