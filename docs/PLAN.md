# Plan de la app Cartera conjunta

Versión del 2 de octubre de 2026. Repositorio: `jorgemuniesa-sketch/conjunta`. Sustituye al plan del 1 de octubre, que era una web en Cloudflare.

## Resumen

La app será una **APK de Android** solo para vosotros dos. No hay servidor, ni base de datos en la nube, ni nada a lo que se pueda entrar desde internet: cada móvil guarda sus datos y habla directamente con los bancos y con la fuente de precios. Las claves de los bancos se meten desde la propia app, así que cambiarlas nunca obliga a tocar el código.

**Decisiones tomadas**

- **App nativa de Android en Kotlin.** Los dos usáis Android. Se instala descargando la APK desde GitHub, sin Play Store.
- **Todo en el móvil.** Sin servidor ni nube. La app solo sale a internet para hablar con Enable Banking y EODHD; no abre ningún puerto ni acepta conexiones de fuera.
- **Claves en Ajustes.** Cada uno importa su clave de Enable Banking desde la app. Se guarda cifrada con el almacén seguro de Android (Keystore) y nunca está en el código, en GitHub ni en la APK.
- **Las claves de los dos en los dos móviles.** Así cada móvil lee todas las cuentas sin depender del otro. Lo que no viene del banco (cambios a mano, planes, CSV) se pasa de un móvil a otro con *Sincronizar*, estando juntos.
- **Huella o PIN** para abrir la app.
- **Repositorio en GitHub.** GitHub Actions prueba cada cambio y compila la APK firmada en cada fusión a `main`.

**Vuestras cuentas**

| Cuenta | Titular | Qué da Enable Banking |
| --- | --- | --- |
| Ibercaja | Conjunta | Saldo y movimientos con concepto |
| Trade Republic de la persona 1 | Persona 1 | Solo la cuenta de efectivo: fecha, importe y dirección |
| Trade Republic de la persona 2 | Persona 2 | Igual |

**Qué será automático**

- Precio diario de cada ETF y valor de la cartera de los dos.
- Saldos y movimientos de las tres cuentas, una vez al día en segundo plano y cuando abrís la app.
- Estimación de las participaciones compradas con los planes semanales.
- Avisos en el móvil: permiso de un banco a punto de caducar, lectura fallida, resumen semanal y recordatorio del CSV.

**Qué no puede ser automático**

- Las participaciones exactas de los ETF de Trade Republic. No hay API legal para leerlas: una vez al mes cada uno importa el CSV que exporta su app de Trade Republic.
- Renovar el permiso de cada banco: cada 180 días en Ibercaja y cada 90 en Trade Republic, entrando en el banco desde la app.
- Pasar los cambios hechos a mano al otro móvil: se hace con *Sincronizar* cuando estáis juntos.

## Arquitectura

```mermaid
flowchart LR
  subgraph M1["Móvil persona 1"]
    A1["App<br/>datos locales + claves cifradas"]
  end
  subgraph M2["Móvil persona 2"]
    A2["App<br/>datos locales + claves cifradas"]
  end
  A1 <-->|"Sincronizar en persona<br/>Bluetooth / wifi, sin internet"| A2
  A1 --> EB["Enable Banking<br/>una app por persona"]
  A2 --> EB
  EB --> I["Ibercaja conjunta<br/>180 días"]
  EB --> T["Trade Republic x2<br/>efectivo, 90 días"]
  A1 --> E["EODHD<br/>cierre en Xetra"]
  A2 --> E
  G["GitHub: código, CI y APK"] -.->|"descarga e instalación"| M1
  G -.-> M2
```

### Piezas

| Pieza | Para qué sirve | Coste y límites |
| --- | --- | --- |
| App Android (Kotlin, Jetpack Compose) | Interfaz, cálculos, lectura de bancos y precios | — |
| Room (SQLite dentro de la app) | Movimientos, cartera y fotos diarias. Es un archivo privado de la app, no un servidor | — |
| Android Keystore | Clave AES que cifra las claves de los bancos, la de EODHD y las sesiones | — |
| WorkManager | Tareas en segundo plano | Android puede retrasarlas un rato para ahorrar batería |
| Nearby Connections (Google Play Services) | *Sincronizar* entre los dos móviles sin internet | Los móviles tienen que estar cerca |
| Enable Banking | Saldos y movimientos | Gratis en modo restringido, solo cuentas del titular de la aplicación |
| EODHD | Precio de cierre de cada ETF en Xetra | 20 llamadas al día en el plan gratuito |
| GitHub y GitHub Actions | Código, pruebas, compilación y publicación de la APK | Gratis con repo privado (2.000 minutos al mes) |

### Lecturas automáticas

| Tarea | Cuándo | Qué hace |
| --- | --- | --- |
| Bancos y precios, móvil de la persona 1 | Una vez al día, por la mañana | Saldos y movimientos de las tres cuentas; precios de los ETF |
| Bancos y precios, móvil de la persona 2 | Una vez al día, por la tarde | Lo mismo |
| Al abrir la app | Si la última lectura tiene más de 3 horas, o al tocar *Actualizar* | Lo mismo, con vosotros delante |
| Foto y avisos | Una vez al día, por la noche, en cada móvil | Valor del día, permisos a punto de caducar y resumen del domingo |

Los bancos suelen permitir unas cuatro lecturas al día cuando no estás delante. Con un móvil por la mañana y otro por la tarde se hacen dos por cuenta. Si Enable Banking permite indicar que estás delante al abrir la app, esas lecturas no cuentan para ese límite; se comprueba en la fase 9. Cada tarea se puede repetir sin duplicar nada y recupera los días que se haya saltado.

### Por qué así

- **Sin servidor.** No hay nada que mantener, pagar ni proteger en internet. Cada móvil tiene una copia completa, así que cada uno es la copia de seguridad del otro.
- **Kotlin nativo y no web.** El Keystore, la huella, las tareas en segundo plano y la sincronización cercana son de Android y se usan directamente.
- **Claves en Ajustes y no en el código.** Si estuvieran en el código acabarían en GitHub y dentro de la APK, y cada cambio de clave obligaría a compilar de nuevo.
- **Las claves de los dos en los dos móviles.** Cada móvil lee las tres cuentas por su cuenta y la sincronización solo lleva lo que se hace a mano.

### El riesgo que asumís

Enable Banking pide no incluir la clave privada en apps instaladas en los dispositivos de los usuarios ([referencia de la API](https://enablebanking.com/docs/api/reference/)). Esta app lo hace a sabiendas, porque es la única forma de no tener servidor. Se compensa así:

- La clave nunca está en la APK ni en el repo: se importa en el móvil y se guarda cifrada con una clave AES del Keystore, que no se puede sacar del móvil.
- En modo restringido la clave solo sirve para leer vuestras propias cuentas y la app nunca mueve dinero.
- La app pide huella o PIN, no deja hacer capturas en Ajustes y no entra en las copias de seguridad de Google.
- Si perdéis un móvil, se genera una clave nueva en el panel de Enable Banking y la anterior deja de servir (ver *Mantenimiento*).

## Tus pasos obligatorios

Son los pasos que solo podéis hacer vosotros. En la app tú eres la persona 1 y tu pareja la persona 2. Ninguna clave, token o contraseña se pega nunca en el chat con Claude ni en GitHub, salvo la firma de la APK, que va como secreto de GitHub Actions.

### Antes de la fase 1

1. **Repositorio.** Hecho: `jorgemuniesa-sketch/conjunta`, privado.
2. **Claude con acceso a GitHub.** Hecho.
3. **Firma de la APK.** Android solo deja actualizar una app si la nueva versión va firmada con la misma clave que la instalada; si se pierde, hay que desinstalar y se borran los datos del móvil. En tu PC, con el JDK o Android Studio instalado, ejecuta `keytool -genkeypair -v -keystore conjunta.jks -keyalg RSA -keysize 4096 -validity 10000 -alias conjunta` e inventa una contraseña. En GitHub → repo → *Settings* → *Secrets and variables* → *Actions*, añade `ANDROID_KEYSTORE_B64` (el archivo `.jks` en base64), `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` (`conjunta`) y `ANDROID_KEY_PASSWORD`. Para sacar el base64 en Windows: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("conjunta.jks"))` en PowerShell. Guarda el `.jks` y la contraseña en tu gestor de contraseñas y borra el archivo del PC.

### Cuando fusiones la fase 1

4. **Instala la app en los dos móviles.** En el móvil, entra en GitHub → repo → *Releases*, descarga la última APK y ábrela. Android pedirá permitir instalar apps desde el navegador; acéptalo solo para esa instalación. Play Protect puede avisar de que es una app desconocida: es normal en una APK propia.

### Antes de la fase 4

5. **Clave de precios.** Regístrate gratis en eodhd.com, copia tu API token y pégalo en la app → *Ajustes* → *Precios*, en los dos móviles.

### Antes de la fase 6

6. **Muestra del CSV.** En la app de Trade Republic: Perfil → Extractos → Exportación de transacciones → un mes → Crear. Copia la cabecera y cuatro filas: una ejecución del plan, un ingreso, un pago con tarjeta y unos intereses. Cambia importes, nombres, IBAN e identificadores por valores inventados y pégalo en el prompt de la fase 6.

### Antes de la fase 7, cada uno

7. **Crea tu aplicación de Enable Banking.** En enablebanking.com, entra en el *Control Panel* con tu email y registra una aplicación de *Production* llamada `Cartera conjunta`. La dirección de vuelta exacta la fija la fase 7 tras comprobar qué acepta Enable Banking; se puede cambiar después en el panel. Genera la clave en el navegador y se descargará un archivo `.pem`. Después usa *Activate by linking accounts* y vincula tus cuentas: cada uno su Trade Republic, y la Ibercaja conjunta solo uno de los dos (el que vaya a conectarla en el paso 9), porque admite una sola sesión activa.
8. **Importa tu clave en tu móvil.** En la app → *Ajustes* → *Bancos* → *Importar clave*, elige el `.pem` y escribe el ID de tu aplicación. Después borra el `.pem` de *Descargas* y guárdalo en tu gestor de contraseñas. No lo mandes por chat, email ni nube: la clave de cada uno llega al otro móvil con *Sincronizar* (paso 10).

### Cuando fusiones la fase 7

9. **Conecta los bancos desde la app.** *Cuentas* → *Conectar banco*. Cada uno conecta su Trade Republic, y quien vinculó la Ibercaja en el paso 7 la conecta desde su móvil.

### Cuando fusiones la fase 8

10. **Empareja los móviles.** Juntos, en los dos móviles: *Ajustes* → *Sincronizar* → *Emparejar*, y comprobad que el código de 6 cifras coincide. Se pasan las claves y las sesiones de los bancos, y desde entonces cada móvil lee las tres cuentas.

### Cuando fusiones la fase 11

11. **Deja que la app trabaje en segundo plano.** Acepta los avisos y, si el móvil lo pide, quita la app de la optimización de batería para que las lecturas diarias no se retrasen.

Los PR de cada fase los abre Claude, que los fusiona cuando CI está en verde.

## Fases

Cada fase termina en un PR con pruebas y CI en verde. Al fusionarla, GitHub Actions publica una APK nueva en *Releases* y basta con instalarla encima de la anterior.

### Fase 1 · Base de la app Android

- **Antes, tú:** paso 3.
- **Tareas:** retirar el Worker de Cloudflare (`src/`, `public/`, `web/`, `migrations/`, `scripts/`, `test/`, `wrangler.jsonc` y la configuración de Node). Proyecto Gradle con dos módulos: `core`, en Kotlin puro y sin Android, para modelos, reglas de dinero, lector de CSV y clientes HTTP; y `app`, la app Android con Jetpack Compose. Pantalla inicial *Cartera conjunta* en español. `android:allowBackup="false"` y solo el permiso de internet. CI con pruebas de `core`, pruebas unitarias de `app`, lint y compilación en cada PR; en cada fusión a `main`, APK firmada con los secretos del paso 3 y publicada en *Releases*.
- **Hecha cuando:** CI está en verde, la APK de *Releases* se instala en los dos móviles y una segunda versión se instala encima sin borrar nada.

### Fase 2 · Primer arranque, bloqueo y Ajustes

- **Tareas:** al abrir por primera vez, preguntar quién es (persona 1 o 2) y el nombre de cada uno. Bloqueo con huella o PIN del móvil (`BiometricPrompt`) al abrir y al volver tras 5 minutos fuera. Almacén de secretos: clave AES-GCM en el Keystore que cifra las claves de Enable Banking, la de EODHD y las sesiones de banco, que se guardan en un archivo aparte de la base de datos. *Ajustes* con *Importar clave* (`.pem` desde el selector de archivos o pegado, más el ID de la aplicación) para las personas 1 y 2, y la clave de EODHD. Si la clave llega como `BEGIN RSA PRIVATE KEY` en vez de PKCS#8, un mensaje claro. Las claves nunca se vuelven a mostrar enteras, solo si están o no y la fecha de importación. `FLAG_SECURE` en Ajustes.
- **Hecha cuando:** las pruebas cubren el cifrado, el formato del `.pem` y que una clave no aparece en logs ni en pantalla, y el bloqueo funciona en los dos móviles.

### Fase 3 · Datos locales y cartera manual

- **Tareas:** Room con todas las tablas del modelo de datos y migraciones probadas. Pantallas para personas, fondos, planes y participaciones, con validación de ISIN. Sin datos de ejemplo en el código.
- **Hecha cuando:** das de alta tus planes desde el móvil y las pruebas de `core` y de las migraciones pasan.

### Fase 4 · Precios diarios

- **Antes, tú:** paso 5.
- **Tareas:** cliente de EODHD con el ticker de Xetra de cada fondo (`EUNL.XETRA`, por ejemplo). Lectura diaria con WorkManager y al abrir la app, sin pasar de 10 llamadas al día por móvil para que los dos juntos queden por debajo de las 20 gratuitas. Guardado por ISIN y fecha sin duplicar, y festivos de Xetra. Carga inicial de un año. Campo para meter un precio a mano y aviso de precio antiguo.
- **Hecha cuando:** tras un día laborable cada ETF tiene su cierre, y las pruebas usan respuestas grabadas.

### Fase 5 · Valoración y panel

- **Tareas:** módulo de valoración en `core`, sin efectos secundarios, que sigue las reglas. Panel con patrimonio total, por persona y por ETF, invertido, ganancia o pérdida y rentabilidad. Gráfico de evolución con `snapshots`. Foto diaria con WorkManager. Interruptor para ver las cifras con o sin estimaciones.
- **Hecha cuando:** las pruebas cubren fondos sin precio, planes con fecha de fin, `as_of` y redondeos, y las cifras cuadran con un ejemplo hecho a mano.

### Fase 6 · CSV de Trade Republic

- **Antes, tú:** paso 6.
- **Tareas:** importar el CSV desde el selector de archivos del móvil, eligiendo de qué persona es. Lector que detecta el separador y busca columnas por nombre. Sin duplicados por `transaction_id`. Recálculo de participaciones. Completar los movimientos de Trade Republic con las filas de efectivo. Resumen de lo importado y recordatorio si el último CSV tiene más de 35 días. El archivo no se guarda, solo las filas.
- **Hecha cuando:** importar dos veces el mismo archivo no duplica nada y las pruebas usan una muestra inventada con el formato de la tuya.

### Fase 7 · Conexión con los bancos

- **Antes, tú:** pasos 7 y 8.
- **Tareas:** firma del JWT RS256 en el móvil con la clave de la persona que conecta (máximo 24 horas de validez, según la referencia de Enable Banking). `GET /aspsps` para leer el nombre exacto de cada banco y sus días máximos de permiso; si Trade Republic no aparece en España, se busca en Alemania. `POST /auth` con un `state` aleatorio guardado. Vuelta del banco a la app que comprueba el `state` y llama a `POST /sessions`. **Primero se comprueba qué dirección de vuelta acepta Enable Banking:** una que la app capture sin web (lo preferido) o, si no, una página estática mínima sin datos que reenvía a la app; la fase explica en el PR qué se eligió y por qué. Nada más conectar, descarga del historial completo, que solo está disponible la primera hora. Cuentas emparejadas por `identification_hash`, porque su identificador cambia al reconectar. Pantalla de cuentas con titular (p1, p2 o conjunta) y alias.
- **Hecha cuando:** las pruebas con respuestas grabadas pasan y conectas Ibercaja de verdad (paso 9).

### Fase 8 · Emparejar y sincronizar los dos móviles

- **Tareas:** emparejamiento con Nearby Connections y un código de 6 cifras que se comprueba en las dos pantallas. Envío cifrado de las claves de Enable Banking, la de EODHD y las sesiones de banco. Botón *Sincronizar* que intercambia lo que cambió desde la última vez: planes, participaciones, filas del CSV, categorías puestas a mano, reglas de categorías, alias y titulares. Unión por identificador: gana el cambio más reciente (`updated_at`) y los borrados viajan como marcas. Los movimientos de los bancos también viajan, por si un móvil lleva días sin leer. Sin internet: solo Bluetooth y wifi directa entre los dos móviles.
- **Hecha cuando:** tras emparejar, cada móvil lee las cuentas que conectó el otro sin volver a autorizarlas, y las pruebas de unión cubren cambios cruzados, borrados y sincronizar dos veces seguidas.

### Fase 9 · Lectura automática de los bancos

- **Tareas:** lectura diaria con WorkManager (persona 1 por la mañana, persona 2 por la tarde) y al abrir la app si la última tiene más de 3 horas. Saldos y movimientos de cada cuenta, paginando con `continuation_key` hasta que no venga. Los últimos 10 días en cada pasada, con identificadores estables. Comprobar si Enable Banking deja indicar que estás delante y usarlo en las lecturas al abrir la app. Una sesión caducada o revocada marca la cuenta y lanza el aviso de reconexión. Un límite del banco (`ASPSP_RATE_LIMIT_EXCEEDED`) se reintenta en la pasada siguiente. Todo queda en `sync_runs`.
- **Hecha cuando:** los movimientos llegan solos dos días seguidos a los dos móviles y hay pruebas de paginación, caducidad y límite.

### Fase 10 · Categorías y resumen mensual

- **Tareas:** categorías, traspasos e inversión según las reglas. Cambiar la categoría de un movimiento tocándolo y editar las palabras clave. Vista mensual de ingresos, gastos, ahorro e invertido, por persona y conjunta.
- **Hecha cuando:** un cambio manual sobrevive a la siguiente lectura y a una sincronización, y cada regla tiene su prueba.

### Fase 11 · Avisos, copias y seguridad

- **Tareas:** notificaciones locales: permiso de banco que caduca en 14 y en 3 días, lectura fallida dos veces seguidas, resumen semanal del domingo y recordatorio del CSV. Exportación de todos los datos en JSON y CSV, sin claves ni sesiones. Restaurar desde esa exportación en un móvil nuevo. Revisión de que ningún secreto aparece en logs, exportaciones, capturas ni repo. Dependabot. `README` de mantenimiento.
- **Hecha cuando:** llega un aviso de prueba, has hecho una exportación y una restauración de prueba, y la revisión no deja nada abierto.

## Prompts para pegar en Claude Code

Cada sesión empieza en el repo `conjunta`, desde el móvil o desde cualquier PC. Lo que va en mayúsculas lo cambias tú.

**Una fase**

```text
Lee docs/PLAN.md y CLAUDE.md y haz la Fase N completa.
Rama nueva, pruebas y CI en verde; no me pidas claves. Si tienes una duda, pregúntame en vez de suponer.
Al terminar, dime en tres líneas qué pruebo en el móvil.
```

**Fase 6**, añade al prompt: `Esta es mi muestra del CSV de Trade Republic, con datos inventados: PEGA_AQUÍ_LA_MUESTRA. No la guardes tal cual en el repo: crea otra inventada con el mismo formato.`

**Fase 7**, añade al prompt: `Desarrolla y prueba con respuestas grabadas: no tienes acceso a la API real ni a las claves.`

**Reanudar una fase**

```text
Continúa la Fase N donde se quedó. Lee docs/PLAN.md, CLAUDE.md y la rama o el PR abierto de esta fase, termina lo que falte y deja CI en verde.
```

**Arreglar un fallo o pedir un cambio**

```text
En la app pasa esto / Quiero este cambio: DESCRIBE. Respeta docs/PLAN.md y CLAUDE.md, añade pruebas y abre un PR.
```

## Modelo de datos y reglas

Esta sección es la especificación que se sigue al pie de la letra. La base de datos es Room (SQLite) dentro de cada móvil. Las fechas se guardan como `YYYY-MM-DD` en hora de Madrid. Los importes se guardan en céntimos como enteros, y las participaciones y los precios como decimales exactos (`BigDecimal` guardado como texto), nunca como `Double`.

### Tablas

Todas las tablas que se editan a mano o se sincronizan llevan `updated_at` y `deleted` para la unión entre móviles.

| Tabla | Qué guarda | Campos principales |
| --- | --- | --- |
| `people` | Las dos personas | `id` (p1, p2), `name` |
| `funds` | Cada ETF que tenéis o planeáis | `isin`, `ticker` (Xetra, por ejemplo EUNL), `name`, `index_key` (sp500, world, europe, em, worldew, otro), `ter` |
| `prices` | Precio de cierre de cada día | `isin`, `date`, `price`, `source` (eodhd o manual) |
| `plans` | Planes semanales de Trade Republic | `id`, `person`, `isin`, `amount`, `weekday` (1 lunes a 7 domingo), `start`, `end` |
| `tr_trades` | Filas importadas del CSV de Trade Republic | `transaction_id`, `person`, `date`, `category`, `type`, `isin`, `shares`, `price`, `amount`, `fee`, `tax`, `description`, `import_id` |
| `imports` | Cada CSV importado | `id`, `person`, `filename`, `rows`, `first_date`, `last_date`, `imported_at` |
| `holdings` | Participaciones confirmadas por persona y ETF | `person`, `isin`, `shares`, `avg_price`, `as_of`, `source` (csv o manual) |
| `accounts` | Cuentas enlazadas por Enable Banking | `id`, `bank`, `name`, `iban_last4`, `currency`, `owner` (p1, p2, conjunta), `connected_by` (p1, p2), `alias`, `balance`, `balance_date`, `consent_until`, `status`, `last_sync` |
| `movements` | Movimientos de las cuentas | `account_id`, `id`, `date`, `amount` (con signo), `description`, `counterparty`, `source` (banco o csv), `category`, `category_source` (auto, regla, manual, traspaso), `pair_id` |
| `category_rules` | Palabras clave que asignan categoría | `id`, `keyword`, `category`, `priority` |
| `snapshots` | Foto diaria del patrimonio | `date`, `portfolio_value`, `invested`, `p1_value`, `p2_value`, `cash`, `estimated` |
| `sync_runs` | Registro de cada tarea automática | `id`, `kind` (precios, bancos, foto, avisos, sincronizar), `started_at`, `ok`, `note` |

Ninguna tabla guarda claves, contraseñas, el PIN de Trade Republic ni los identificadores de sesión de los bancos. Esos secretos van en el almacén cifrado de la fase 2: claves de Enable Banking de p1 y p2 (con su ID de aplicación), clave de EODHD y una entrada por sesión de banco (`session_id`, banco, quién la conectó y `valid_until`).

### Participaciones confirmadas

Trade Republic no publica el formato, pero se conoce por exportaciones reales que usan otros programas: CSV en UTF-8 con cabecera y 23 columnas en inglés (`datetime`, `date`, `category`, `type`, `name`, `symbol`, `shares`, `price`, `amount`, `fee`, `tax`, `description`, `transaction_id` y otras), punto como decimal y fechas ISO. Hay una variante con punto y coma, así que el lector detecta el separador y busca cada columna por su nombre. Cada fila se identifica por `transaction_id` y las repetidas se ignoran. Las ejecuciones del plan son filas `TRADING` / `BUY` sin comisión; las compras sueltas llevan comisión. Para cada persona y ETF, `shares` es la suma de compras menos ventas, `avg_price` es el coste de lo que queda, comisiones incluidas, dividido entre `shares`, y `as_of` es la fecha de la última operación del CSV. Antes de escribir el lector se confirma con tu muestra anonimizada (paso 6) cómo es el archivo de una cuenta española y qué columna trae el ISIN.

### Compras estimadas entre CSV y CSV

Para cada persona y ETF con participaciones o con plan:

1. Fechas de ejecución: cada día cuyo día de la semana coincide con el del plan, desde `start` hasta `end` o hasta hoy, y siempre posterior a `as_of`.
2. Precio de compra: el último precio guardado con fecha igual o anterior a ese día; si no hay ninguno, el precio actual; si tampoco, la compra cuenta a coste.
3. Participaciones estimadas: importe del plan entre precio de compra, sumado ejecución a ejecución.
4. Valor: (participaciones confirmadas + estimadas) por precio actual, más lo que cuente a coste. Invertido: participaciones confirmadas por precio medio, más el importe de las ejecuciones estimadas.
5. La app marca como estimada cualquier cifra que incluya ejecuciones sin confirmar, y ofrece verla sin ellas.

Al importar un CSV nuevo, `as_of` avanza y las estimaciones anteriores a esa fecha desaparecen solas, sustituidas por las compras reales.

### Movimientos de los bancos

- Solo se guardan movimientos contabilizados, nunca los pendientes.
- Importe con signo: positivo si entra dinero (`CRDT`), negativo si sale (`DBIT`).
- Fecha: la de contabilización; si falta, la de valor; si falta, la de la operación.
- Descripción: el concepto unido en una línea. Contraparte: el acreedor si sale dinero y el deudor si entra.
- Identificador estable: el `transaction_id` del banco, o `entry_reference`, o un hash de fecha, importe, descripción, contraparte y número de repetición dentro de la descarga, para que dos cafés iguales el mismo día no se fusionen. Los dos móviles calculan el mismo identificador para el mismo movimiento, así que la sincronización no duplica.
- Cada lectura vuelve a pedir los últimos 10 días y sustituye lo que haya cambiado, porque los bancos corrigen movimientos recientes. Un cambio de categoría hecho a mano se conserva.

En Trade Republic, Enable Banking solo da fecha, importe y dirección de cada movimiento. Al importar el CSV, sus filas de efectivo completan el concepto y la contraparte de los movimientos de esa persona con la misma fecha e importe, y añaden con `source` csv los que falten.

### Categorías

Se aplican en este orden y gana la primera que encaja, comparando sin mayúsculas ni tildes sobre la descripción más la contraparte.

1. **Cambio manual vuestro.** Siempre gana y nunca se recalcula.
2. **Traspaso entre cuentas.** Una salida en una cuenta y una entrada en otra cuenta vuestra, del mismo importe (con un margen de medio céntimo) y a 3 días o menos. Las dos quedan enlazadas por `pair_id` y no cuentan como ingreso ni gasto.
3. **Inversión.** Salidas de la cuenta de efectivo de Trade Republic sin descripción cuyo importe coincide con un plan activo del dueño de la cuenta, y también textos como plan de inversión, savings plan o sparplan.
4. **Reglas por palabra clave.** Nómina, intereses, supermercado, restaurantes, transporte, hogar y suministros, teléfono e internet, suscripciones, compras, salud, seguros, impuestos y tasas, efectivo y Bizum. La tabla `category_rules` empieza con las palabras clave de la tabla siguiente, y podéis añadir más desde la propia app.
5. **Sin regla.** Otros ingresos si es positivo y otros gastos si es negativo.

| Categoría | Palabras clave iniciales |
| --- | --- |
| Nómina | nomina, salario, payroll, haberes |
| Intereses | interes, intereses, interest, rendimiento |
| Supermercado | mercadona, carrefour, lidl, alcampo, eroski, aldi, consum, ahorramas, hipercor, supercor, bonpreu, condis, dia |
| Restaurantes | restaurante, cafeteria, glovo, just eat, uber eats, mcdonald, burger king, telepizza, foodhero, bar |
| Transporte | renfe, repsol, cepsa, galp, gasolinera, cabify, uber, metro, emt, alsa, parking, peaje, bp |
| Hogar y suministros | iberdrola, endesa, naturgy, totalenergies, holaluz, agua, comunidad, alquiler, hipoteca, gas |
| Teléfono e internet | movistar, vodafone, orange, digi, simyo, pepephone, o2, masmovil, lowi |
| Suscripciones | netflix, spotify, hbo, disney, prime video, amazon prime, apple.com, google storage, youtube |
| Compras | amazon, zara, el corte ingles, decathlon, ikea, aliexpress, shein, primark, mediamarkt |
| Salud | farmacia, clinica, dentista, sanitas, adeslas, dkv, hospital, optica |
| Seguros | seguro, mapfre, mutua, axa, allianz, linea directa, generali |
| Impuestos y tasas | agencia tributaria, aeat, ayuntamiento, dgt, hacienda, tasa |
| Efectivo | cajero, retirada, atm |
| Bizum | bizum |

La tabla va en orden de prioridad: así uber eats cae en restaurantes antes que uber en transporte, y amazon prime en suscripciones antes que amazon en compras. Las palabras cortas dia, bar, bp y gas solo cuentan como palabra completa, para que no se confundan con otras que las contienen.

### Totales

- **Ingresos:** suma de entradas que no son traspasos.
- **Gastos:** suma de salidas que no son traspasos ni inversión.
- **Invertido:** suma de las salidas de inversión, mostrada aparte.
- **Ahorro:** ingresos menos gastos.
- **Ganancia o pérdida de la cartera:** valor menos invertido, por ETF, por persona y total.
- **Patrimonio:** valor de la cartera más el saldo de todas las cuentas.

Cada cuenta tiene titular (persona 1, persona 2 o conjunta), así que todas las cifras se pueden ver por persona o juntas. La Ibercaja conjunta cuenta entera en la vista conjunta y no se reparte entre las personas.

## Riesgos, costes y mantenimiento

### Costes

| Concepto | Coste |
| --- | --- |
| Enable Banking | 0 € en modo restringido, para cuentas propias |
| EODHD | 0 € con 20 llamadas al día |
| GitHub y Actions | 0 € con repo privado |
| Claude | El plan que ya tienes |

### Riesgos y cómo se cubren

- **La clave privada vive en los móviles.** Ver *El riesgo que asumís*.
- **Trade Republic da poco por Enable Banking.** Solo la cuenta de efectivo, y cada movimiento llega con fecha, importe y dirección, sin concepto. El CSV mensual completa los conceptos y da las compras reales.
- **Trade Republic puede no aparecer para España.** Enable Banking lo anunció como *Trade Republic (DE)*. La fase 7 consulta la lista real; si no estuviera, la app sigue con Ibercaja y el CSV.
- **La vuelta del banco a la app.** No está comprobado qué direcciones de vuelta acepta Enable Banking. Lo comprueba la fase 7; en el peor caso hace falta una página estática mínima, sin datos, que reenvía a la app.
- **Un permiso puede caducar antes de tiempo.** Hay casos documentados de bancos españoles que cortan el permiso a las pocas horas. La app lo detecta en la siguiente lectura y avisa para reconectar.
- **Ibercaja admite una sola sesión activa** con el mismo proveedor, porque va por Redsys. Por eso la conecta un solo móvil y el otro recibe la sesión al sincronizar. No la conectéis a la vez desde otra app que use Enable Banking.
- **El historial completo solo se descarga la primera hora** tras autorizar; después, normalmente 90 días. Por eso la fase 7 lo baja todo al conectar.
- **Android retrasa las tareas en segundo plano** para ahorrar batería. Por eso la app también lee al abrirla, y el paso 11 quita la optimización de batería si hace falta.
- **Perder la clave de firma de la APK** obliga a desinstalar y borra los datos de ese móvil. Se recuperan del otro móvil con *Sincronizar* o desde una exportación.
- **Precios.** El cierre de Xetra puede diferir un poco del precio al que compra Trade Republic, y el CSV lo corrige con el precio real. Las condiciones de EODHD son para uso personal y no dejan compartir los datos. Si EODHD falla, queda el precio a mano.

### Lo que no se hace, a propósito

- No se usa pytr ni nada que entre con el PIN de Trade Republic: incumple su contrato y puede acabar en el cierre de la cuenta.
- No se usa Yahoo Finance: sus condiciones prohíben el acceso automático.
- La app solo lee; no compra, no vende y no mueve dinero.
- Sin servidor, nube, analítica ni informes de errores a terceros.
- Esto es un análisis personal, no asesoramiento financiero regulado.

### Mantenimiento

| Cada | Quién | Qué |
| --- | --- | --- |
| Cambio que quieras | Tú y Claude | Un prompt de cambio y un PR; al fusionar, instalas la APK nueva |
| Mes | Cada uno | Importar su CSV de Trade Republic, sincronizar los móviles y exportar una copia |
| 90 días | Cada uno | Renovar el permiso de su Trade Republic desde la app cuando avise |
| 180 días | Quien conectó Ibercaja | Renovar el permiso desde la app cuando avise y sincronizar |
| Si se pierde un móvil | El dueño de cada clave | En el panel de Enable Banking, generar una clave nueva para su aplicación, importarla en el móvil que queda y volver a conectar los bancos |
| Año | Tú | Fusionar las actualizaciones de dependencias |

### Fuentes consultadas

- Enable Banking: [referencia de la API](https://enablebanking.com/docs/api/reference/), [cuentas vinculadas](https://enablebanking.com/docs/api/linked-accounts/), [condiciones](https://enablebanking.com/terms/), [bancos de España](https://enablebanking.com/docs/markets/es/), [caso de permiso cortado antes de tiempo](https://github.com/securo-finance/securo/issues/1061)
- Precios: [límites de EODHD](https://eodhd.com/financial-apis/api-limits), [condiciones de EODHD](https://eodhd.com/financial-apis/terms-conditions), [condiciones de Yahoo](https://legal.yahoo.com/us/en/yahoo/terms/otos/index.html)
- CSV de Trade Republic: [lector de Portfolio Performance](https://github.com/portfolio-performance/portfolio/blob/master/name.abuchen.portfolio/src/name/abuchen/portfolio/datatransfer/traderepublic/TradeRepublicCSVExtractor.java), [exportación real de ejemplo](https://github.com/portfolio-performance/portfolio/blob/master/name.abuchen.portfolio.tests/src/name/abuchen/portfolio/datatransfer/traderepublic/TransactionExport01.csv)
- Android: [Keystore](https://developer.android.com/privacy-and-security/keystore), [BiometricPrompt](https://developer.android.com/identity/sign-in/biometric-auth), [WorkManager](https://developer.android.com/develop/background-work/background-tasks/persistent), [Nearby Connections](https://developers.google.com/nearby/connections/overview), [firma de apps](https://developer.android.com/studio/publish/app-signing)
