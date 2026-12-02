# Tacna Móvil Rastreo

Proyecto Android nativo en Java, sin bibliotecas de ejecución adicionales. La
pantalla inicial solicita el permiso de ubicación precisa y abre los ajustes del
sistema si hace falta activar la ubicación.

## Sesión del conductor

Completa **Correo** y **Contraseña** y pulsa **Entrar**. La app pide un token a
Supabase Auth y lo guarda localmente; el access token se renueva solo antes de
vencer. El usuario debe existir en Authentication y tener su perfil con
`role = 'driver'` y un bus asignado en `buses.driver_id`.

Sin sesión, **Iniciar envío** queda bloqueado. El token viaja en cada reporte
como `Authorization: Bearer`, y el endpoint `/api/rastreo` lo valida contra
Supabase: resuelve el bus por `driver_id` y publica su `bus_id`, ruta, placa,
tipo y sentido. La placa que escribe el conductor ya no se usa para identificarlo.

## Envío

Con la sesión iniciada, pulsa **Iniciar envío**. Android minimiza la pantalla y
mantiene el servicio de ubicación con una notificación.

El servicio envía por HTTPS la última posición reciente cada cinco segundos. Si
se pierde la conexión, el siguiente envío usa la posición más reciente
disponible. Si el token es rechazado, se renueva una vez y se reintenta.

## Compilación

Abre esta carpeta como proyecto independiente en Android Studio o compílala
desde esta carpeta con JDK 17, Gradle 8.11.1, Android SDK 35 y Build Tools 35.0.0.
Configura `ANDROID_HOME` con la ruta del SDK.

```powershell
gradle :app:assembleDebug :app:lintDebug
(Get-Item .\app\build\outputs\apk\debug\app-debug.apk).Length
```

El segundo comando devuelve el tamaño del APK en bytes. Gradle toma
`VITE_SUPABASE_URL` y `VITE_SUPABASE_ANON_KEY` de `../.env`, el mismo archivo que
usa el panel. Si ese archivo no existe, o quieres apuntar a otro proyecto, pasa
`-PsupabaseUrl=... -PsupabaseAnonKey=...` (tienen prioridad). Después de cambiar
el `.env`, ejecuta `gradle clean :app:assembleDebug` para regenerar BuildConfig.

El destino predeterminado es `https://tacna-panel.glook.pro/api/rastreo`. Para
compilar para otro despliegue, pasa `-PrastreoEndpoint=https://tu-panel.example/api/rastreo`.

El `.env` no se versiona. Si faltan las credenciales, la app compila pero muestra
`Falta configurar Supabase en la compilación` al intentar entrar.
