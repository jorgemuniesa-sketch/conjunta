# Cartera conjunta

App de Android (APK) para dos personas: cartera de ETF, cuentas de Ibercaja y Trade Republic, ingresos, gastos, inversiones, ganancias y pérdidas. Cada móvil guarda sus datos en Room, lee los bancos con Enable Banking y los precios con EODHD. Los dos móviles se pasan los cambios por un buzón cifrado de extremo a extremo (`buzon/`, un Cloudflare Worker que no puede leer nada); las claves y sesiones de los bancos solo viajan de móvil a móvil sin internet (Nearby Connections o la wifi de casa). Todo lo posible es automático: las compras de ETF se deducen de las salidas de efectivo de Trade Republic y el CSV es opcional.

La especificación es `docs/PLAN.md`; el aspecto lo manda `docs/DISENO.md` (sistema «Pino y salvia»). Léelo antes de cambiar nada: las fases, el modelo de datos y las reglas de cálculo de dinero de ese archivo mandan sobre cualquier otra idea.

## Reglas fijas

- La interfaz está en español. El código es Kotlin, con pocas dependencias: AndroidX, Jetpack Compose, Room, WorkManager, Biometric, OkHttp, kotlinx.serialization y Nearby Connections. Cualquier otra se justifica en el PR.
- Una fase por PR, siempre con pruebas. Nada se fusiona con CI en rojo.
- Nunca pedir, mostrar, registrar en logs ni guardar en el repo claves, tokens, contraseñas, sesiones de banco ni el PIN de Trade Republic. Las claves solo entran por *Ajustes* de la app, se guardan cifradas con el Keystore y nunca salen del móvil salvo en el emparejamiento cifrado entre los dos móviles. Nunca van en el código, en la APK, en exportaciones ni en logs, ni siquiera de depuración.
- Nunca usar pytr ni APIs privadas de Trade Republic, ni Yahoo Finance.
- Sin base de datos en la nube, analítica ni informes de errores a terceros. La app solo sale a Enable Banking, a EODHD y al buzón cifrado, y solo acepta conexiones del otro móvil emparejado (red local o Nearby Connections), cifradas y autenticadas.
- Al buzón solo suben bloques cifrados en el móvil con una clave que sale de la de emparejamiento y nunca llega al servicio. Por el buzón no viajan claves de banco, la de EODHD ni sesiones, ni cifradas. El servicio no escribe logs y no guarda nada legible.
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
| `core/.../banco/` | Cliente de Enable Banking: JWT, bancos, autorización, sesiones, cuentas, saldos y movimientos; saldo de cada día de una cuenta y el tiempo dicho en palabras |
| `core/.../precios/` | Cliente de EODHD, festivos de Xetra y precios |
| `core/.../categorias/` | Categorías, traspasos, inversión, devoluciones (también el Bizum que entra), totales y vistas; el comercio y el concepto de un movimiento; el porqué de una categoría y lo que cambia una regla nueva |
| `core/.../analisis/` | Análisis del mes, de dónde sale cada cifra, por revisar y resumen del año; próximos cargos, recibos y destacados de Inicio |
| `core/.../inversiones/` | Compras automáticas, detección de planes, cuadres con Trade Republic (`Tenencia`), valoración, cómo va la bolsa (`Mercado`), coste anual, proyección y CSV de Trade Republic |
| `core/.../objetivos/` | Objetivos de ahorro: progreso, plazo, ritmo y formulario |
| `core/.../pareja/` | La cuenta conjunta en bruto: lo que entra, sale y queda, por mes y por categoría (nada de quién aporta) |
| `core/.../patrimonio/` | Patrimonio de cada vista: hoy, semana a semana y por partes |
| `core/.../avisos/` | Avisos inteligentes: reglas, revisión y tope del día |
| `core/.../colchon/` | Lo que cuesta vivir un mes, meses cubiertos y gastos anuales |
| `core/.../notificaciones/` | Leer las notificaciones de Trade Republic y Google Wallet y emparejarlas con los movimientos sin concepto |
| `core/.../pantallas/` | Qué se ve en cada pantalla y en qué orden (`Disposicion`, `Pantallas`); es del integrador, como `ui/Personalizar.kt` |
| `core/.../sincronizacion/` | Emparejamiento, cifrado, unión de cambios entre móviles y buzón cifrado (claves, sobre, pasada y cliente HTTP) |

En la app, igual, un paquete por módulo bajo `app/src/main/java/es/carteraconjunta/app/`:

| Paquete de `app` | Fases | Contenido |
| --- | --- | --- |
| `bancos/` | 5, 6 y versión 2 | Tarjeta de cuentas de Inicio, lista de cuentas, pantalla de una cuenta, conexión, vuelta del banco, sesiones, lecturas automáticas |
| `movimientos/` | 8, 10 y versión 2 | Pestaña Movimientos, categorías, palabras clave, detalle de un movimiento, reglas con un comercio, por revisar y tarjeta «Este mes» de Inicio |
| `cartera/` | 4, 9, 10 y versión 2 | Pestañas Inicio (panel) y Cartera, pantalla de un ETF, precios, compras automáticas, planes detectados, cuadrar con Trade Republic, «Cómo va la bolsa», CSV, fotos |
| `destacados/` | Versión 2 y 3 | Tarjetas «Destacado» y «Próximos cargos» de Inicio y la pantalla «Recibos y suscripciones» |
| `pareja/` | Versión 2 y 3 | Tarjeta «Cuenta conjunta» de Inicio y su pantalla, con las cifras en bruto (`pair_settings` se queda sin usar) |
| `patrimonio/` | Versión 3 | Pantalla «Vuestro patrimonio», que se abre desde la tarjeta del patrimonio de Inicio |
| `escritorio/` | Versión 3 | Widgets de la pantalla de inicio del móvil («Este mes», «Cuentas», «Cartera») |
| `objetivos/` | Versión 2 | Tarjeta de Inicio y pantalla de objetivos de ahorro |
| `sincronizacion/` | 7 | Emparejar, transporte por Nearby y por la wifi de casa, y pasadas automáticas por el buzón cifrado (`BuzonApp.kt`, con la dirección del servicio) |
| `avisos/` | 11 y versión 3 | Notificaciones locales, avisos inteligentes, exportar y restaurar los datos |
| `notificaciones/` | Versión 3 | Servicio que lee las notificaciones de Trade Republic y Google Wallet, su pantalla de Ajustes y el concepto que ponen en los movimientos |

- Cada módulo tiene en su paquete un archivo de enganches (`Bancos.kt`, `Movimientos.kt`, `cartera/Enganches.kt`, `sincronizacion/Sincronizacion.kt`, `destacados/Destacados.kt`, `pareja/Pareja.kt`, `objetivos/Objetivos.kt`) con su DAO, su pantalla o sus tarjetas de Inicio, su `programar` y, si toca, su `recalcular`. Los rellena el agente del módulo sin cambiar las firmas.
- Sus textos van en `res/values/strings_<modulo>.xml`; sus pruebas, en `app/src/test/.../<modulo>/`. En el manifiesto, solo dentro de su bloque `<!-- inicio: modulo -->`.
- Repositorios y clientes se crean con `app.servicio("modulo.algo") { ... }` desde su paquete.
- Cada módulo escribe solo sus tablas: `bancos` en `accounts` (también `invest_only`, para qué se usa la cuenta), en `movements` (lo que viene del banco, con `bank_code` y `mcc`) y en `shared_settings` con ids `bancos.saldos:<cuenta>` (los saldos leídos, para cuadrar); `movimientos` en `movements.category*`/`pair_id`, en `category_rules` y en `movement_notes`; `cartera` en `funds`, `prices`, `plans`, `plan_rejections`, `purchases`, `holdings`, `share_checks`, `tr_trades`, `imports` y `snapshots`; `objetivos` en `goals`; `destacados` en `shared_settings` con ids `recibos.oculto:`; `notificaciones` en `movements.description` de los movimientos de Trade Republic sin texto y en `shared_settings` con ids `notificaciones.`; `presupuestos` y `objetivos` en `shared_settings` con ids `presupuestos.` y `objetivos.`; `pareja`, `patrimonio` y `escritorio` solo leen; `sincronizacion` aplica lo que llega del otro móvil a cualquier tabla. Leer, todos pueden leer todo.
- `shared_settings` (`app.ajustesCompartidos`) guarda ajustes que viajan entre los móviles: cada módulo usa ids con su prefijo (`bancos.`, `movimientos.`…). Lo que cada móvil ve en sus pantallas es suyo y va en `Preferencias.disposicion`, no viaja. `movement_notes` guarda la nota y las etiquetas de cada movimiento; la escribe `movimientos`.
- Tras cambiar movimientos (lectura de bancos, CSV o sincronización) se llama a `app.alCambiarMovimientos()`.
- Cada escritura en una tabla que viaja sella `actualizado_en` con la hora y `origen` con `app.preferencias.origen`; borrar es poner `borrado = 1`.

Lo compartido (`core/.../modelo/`, `core/.../seguridad/`, `Dinero`, `Persona`, `Decimales`, `Fechas`, `AppConjunta`, `MainActivity`, `ui/`, `datos/`, el esquema de Room y sus entidades, los archivos de Gradle, `strings.xml`, `docs/`, `CLAUDE.md` y `README.md`) es del integrador. Si a un agente le falta algo ahí, lo pide en vez de tocarlo.

- Cada paquete se prueba con JUnit y respuestas grabadas, sin red real. Room se prueba con Robolectric, y la navegación entre pantallas con `createComposeRule` sobre Robolectric (ejemplos: `NavegacionMovimientosTest` y, para el recorrido de la app entera, `RecorridoTest`).
- En Windows, `JAVA_TOOL_OPTIONS` necesita además `-Djava.io.tmpdir=C:\tmp\robo -Dmaven.repo.local=C:\m2repo` para Robolectric (la ruta del usuario tiene un espacio).
- Antes de cada commit, comprobar que no hay archivos vacíos ni sueltos que no sean del trabajo (`git status`).

## Compilar y probar sin conexión (Claude Code en la nube)

En la nube no hay acceso a Maven ni al SDK de Android, y los minutos de GitHub Actions son limitados (2.000 al mes; cada PR fusionado gasta unos 35). Por eso se compila y se prueba en el propio entorno antes de empujar:

- `.github/workflows/cache-dev.yml` empaqueta lo que Gradle descarga (dependencias, SDK, JDK y Gradle) y lo deja como borrador `herramientas-cache` en *Releases*. Solo corre al empujar una rama `herramientas/...`; hay que repetirlo cuando cambian las versiones de `gradle/libs.versions.toml`.
- `herramientas/descargar-paquete.sh` lo baja y lo monta en `/opt/android-dev`; `herramientas/gradle-local.sh <tareas>` ejecuta Gradle sin conexión desde el repo o un worktree, de una en una. Antes de abrir un PR se pasa en local todo lo que ejecuta CI.
- Para ver la app sin móvil: `CAPTURAS=1 herramientas/gradle-local.sh :app:testDebugUnitTest --tests 'es.carteraconjunta.app.capturas.*' --rerun` pinta cada pantalla con datos inventados, en claro y en oscuro, y deja los PNG en `app/build/capturas/` (con `CAPTURAS_ALTAS=1`, además, las pantallas que se desplazan enteras). Cada módulo tiene su clase `Capturas<Modulo>Test`, que hereda de `CapturasBase`; `CapturasTest` lleva las pantallas comunes. Sin esa variable las pruebas se saltan: no corren en CI, pero tienen que compilar.
- Varios agentes en paralelo trabajan cada uno en su worktree, no abren PR y los junta un integrador en una sola rama: un PR por tanda en vez de uno por rama, y se explica en el PR.

## Estructura

- `core/`: Kotlin puro. Modelos, reglas de dinero y categorías, valoración, lector del CSV de Trade Republic y clientes de Enable Banking y EODHD. Pruebas con JUnit y respuestas grabadas.
- `app/`: la app Android. Interfaz en Compose, Room, WorkManager, almacén de secretos con Keystore, bloqueo con huella y sincronización con Nearby Connections.
- `buzon/`: el servicio del buzón cifrado (Cloudflare Worker con un Durable Object). JavaScript sin dependencias: lo que decide está en `src/servicio.mjs` y se prueba con `node --test`; `src/index.mjs` solo lo engancha a Cloudflare. Cloudflare lo despliega al fusionar a `main`.
- `herramientas/`: guiones para compilar sin conexión (ver arriba).
- `.github/workflows/`: CI en cada PR y publicación de la APK firmada en cada fusión a `main`. Si un paso falla, `.github/scripts/resumen_fallo.py` deja los errores como anotaciones del PR.

## Notas técnicas

- Fechas de negocio en `YYYY-MM-DD`, hora de Madrid.
- `android:allowBackup="false"` y `FLAG_SECURE` en las pantallas con claves.
- Los secretos (claves de Enable Banking de p1 y p2, clave de EODHD y sesiones de banco) van en un almacén cifrado aparte, nunca en Room.
- `applicationId` es `es.carteraconjunta.app` y no se cambia nunca: con otro, Android la trataría como otra app y no se instalaría encima.
- `minSdk` 30 (Android 11). `versionCode` sale de `GITHUB_RUN_NUMBER` en CI; en local vale 1.
- Cambiar una tabla es subir la versión de `BaseDatos`, añadir la migración a `MIGRACIONES`, guardar el esquema nuevo en `app/schemas/` (lo escribe la compilación) y probarla en `MigracionesTest`, también abriendo la base como la abre la app. Los dos móviles tienen que actualizar: con versiones distintas de la base de datos no se pasan cambios. Una exportación de una versión anterior se restaura si sus tablas y columnas encajan con las de ahora.
- Versiones en `gradle/libs.versions.toml`. AGP 9 trae Kotlin integrado: no se aplica el plugin `org.jetbrains.kotlin.android`.
- Gradle necesita JDK 17 o posterior en `JAVA_HOME`. En Windows, si falla con `Unable to establish loopback connection`, define `JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=C:\tmp\uds` (una carpeta corta que exista).

## Comandos

| Comando | Qué hace |
| --- | --- |
| `./gradlew :core:test` | Pruebas de `core`, sin SDK de Android |
| `./gradlew :app:testDebugUnitTest` | Pruebas unitarias de la app |
| `./gradlew :app:lintDebug` | Lint de Android |
| `./gradlew :app:assembleDebug` | APK de prueba en `app/build/outputs/apk/debug/` |
| `./gradlew :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` | Todo lo que ejecuta CI de la app antes de fusionar |
| `cd buzon && node --test test/servicio.test.mjs` | Pruebas del buzón en memoria (Node 22.5 o posterior) |
| `cd buzon && npx wrangler@4 dev` y, en otra terminal, `BUZON_URL=http://127.0.0.1:8787 node --test test/servicio.test.mjs` | Las mismas pruebas contra el buzón en el motor de Cloudflare, como en CI |
