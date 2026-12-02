# Tacna Móvil Rastreo

Proyecto Android nativo en Java, sin bibliotecas de ejecución adicionales. La
pantalla inicial solicita el permiso de ubicación precisa y abre los ajustes del
sistema si hace falta activar la ubicación.

## Sesión del conductor

Completa **Correo** y **Contraseña** y pulsa **Entrar**. La app pide un token a
Supabase Auth y lo guarda localmente; el access token se renueva solo antes de
vencer. El usuario debe existir en Authentication y tener su perfil con
`role = 'driver'` y un bus asignado en `buses.driver_id`.

Sin sesión, **Iniciar envío** queda bloqueado.

## Envío

Con la sesión iniciada, pulsa **Iniciar envío**. Android minimiza la pantalla y
mantiene el servicio de ubicación con una notificación.

La app resuelve su bus con `my_bus` y publica **directo a Supabase Realtime**,
sin Worker intermedio:

```text
POST https://<ref>.supabase.co/realtime/v1/api/broadcast
apikey: <publishable>
Authorization: Bearer <JWT del conductor>
```

El canal `buses-live` es privado. La política de `realtime.messages` deja leer
a cualquiera y escribir solo al conductor asignado o al despacho. El bus se
recarga cada cinco minutos, y al recibir 401 o 403 se renueva el token y se
vuelve a leer.

## Compilación

El proyecto incluye el wrapper de Gradle 9.4.1 y usa AGP 9.2.1 con
`compileSdk 36`. Con JDK 17 o superior (Android Studio trae uno) y el SDK de
Android configurado:

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat :app:assembleDebug
(Get-Item .\app\build\outputs\apk\debug\app-debug.apk).Length
```

La primera ejecución descarga Gradle 9.4.1. También puedes abrir esta carpeta
como proyecto independiente en Android Studio y usar **Build > Build APK(s)**.

El segundo comando devuelve el tamaño del APK en bytes. Gradle toma
`VITE_SUPABASE_URL` y `VITE_SUPABASE_ANON_KEY` de `../.env`, el mismo archivo que
usa el panel. Si ese archivo no existe, o quieres apuntar a otro proyecto, pasa
`-PsupabaseUrl=... -PsupabaseAnonKey=...` (tienen prioridad). Después de cambiar
el `.env`, ejecuta `.\gradlew.bat clean :app:assembleDebug`.

El `.env` no se versiona. Si faltan las credenciales, la app compila pero muestra
`Falta configurar Supabase en la compilación` al intentar entrar.

## Requisitos en Supabase

1. `schema/004_driver_fleet.sql`: tipo de bus, sentido y vista `my_bus`.
2. `schema/006_realtime_buses.sql`: políticas del canal privado.
3. Desactivar **Allow public access** en Realtime Settings. Sin eso, el canal
   público sigue aceptando escrituras de cualquiera con la publishable key.
