# Cartera conjunta

App de Android (APK) para dos personas: cartera de ETF, cuentas de Ibercaja y Trade Republic, ingresos, gastos, inversiones, ganancias y pérdidas. Sin servidor: cada móvil guarda sus datos en Room, lee los bancos con Enable Banking y los precios con EODHD, y los dos móviles se sincronizan entre sí sin internet (en la wifi de casa o con Nearby Connections). Todo lo posible es automático: las compras de ETF se deducen de las salidas de efectivo de Trade Republic y el CSV es opcional.

La especificación es `docs/PLAN.md`. Léelo antes de cambiar nada: las fases, el modelo de datos y las reglas de cálculo de dinero de ese archivo mandan sobre cualquier otra idea.

## Reglas fijas

- La interfaz está en español. El código es Kotlin, con pocas dependencias: AndroidX, Jetpack Compose, Room, WorkManager, Biometric, OkHttp, kotlinx.serialization y Nearby Connections. Cualquier otra se justifica en el PR.
- Una fase por PR, siempre con pruebas. Nada se fusiona con CI en rojo.
- Nunca pedir, mostrar, registrar en logs ni guardar en el repo claves, tokens, contraseñas, sesiones de banco ni el PIN de Trade Republic. Las claves solo entran por *Ajustes* de la app, se guardan cifradas con el Keystore y nunca salen del móvil salvo en el emparejamiento cifrado entre los dos móviles. Nunca van en el código, en la APK, en exportaciones ni en logs, ni siquiera de depuración.
- Nunca usar pytr ni APIs privadas de Trade Republic, ni Yahoo Finance.
- Sin servidor, nube, analítica ni informes de errores a terceros. La app solo sale a Enable Banking y EODHD, y solo acepta conexiones del otro móvil emparejado (red local o Nearby Connections), cifradas y autenticadas.
- La app solo lee: nunca compra, vende ni mueve dinero.
- Datos de prueba siempre inventados. Ningún dato real de los usuarios entra en el repo.
- Todo cálculo de dinero sigue el apartado *Modelo de datos y reglas* de `docs/PLAN.md`: importes en céntimos como enteros, participaciones y precios con `BigDecimal`, nunca `Double`.
- Cada tarea en segundo plano se puede repetir sin duplicar nada, recupera los días perdidos y no pasa de 50 peticiones externas por ejecución.
- Si algo del plan no encaja con lo que se encuentre, se elige lo más simple que cumpla los criterios de la fase y se explica en el PR. Si es una decisión que cambia lo que ven o hacen los usuarios, se pregunta antes en vez de suponer.

## Cómo se trabaja

- Rama por fase (`fase-N-tema`) y un PR por fase contra `main`. El dueño del repo autorizó a Claude a abrir y fusionar sus propios PR cuando CI está en verde.
- Se desarrolla desde el móvil (Claude Code en la nube) y desde varios PC. La APK que se instala es siempre la que publica GitHub Actions en *Releases* al fusionar a `main`, firmada con los secretos `ANDROID_KEYSTORE_B64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` y `ANDROID_KEY_PASSWORD`. Una APK compilada en local va firmada con otra clave y no se instala encima de la de *Releases*.
- La lógica que no depende de Android va en el módulo `core` (Kotlin puro), para que sus pruebas corran en cualquier entorno sin el SDK de Android.

## Trabajo en paralelo

Varios agentes pueden trabajar a la vez, cada uno en su worktree y su rama, y solo dentro de su carpeta:

| Paquete de `core` | Contenido |
| --- | --- |
| `core/.../banco/` | Cliente de Enable Banking: JWT, bancos, autorización, sesiones, cuentas, saldos y movimientos |
| `core/.../precios/` | Cliente de EODHD, festivos de Xetra y precios |
| `core/.../categorias/` | Categorías, traspasos, inversión, totales y vistas |
| `core/.../inversiones/` | Compras automáticas, detección de planes, valoración y CSV de Trade Republic |
| `core/.../sincronizacion/` | Emparejamiento, cifrado y unión de cambios entre móviles |

- `core/.../modelo/`, `Dinero`, `Persona`, `Decimales`, `Fechas`, los archivos de Gradle, `docs/`, `CLAUDE.md`, `README.md` y todo `app/` son del integrador. Si a un agente le falta algo ahí, lo pide en vez de tocarlo.
- Cada paquete se prueba solo con JUnit y respuestas grabadas, sin red real.

## Estructura

- `core/`: Kotlin puro. Modelos, reglas de dinero y categorías, valoración, lector del CSV de Trade Republic y clientes de Enable Banking y EODHD. Pruebas con JUnit y respuestas grabadas.
- `app/`: la app Android. Interfaz en Compose, Room, WorkManager, almacén de secretos con Keystore, bloqueo con huella y sincronización con Nearby Connections.
- `.github/workflows/`: CI en cada PR y publicación de la APK firmada en cada fusión a `main`.

## Notas técnicas

- Fechas de negocio en `YYYY-MM-DD`, hora de Madrid.
- `android:allowBackup="false"` y `FLAG_SECURE` en las pantallas con claves.
- Los secretos (claves de Enable Banking de p1 y p2, clave de EODHD y sesiones de banco) van en un almacén cifrado aparte, nunca en Room.
- `applicationId` es `es.carteraconjunta.app` y no se cambia nunca: con otro, Android la trataría como otra app y no se instalaría encima.
- `minSdk` 30 (Android 11). `versionCode` sale de `GITHUB_RUN_NUMBER` en CI; en local vale 1.
- Versiones en `gradle/libs.versions.toml`. AGP 9 trae Kotlin integrado: no se aplica el plugin `org.jetbrains.kotlin.android`.
- Gradle necesita JDK 17 o posterior en `JAVA_HOME`. En Windows, si falla con `Unable to establish loopback connection`, define `JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=C:\tmp\uds` (una carpeta corta que exista).

## Comandos

| Comando | Qué hace |
| --- | --- |
| `./gradlew :core:test` | Pruebas de `core`, sin SDK de Android |
| `./gradlew :app:testDebugUnitTest` | Pruebas unitarias de la app |
| `./gradlew :app:lintDebug` | Lint de Android |
| `./gradlew :app:assembleDebug` | APK de prueba en `app/build/outputs/apk/debug/` |
| `./gradlew :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` | Todo lo que ejecuta CI antes de fusionar |
