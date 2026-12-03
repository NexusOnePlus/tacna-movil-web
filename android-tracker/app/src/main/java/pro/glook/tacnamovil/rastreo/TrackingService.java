package pro.glook.tacnamovil.rastreo;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HttpsURLConnection;

public final class TrackingService extends Service implements LocationListener {
    private static final String CHANNEL = "rastreo";
    private static final String STOP = "pro.glook.tacnamovil.rastreo.STOP";
    private static final String TOPIC = "buses-live";
    private static final String EVENT = "bus-location";
    private static final long BUS_TTL_MS = 5 * 60_000L;
    static boolean active;

    private LocationManager locationManager;
    private SupabaseAuth auth;
    private ScheduledExecutorService sender;
    private volatile Location latest;
    private LiveBus bus;
    private long busCheckedAt;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (sender != null) return START_NOT_STICKY;

        startForeground(1, createNotification());
        auth = new SupabaseAuth(getSharedPreferences("auth", MODE_PRIVATE));
        locationManager = getSystemService(LocationManager.class);
        try {
            locationManager.requestLocationUpdates(locationProvider(locationManager), 2_000, 0, this);
        } catch (IllegalArgumentException | SecurityException unavailable) {
            stopSelf();
            return START_NOT_STICKY;
        }

        active = true;
        sender = Executors.newSingleThreadScheduledExecutor();
        sender.scheduleWithFixedDelay(this::sendLatest, 0, 5, TimeUnit.SECONDS);
        return START_NOT_STICKY;
    }

    static String locationProvider(LocationManager manager) {
        if (Build.VERSION.SDK_INT >= 31 && manager.isProviderEnabled(LocationManager.FUSED_PROVIDER)) {
            return LocationManager.FUSED_PROVIDER;
        }
        return manager.isProviderEnabled(LocationManager.GPS_PROVIDER)
                ? LocationManager.GPS_PROVIDER : LocationManager.NETWORK_PROVIDER;
    }

    private Notification createNotification() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(
                CHANNEL, getString(R.string.app_name), NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, TrackingService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentTitle(getString(R.string.transmitiendo))
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(
                        null, getString(R.string.detener), stop).build())
                .build();
    }

    @Override
    public void onLocationChanged(Location location) {
        latest = location;
    }

    @Override
    public void onProviderEnabled(String provider) {}

    @Override
    public void onProviderDisabled(String provider) {
        latest = null;
    }

    @Override
    public void onStatusChanged(String provider, int status, android.os.Bundle extras) {}

    private void sendLatest() {
        Location fix = latest;
        if (fix == null || SystemClock.elapsedRealtimeNanos() - fix.getElapsedRealtimeNanos()
                > TimeUnit.SECONDS.toNanos(20) || LocationSimulation.wasReset(fix)) return;

        String token;
        try {
            token = auth.accessToken();
        } catch (IOException expired) {
            return;
        }

        long now = System.currentTimeMillis();
        if (busCheckedAt == 0L || now - busCheckedAt > BUS_TTL_MS) {
            try {
                bus = LiveBus.load(token);
                busCheckedAt = now;
            } catch (IOException unavailable) {
                bus = null;
            }
        }
        if (bus == null) return;

        int code = publish(bus, fix, token);
        if (code == 401 || code == 403) {
            // Token revocado o bus reasignado: se renueva y se recarga la flota.
            try {
                String refreshed = auth.refresh();
                bus = LiveBus.load(refreshed);
                busCheckedAt = System.currentTimeMillis();
                if (bus != null) publish(bus, fix, refreshed);
            } catch (IOException unavailable) {
                bus = null;
                busCheckedAt = 0L;
            }
        }
    }

    private int publish(LiveBus bus, Location fix, String token) {
        if (LocationSimulation.wasReset(fix)) return -1;
        HttpsURLConnection connection = null;
        try {
            JSONObject message = new JSONObject()
                    .put("topic", TOPIC)
                    .put("event", EVENT)
                    .put("private", true)
                    .put("payload", bus.payload(fix.getLatitude(), fix.getLongitude()));
            byte[] body = new JSONObject()
                    .put("messages", new JSONArray().put(message))
                    .toString().getBytes(StandardCharsets.UTF_8);

            connection = (HttpsURLConnection) new URL(
                    LiveBus.baseUrl() + "/realtime/v1/api/broadcast").openConnection();
            connection.setConnectTimeout(4_000);
            connection.setReadTimeout(5_000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setRequestProperty("apikey", BuildConfig.SUPABASE_ANON_KEY);
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setFixedLengthStreamingMode(body.length);
            connection.setDoOutput(true);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(body);
            }
            return connection.getResponseCode();
        } catch (IOException | JSONException unavailable) {
            // La siguiente ejecución toma la última lectura disponible.
            return -1;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    @Override
    public void onDestroy() {
        active = false;
        if (locationManager != null) locationManager.removeUpdates(this);
        if (sender != null) sender.shutdownNow();
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
