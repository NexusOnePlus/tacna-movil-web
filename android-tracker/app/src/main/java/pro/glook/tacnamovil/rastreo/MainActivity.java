package pro.glook.tacnamovil.rastreo;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int LOCATION_PERMISSION = 1;
    private static final int LOCATION_SETTINGS = 2;
    private static final int NOTIFICATION_PERMISSION = 3;
    private static final int SIMULATION_LOCATION_PERMISSION = 4;

    private TextView status;
    private TextView authStatus;
    private Button setup;
    private Button loginButton;
    private Button logoutButton;
    private SupabaseAuth auth;
    private ExecutorService executor;
    private EditText emailField;
    private EditText passwordField;
    private boolean autoStart;
    private LocationSimulation simulation;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(16 * getResources().getDisplayMetrics().density);
        layout.setPadding(padding, padding, padding, padding);

        auth = new SupabaseAuth(getSharedPreferences("auth", MODE_PRIVATE));
        executor = Executors.newSingleThreadExecutor();

        TextView accountCaption = new TextView(this);
        accountCaption.setText(R.string.cuenta);
        layout.addView(accountCaption);

        emailField = addField(
                layout,
                R.string.correo,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                auth.email());
        passwordField = addField(
                layout,
                R.string.contrasena,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD,
                "");

        authStatus = new TextView(this);
        layout.addView(authStatus);

        LinearLayout accountActions = new LinearLayout(this);
        accountActions.setOrientation(LinearLayout.HORIZONTAL);
        loginButton = new Button(this);
        loginButton.setText(R.string.entrar);
        loginButton.setOnClickListener(view -> submitLogin());
        logoutButton = new Button(this);
        logoutButton.setText(R.string.salir);
        logoutButton.setOnClickListener(view -> {
            auth.signOut();
            passwordField.setText("");
            updateAuthStatus();
        });
        accountActions.addView(loginButton);
        accountActions.addView(logoutButton);
        layout.addView(accountActions);

        status = new TextView(this);
        setup = new Button(this);
        setup.setText(R.string.preparar);
        setup.setOnClickListener(view -> {
            if (TrackingService.active) {
                stopService(new Intent(this, TrackingService.class));
                TrackingService.active = false;
                updateStatus();
            } else {
                autoStart = true;
                prepareLocation();
            }
        });
        layout.addView(status);
        layout.addView(setup);

        simulation = new LocationSimulation(this,
                () -> requestPreciseLocation(SIMULATION_LOCATION_PERMISSION));
        layout.addView(simulation);

        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(layout);
        setContentView(scroll);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);

        autoStart = savedInstanceState == null || savedInstanceState.getBoolean("autoStart");
        updateAuthStatus();
        if (savedInstanceState == null && !TrackingService.active) {
            if (auth.hasSession()) {
                prepareLocation();
            } else if (!hasPreciseLocation()
                    && !getPreferences(MODE_PRIVATE).getBoolean("location_requested", false)) {
                requestPreciseLocation(SIMULATION_LOCATION_PERMISSION);
            }
        }
    }

    private EditText addField(LinearLayout layout, int label, int inputType, String value) {
        EditText field = new EditText(this);
        field.setId(android.view.View.generateViewId());
        field.setSingleLine(true);
        field.setInputType(inputType);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(120)});
        field.setText(value);

        TextView caption = new TextView(this);
        caption.setText(label);
        caption.setLabelFor(field.getId());
        layout.addView(caption);
        layout.addView(field);

        return field;
    }

    private void submitLogin() {
        String email = emailField.getText().toString().trim();
        String password = passwordField.getText().toString();
        if (!email.contains("@") || password.isEmpty()) {
            passwordField.setError(getString(R.string.credenciales_invalidas));
            return;
        }

        loginButton.setEnabled(false);
        authStatus.setText(R.string.conectando);
        executor.execute(() -> {
            try {
                auth.signIn(email, password);
                runOnUiThread(() -> {
                    passwordField.setText("");
                    updateAuthStatus();
                });
            } catch (IOException error) {
                runOnUiThread(() -> {
                    authStatus.setText(error.getMessage());
                    loginButton.setEnabled(true);
                });
            }
        });
    }

    private void updateAuthStatus() {
        boolean active = auth.hasSession();
        if (active) {
            authStatus.setText(getString(R.string.sesion_activa) + ": " + auth.email());
        } else {
            authStatus.setText(R.string.sin_sesion);
        }
        loginButton.setEnabled(!active);
        logoutButton.setEnabled(active);
        updateStatus();
    }

    private void prepareLocation() {
        updateStatus();
        if (!auth.hasSession()) return;

        if (hasPreciseLocation()) {
            if (!isLocationEnabled()) {
                startActivityForResult(
                        new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS), LOCATION_SETTINGS);
            } else if (autoStart) {
                startTracking();
            }
            return;
        }

        requestPreciseLocation(LOCATION_PERMISSION);
    }

    private void requestPreciseLocation(int requestCode) {
        if (shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)
                || !getPreferences(MODE_PRIVATE).getBoolean("location_requested", false)) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("location_requested", true).apply();
            requestPermissions(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
            }, requestCode);
        } else {
            Intent settings = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", getPackageName(), null));
            startActivityForResult(settings,
                    requestCode == LOCATION_PERMISSION ? LOCATION_SETTINGS : requestCode);
        }
    }

    private void startTracking() {
        if (!auth.hasSession() || TrackingService.active) return;
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED
                && !getPreferences(MODE_PRIVATE).getBoolean("notification_requested", false)) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("notification_requested", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATION_PERMISSION);
            return;
        }
        autoStart = false;
        startForegroundService(new Intent(this, TrackingService.class));
        moveTaskToBack(true);
    }

    private boolean hasPreciseLocation() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean isLocationEnabled() {
        LocationManager location = getSystemService(LocationManager.class);
        if (Build.VERSION.SDK_INT >= 28) {
            return location.isLocationEnabled();
        }
        return location.isProviderEnabled(LocationManager.GPS_PROVIDER)
                || location.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
    }

    private void updateStatus() {
        if (!auth.hasSession()) {
            status.setText(R.string.inicia_sesion);
            setup.setText(R.string.preparar);
            return;
        }
        if (TrackingService.active) {
            status.setText(R.string.transmitiendo);
            setup.setText(R.string.detener);
            return;
        }
        if (!hasPreciseLocation()) {
            status.setText(R.string.permiso);
        } else if (!isLocationEnabled()) {
            status.setText(R.string.habilitar);
        } else {
            status.setText(R.string.listo);
        }
        setup.setText(hasPreciseLocation() && isLocationEnabled() ? R.string.iniciar : R.string.preparar);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
        simulation.observe();
    }

    @Override
    protected void onStop() {
        simulation.stopObserving();
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("autoStart", autoStart);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == LOCATION_PERMISSION || requestCode == SIMULATION_LOCATION_PERMISSION) {
            simulation.observe();
        }
        if (requestCode == LOCATION_PERMISSION) {
            if (hasPreciseLocation()) {
                prepareLocation();
            } else {
                updateStatus();
            }
        } else if (requestCode == NOTIFICATION_PERMISSION && hasPreciseLocation() && isLocationEnabled()) {
            startTracking();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == LOCATION_SETTINGS) {
            updateStatus();
            if (hasPreciseLocation() && isLocationEnabled() && autoStart) startTracking();
        }
    }

    @Override
    protected void onDestroy() {
        if (executor != null) executor.shutdownNow();
        super.onDestroy();
    }
}
