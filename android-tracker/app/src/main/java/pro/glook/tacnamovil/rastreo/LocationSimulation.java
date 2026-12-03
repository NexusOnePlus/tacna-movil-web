package pro.glook.tacnamovil.rastreo;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Criteria;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

final class LocationSimulation extends LinearLayout implements LocationListener {
    private static final float SPEED_METERS_PER_SECOND = 20;
    private static final int UPDATE_INTERVAL_MS = 250;
    private static final double EARTH_RADIUS_METERS = 6_371_008.8;
    private static volatile long lastResetNanos;

    private enum Direction {
        NORTH(0), EAST(90), SOUTH(180), WEST(270);

        final int bearing;

        Direction(int bearing) {
            this.bearing = bearing;
        }
    }

    private final LocationManager manager;
    private final Runnable requestPermission;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable update = this::publishLocation;
    private final TextView latitude;
    private final TextView longitude;
    private final TextView status;
    private final Button restore;
    private String observedProvider;
    private String mockProvider;
    private Location lastLocation;
    private Location simulatedLocation;
    private Direction direction;

    LocationSimulation(Context context, Runnable requestPermission) {
        super(context);
        this.requestPermission = requestPermission;
        manager = context.getSystemService(LocationManager.class);
        setOrientation(VERTICAL);
        setPadding(0, Math.round(20 * getResources().getDisplayMetrics().density), 0, 0);

        TextView title = new TextView(context);
        title.setText(R.string.gps_simulado);
        title.setTextAppearance(android.R.style.TextAppearance_Material_Medium);
        addView(title);

        LinearLayout coordinates = new LinearLayout(context);
        latitude = new TextView(context);
        longitude = new TextView(context);
        coordinates.addView(latitude, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        coordinates.addView(longitude, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        addView(coordinates);
        showCoordinates(null);

        LinearLayout north = addDirectionRow();
        addDirectionButton(north, R.string.gps_norte, Direction.NORTH);
        LinearLayout sides = addDirectionRow();
        addDirectionButton(sides, R.string.gps_oeste, Direction.WEST);
        sides.addView(new View(context), new LayoutParams(0, 1, 1));
        addDirectionButton(sides, R.string.gps_este, Direction.EAST);
        LinearLayout south = addDirectionRow();
        addDirectionButton(south, R.string.gps_sur, Direction.SOUTH);

        restore = new Button(context);
        restore.setText(R.string.gps_volver_real);
        restore.setEnabled(false);
        restore.setOnClickListener(view -> {
            if (removeMockProvider()) observe();
        });
        addView(restore);

        status = new TextView(context);
        status.setText(R.string.gps_esperando);
        addView(status);
    }

    private LinearLayout addDirectionRow() {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER);
        row.setWeightSum(3);
        addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return row;
    }

    private void addDirectionButton(LinearLayout row, int label, Direction value) {
        Button button = new Button(getContext());
        button.setText(label);
        button.setOnClickListener(view -> selectDirection(value));
        row.addView(button, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
    }

    private boolean isSimulating() {
        return mockProvider != null;
    }

    void observe() {
        if (isSimulating()) return;
        manager.removeUpdates(this);
        observedProvider = null;
        lastLocation = null;
        showCoordinates(null);
        if (getContext().checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            status.setText(R.string.gps_permiso);
            return;
        }
        String provider = TrackingService.locationProvider(manager);
        if (!manager.isProviderEnabled(provider)) {
            status.setText(R.string.habilitar);
            return;
        }
        status.setText(R.string.gps_esperando);
        try {
            manager.requestLocationUpdates(provider, 1_000, 0, this);
            observedProvider = provider;
            Location cached = manager.getLastKnownLocation(provider);
            if (cached != null && SystemClock.elapsedRealtimeNanos() - cached.getElapsedRealtimeNanos()
                    < 20_000_000_000L) onLocationChanged(cached);
        } catch (IllegalArgumentException | SecurityException unavailable) {
            status.setText(R.string.gps_esperando);
        }
    }

    void stopObserving() {
        manager.removeUpdates(this);
        observedProvider = null;
        if (isSimulating()) removeMockProvider();
    }

    @Override
    public void onLocationChanged(Location fix) {
        if (isSimulating() || observedProvider == null || wasReset(fix)) return;
        boolean firstFix = lastLocation == null;
        lastLocation = fix;
        showCoordinates(fix);
        if (firstFix) status.setText(R.string.gps_real);
    }

    @Override
    public void onProviderEnabled(String provider) {
        if (!isSimulating() && provider.equals(observedProvider)) status.setText(R.string.gps_esperando);
    }

    @Override
    public void onProviderDisabled(String provider) {
        if (!isSimulating() && provider.equals(observedProvider)) {
            lastLocation = null;
            showCoordinates(null);
            status.setText(R.string.habilitar);
        }
    }

    @Override
    public void onStatusChanged(String provider, int status, Bundle extras) {}

    private void selectDirection(Direction next) {
        if (getContext().checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermission.run();
            return;
        }
        if (!isSimulating()) {
            if (observedProvider == null) observe();
            if (lastLocation == null) return;
            try {
                manager.addTestProvider(observedProvider, false, false, false, false,
                        true, true, true, Criteria.POWER_LOW, Criteria.ACCURACY_FINE);
                mockProvider = observedProvider;
                manager.setTestProviderEnabled(mockProvider, true);
                simulatedLocation = new Location(lastLocation);
                simulatedLocation.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
                restore.setEnabled(true);
            } catch (IllegalArgumentException | SecurityException unavailable) {
                removeMockProvider();
                status.setText(R.string.gps_autorizar);
                return;
            }
        }

        advanceLocation();
        direction = direction == next ? null : next;
        status.setText(direction == null ? R.string.gps_pausado : R.string.gps_movimiento);
        handler.removeCallbacks(update);
        publishLocation();
    }

    private void publishLocation() {
        advanceLocation();
        simulatedLocation.setTime(System.currentTimeMillis());
        simulatedLocation.setSpeed(direction == null ? 0 : SPEED_METERS_PER_SECOND);
        if (direction == null) simulatedLocation.removeBearing();
        else simulatedLocation.setBearing(direction.bearing);
        try {
            manager.setTestProviderLocation(mockProvider, simulatedLocation);
        } catch (IllegalArgumentException | SecurityException unavailable) {
            if (removeMockProvider()) observe();
            status.setText(R.string.gps_autorizar);
            return;
        }
        showCoordinates(simulatedLocation);
        handler.postDelayed(update, UPDATE_INTERVAL_MS);
    }

    private void advanceLocation() {
        long now = SystemClock.elapsedRealtimeNanos();
        double elapsedSeconds = (now - simulatedLocation.getElapsedRealtimeNanos()) / 1_000_000_000.0;
        simulatedLocation.setElapsedRealtimeNanos(now);
        if (direction == null) return;

        double distance = SPEED_METERS_PER_SECOND * elapsedSeconds / EARTH_RADIUS_METERS;
        double bearing = Math.toRadians(direction.bearing);
        double lat = Math.toRadians(simulatedLocation.getLatitude());
        double lon = Math.toRadians(simulatedLocation.getLongitude());
        double nextLat = Math.asin(Math.sin(lat) * Math.cos(distance)
                + Math.cos(lat) * Math.sin(distance) * Math.cos(bearing));
        double deltaLon = Math.atan2(Math.sin(bearing) * Math.sin(distance) * Math.cos(lat),
                Math.cos(distance) - Math.sin(lat) * Math.sin(nextLat));
        simulatedLocation.setLatitude(Math.toDegrees(nextLat));
        simulatedLocation.setLongitude((Math.toDegrees(lon + deltaLon) + 540) % 360 - 180);
    }

    private boolean removeMockProvider() {
        handler.removeCallbacks(update);
        if (!isSimulating()) return true;
        lastResetNanos = SystemClock.elapsedRealtimeNanos();
        boolean removed = true;
        try {
            manager.removeTestProvider(mockProvider);
        } catch (SecurityException unavailable) {
            removed = false;
            status.setText(R.string.gps_autorizar);
        }
        mockProvider = null;
        direction = null;
        simulatedLocation = null;
        lastLocation = null;
        restore.setEnabled(false);
        showCoordinates(null);
        return removed;
    }

    static boolean wasReset(Location location) {
        if (location.getElapsedRealtimeNanos() > lastResetNanos) return false;
        return Build.VERSION.SDK_INT >= 31 ? location.isMock() : location.isFromMockProvider();
    }

    private void showCoordinates(Location location) {
        latitude.setText(getResources().getString(R.string.gps_latitud,
                location == null ? "—" : formatCoordinate(location.getLatitude())));
        longitude.setText(getResources().getString(R.string.gps_longitud,
                location == null ? "—" : formatCoordinate(location.getLongitude())));
    }

    private String formatCoordinate(double coordinate) {
        return String.format(Locale.getDefault(), "%.6f", coordinate);
    }
}
