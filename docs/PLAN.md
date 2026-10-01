# Plan de la app Cartera conjunta

Versión del 1 de octubre de 2026. Repositorio: `jorgemuniesa-sketch/conjunta`. Esta copia es la referencia para el desarrollo; el documento "Plan de la app Cartera conjunta" del proyecto inversiones es la versión para leer.

## Resumen

La app será una web instalable en el móvil (PWA) solo para vosotros dos, alojada gratis en Cloudflare, y Opus la construirá en 11 fases desde Claude Code en tu móvil. Tú tienes que hacer 12 pasos que nadie puede hacer por ti: crear cuentas, guardar claves y autorizar tus bancos.

**Decisiones tomadas**

- **App web instalable, no nativa.** Funciona igual en iPhone y Android, se instala desde el navegador y no necesita App Store ni cuenta de desarrollador de Apple (99 $ al año).
- **Todo en Cloudflare, plan gratuito.** Web, base de datos, tareas diarias y el acceso con tu email están en un solo sitio, sin servidores que mantener.
- **Bancos con Enable Banking.** Es gratis para uso personal. Cada uno conecta sus propias cuentas entrando en su banco, y la app nunca ve vuestras claves.
- **Repositorio en GitHub.** Opus trabaja ahí desde Claude Code en tu móvil, y cada cambio que apruebas se publica solo.

**Qué será automático**

- Precio diario de cada ETF y valor de la cartera de los dos.
- Movimientos de Ibercaja y de la cuenta de efectivo de Trade Republic, cada día, con ingresos y gastos por categoría.
- Estimación de las participaciones compradas con los planes semanales.
- Avisos al móvil: acceso a un banco a punto de caducar, sincronización fallida y resumen semanal.

**Qué no puede ser automático**

- Las participaciones exactas de los ETF de Trade Republic. No hay API legal para leerlas, así que una vez al mes subirás el CSV que exporta la app de Trade Republic.
- Renovar el permiso de cada banco: cada 180 días en Ibercaja y cada 90 en Trade Republic, entrando tú en el banco.

## Arquitectura

La app es una sola web que vive en Cloudflare. Vuestros móviles solo llegan a ella después de identificarse con un código por email, y es el servidor, nunca el móvil, el que habla con los bancos y con la fuente de precios.

```mermaid
flowchart LR
  M["Vuestros 2 móviles<br/>PWA, avisos y CSV"] -->|entrar| A
  subgraph CF["Cloudflare, plan gratuito"]
    A["Access<br/>código por email"] --> W["Worker: web y API"]
    W --> D[("D1")]
    C["Cron Triggers"] --> W
    S["Secretos"] -.-> W
  end
  W -->|avisos| M
  W --> EB["Enable Banking<br/>una app por persona"]
  EB --> I["Ibercaja<br/>permiso de 180 días"]
  EB --> T["Trade Republic<br/>efectivo, 90 días"]
  W --> E["EODHD<br/>cierre diario en Xetra"]
  O["Opus en Claude Code"] --> G["GitHub, repo privado"]
  G -->|despliegue al fusionar| CF
```

### Piezas y límites gratuitos

| Pieza | Para qué sirve | Límite gratuito |
| --- | --- | --- |
| Worker | Sirve la app y la API; calcula valoraciones, estimaciones y categorías | 100.000 peticiones al día y 10 ms de CPU por petición |
| D1 | Base de datos | 500 MB por base, 5 millones de filas leídas y 100.000 escritas al día |
| Cron Triggers | Tareas programadas | 5 por cuenta, siempre en hora UTC |
| Access (Zero Trust) | Entrada con un código de un solo uso enviado por email | 50 usuarios |
| Workers Builds | Publica cada cambio que fusionas en GitHub | 3.000 minutos de compilación al mes |
| Enable Banking | Lee saldos y movimientos de vuestros bancos | Gratis en modo restringido, solo para cuentas propias |
| EODHD | Precio de cierre de cada ETF en Xetra | 20 llamadas al día; bastan 5 |
| GitHub | Código, revisiones y pruebas automáticas | Repos privados gratis y 2.000 minutos de Actions al mes |

Para dos personas el uso real queda muy por debajo de todos los límites. El único que condiciona el diseño son los 10 ms de CPU: cada tarea hace poco cálculo y pasa casi todo el tiempo esperando respuestas de red, que no cuentan.

### Tareas programadas

| Tarea | UTC | Madrid (invierno / verano) | Qué hace |
| --- | --- | --- | --- |
| Precios | 19:45, de lunes a viernes | 20:45 / 21:45 | Guarda el cierre de Xetra de cada ETF |
| Bancos, mañana | 05:15, todos los días | 06:15 / 07:15 | Saldos y movimientos; reintenta los precios que falten |
| Bancos, tarde | 13:15, todos los días | 14:15 / 15:15 | Saldos y movimientos |
| Foto y avisos | 20:30, todos los días | 21:30 / 22:30 | Valor del día, permisos a punto de caducar y resumen del domingo |

Son dos lecturas de cada banco al día, por debajo del máximo de cuatro que suelen permitir los bancos cuando no estás delante. Cada tarea se puede repetir sin duplicar nada y recupera los días que se haya saltado.

### Por qué así

- **Web instalable en vez de app nativa.** Una sola base de código para iPhone y Android, sin App Store ni cuenta de desarrollador de Apple. Los avisos funcionan en iPhone desde iOS 16.4 si la app está añadida a la pantalla de inicio.
- **Cloudflare en vez de Supabase.** El plan gratis de Supabase pausa el proyecto tras una semana con poca actividad, algo fácil en vacaciones. Cloudflare no se pausa y reúne web, datos, tareas y acceso en un solo sitio.
- **Sin dominio propio.** La app vive en `cartera-conjunta.<tu-subdominio>.workers.dev` y Access funciona en esa dirección. Un dominio propio es opcional y de pago.
- **Una app de Enable Banking por persona.** El modo gratuito solo deja leer cuentas del titular que las vincula, así que cada uno crea la suya y conecta sus bancos.
- **Desarrollo sin claves reales.** Opus programa y prueba con datos simulados y respuestas grabadas. Las claves solo existen como secretos del Worker, así que nunca pasan por Claude ni por GitHub.

## Tus pasos obligatorios

Son 12 pasos que solo puedes hacer tú porque piden tu identidad, tu tarjeta o tu banco. Están ordenados por la fase de Opus que los necesita, así que no hace falta hacerlos todos el primer día. En la app tú eres la persona 1 y tu pareja la persona 2.

Ninguna clave, token o contraseña se pega nunca en el chat con Claude. Todas van directamente a Cloudflare como secretos, y Opus solo conoce sus nombres.

### Antes de la fase 1

1. **Crea el repositorio.** Hecho: `jorgemuniesa-sketch/conjunta`, privado. Este plan vive en `docs/PLAN.md`.
2. **Conecta Claude con GitHub.** Hecho: Claude tiene acceso a `conjunta`.
3. **Crea tu cuenta de Cloudflare.** Regístrate gratis en dash.cloudflare.com y activa la verificación en dos pasos. No hace falta crear la base de datos ni copiar su ID: `npm run deploy` crea la base `cartera` en el primer despliegue y, si ya existe una con ese nombre, usa esa.

### Cuando fusiones la fase 1

4. **Conecta el repo a Cloudflare.** *Workers & Pages* → *Create* → *Import a repository* → GitHub, e instala la app *Cloudflare Workers & Pages* solo en el repo `conjunta`. Nombre del Worker: `cartera-conjunta`, igual que en el código. Comando de despliegue: `npm run deploy`. Después, en el Worker → *Settings* → *Build* → *Branch control*, desmarca *Enable Preview Builds* para que solo se despliegue `main` (las vistas previas no pasarían por Access). Apunta la dirección que te da, del tipo `cartera-conjunta.<tu-subdominio>.workers.dev`.
5. **Dale permiso sobre la base de datos.** El token que Cloudflare crea solo para desplegar no puede tocar D1. En tu perfil → *API Tokens* → *Create Token* → plantilla *Edit Cloudflare Workers*, añade el permiso *Account · D1 · Edit* y créalo. En el Worker → *Settings* → *Build*, elige ese token y vuelve a lanzar la compilación. El token no se copia en ningún sitio más.
6. **Cierra la app para que solo entréis vosotros.** Abre *Zero Trust*, elige un nombre de equipo y el plan *Free*. Te pedirá una tarjeta aunque no cobra. En *Integrations* → *Identity providers*, añade *One-time PIN*. Después, en el Worker → *Settings* → *Domains & Routes* → *workers.dev*, activa *Cloudflare Access* y, en *Manage Cloudflare Access*, deja solo vuestros dos emails con duración de sesión de 1 mes.

### Antes de la fase 4

7. **Crea la clave de precios.** Regístrate gratis en eodhd.com y copia tu API token. En el Worker → *Settings* → *Variables and Secrets* → *Add*, tipo *Secret*, nombre `EODHD_API_KEY`.

### Antes de la fase 6

8. **Prepara una muestra del CSV.** En la app de Trade Republic: Perfil → Extractos → Exportación de transacciones → un mes → Crear. Copia la cabecera y cuatro filas: una ejecución del plan, un ingreso, un pago con tarjeta y unos intereses. Cambia importes, nombres, IBAN e identificadores por valores inventados y pégalo en el prompt de la fase 6.

### Antes de la fase 7, cada uno con sus bancos

9. **Crea tu aplicación de Enable Banking.** En enablebanking.com, entra en el *Control Panel* con tu email y registra una aplicación de *Production* llamada `Cartera conjunta`, con la redirección `https://cartera-conjunta.<tu-subdominio>.workers.dev/bank/callback`. Genera la clave en el navegador y se descargará un archivo `.pem`. Después usa *Activate by linking accounts*, entra en tu banco y vincula tus cuentas de Ibercaja o de Trade Republic. Tu pareja repite este paso con su propio email y sus propios bancos.
10. **Guarda las claves de Enable Banking.** En el Worker → *Settings* → *Variables and Secrets*, añade como *Secret* `EB_P1_APP_ID` (el ID de tu aplicación) y `EB_P1_KEY` (todo el contenido del `.pem`, con las líneas BEGIN y END). Los de tu pareja son `EB_P2_APP_ID` y `EB_P2_KEY`; hacedlo juntos para que su archivo no pase por ningún chat. Después guardad cada `.pem` en vuestro gestor de contraseñas y borradlo del móvil.

### Cuando fusiones la fase 7

11. **Conecta tus bancos desde la app.** Abre la app, entra con el código que llega a tu email y, en *Cuentas*, toca *Conectar banco* para cada banco tuyo. Tu pareja hace lo mismo con su email.

### Cuando fusiones la fase 10

12. **Instalad la app y activad los avisos.** En iPhone: Safari → Compartir → *Añadir a pantalla de inicio*. En Android: Chrome → menú → *Instalar app*. Abrid la app desde el icono, volved a entrar con el código del email (la app instalada no comparte sesión con el navegador) y tocad *Activar avisos*.

Los PR de cada fase los abre y los fusiona Claude cuando CI está en verde, así que no tienes que fusionar nada. Lo que toca hacer cada mes y cada pocos meses está en el último apartado.

## Plan de Opus, de principio a fin

Desde el 1 de octubre de 2026 el desarrollo lo lleva Claude desde el proyecto inversiones, con control total del repositorio: cada fase termina en un PR con pruebas y CI en verde que Claude fusiona. Los prompts de más abajo siguen sirviendo para sesiones sueltas en la pestaña **Code**.

### Cómo es cada sesión

1. En la app de Claude, pestaña **Code**, eliges el repo `conjunta` y pegas el prompt de la fase.
2. Opus lee `docs/PLAN.md` y `CLAUDE.md`, trabaja en una rama y te enseña el diff.
3. Se abre el PR. Cuando CI está en verde se fusiona y Cloudflare lo publica solo.
4. Si la cuota se acaba a mitad de fase, abres otra sesión con el prompt de reanudación.

### Reglas fijas para Opus

La fase 1 las copia en `CLAUDE.md`, así que se aplican en todas las sesiones.

- La interfaz está en español. El código es TypeScript estricto, con pocas dependencias y ninguna que necesite el `crypto` de Node.
- Una fase por PR, siempre con pruebas. Nada se fusiona con CI en rojo.
- Nunca pedir, mostrar, registrar en logs ni guardar en el repo claves, tokens, contraseñas ni el PIN de Trade Republic. Los secretos solo se leen de `env` dentro del Worker, y el JWT de Enable Banking nunca llega al navegador.
- Nunca usar pytr ni APIs privadas de Trade Republic, ni Yahoo Finance.
- Datos de prueba siempre inventados. Ningún dato real vuestro entra en el repo.
- Todo cálculo de dinero sigue el apartado *Modelo de datos y reglas*.
- Cada tarea programada se puede repetir sin duplicar nada, recupera los días perdidos, gasta poca CPU y no pasa de 50 consultas a D1 ni de 50 peticiones externas por ejecución.
- Si algo del plan no encaja con lo que encuentre, Opus elige lo más simple que cumpla los criterios de la fase y lo explica en el PR.

### Fase 1 · Base del proyecto

- **Antes, tú:** pasos 1 y 2 (hechos).
- **Tareas:** dejar este plan en `docs/PLAN.md` y crear `CLAUDE.md` con las reglas fijas. Worker en TypeScript con los archivos estáticos en `public/`. `wrangler.jsonc` con el nombre `cartera-conjunta`, el enlace `DB` a la base `cartera` y los crons comentados. Script `deploy` que crea la base si no existe, aplica migraciones y despliega. Pruebas con Vitest en el entorno de Workers. GitHub Actions con tipos, lint y pruebas en cada PR. Ruta `GET /api/health`.
- **Hecha cuando:** CI está en verde y, tras tus pasos 3 a 5, la dirección `workers.dev` muestra *Cartera conjunta* y `/api/health` dice qué migración está aplicada.

### Fase 2 · Solo vosotros dos

- **Antes, tú:** pasos 3 a 6.
- **Tareas:** leer la identidad de Access en cada petición (la identidad que Cloudflare da al Worker o el JWT `Cf-Access-Jwt-Assertion` validado con `jose`). La API responde 401 sin identidad. El primer acceso de cada email pregunta quién es (persona 1 o 2) y lo guarda en `people`, así que ningún email va en el código. El manifest se enlaza con `crossorigin="use-credentials"` y la app envía `X-Requested-With` para que una sesión caducada devuelva 401 en vez de una redirección.
- **Hecha cuando:** sin el código del email no se ve nada, y el inicio de sesión funciona en un iPhone con la web añadida a la pantalla de inicio. Es lo menos documentado del plan, así que se comprueba aquí antes de seguir.

### Fase 3 · Base de datos y cartera manual

- **Tareas:** migraciones con todas las tablas del modelo de datos. API y pantallas para personas, fondos, planes y participaciones, con validación de ISIN. Sin datos de ejemplo en el código: los metéis vosotros desde la app.
- **Hecha cuando:** das de alta tus planes desde el móvil y las pruebas de la API pasan.

### Fase 4 · Precios diarios

- **Antes, tú:** paso 7.
- **Tareas:** cliente de EODHD con el ticker de Xetra de cada fondo (`EUNL.XETRA`, por ejemplo). Tarea de 19:45 UTC de lunes a viernes, con reintento en la de la mañana. Guardado por ISIN y fecha sin duplicar, y festivos de Xetra. Carga inicial de un año. Campo para meter un precio a mano y aviso de precio antiguo.
- **Hecha cuando:** tras un día laborable cada ETF tiene su cierre, y las pruebas usan respuestas grabadas.

### Fase 5 · Valoración y panel

- **Tareas:** módulo de valoración sin efectos secundarios que sigue las reglas. Panel con patrimonio total, por persona y por ETF, invertido, ganancia y rentabilidad. Gráfico de evolución con `snapshots`. Foto diaria en la tarea de las 20:30 UTC. Interruptor para ver las cifras con o sin estimaciones.
- **Hecha cuando:** las pruebas cubren fondos sin precio, planes con fecha de fin, `as_of` y redondeos, y las cifras cuadran con un ejemplo hecho a mano.

### Fase 6 · CSV de Trade Republic

- **Antes, tú:** paso 8.
- **Tareas:** subir el CSV desde el móvil. Lector que detecta el separador y busca columnas por nombre. Sin duplicados por `transaction_id`. Recálculo de participaciones. Completar los movimientos de Trade Republic con las filas de efectivo. Resumen de lo importado y recordatorio si el último CSV tiene más de 35 días.
- **Hecha cuando:** importar dos veces el mismo archivo no duplica nada y las pruebas usan una muestra inventada con el formato de la tuya.

### Fase 7 · Conexión con los bancos

- **Antes, tú:** pasos 9 y 10.
- **Tareas:** firma del JWT RS256 con WebCrypto usando la aplicación de Enable Banking de quien ha entrado (clave PKCS#8; si llega como `BEGIN RSA PRIVATE KEY`, un mensaje claro). `GET /aspsps` para leer el nombre exacto de cada banco y sus días máximos de permiso; si Trade Republic no aparece en España, se busca en Alemania. `POST /auth` con un `state` aleatorio guardado. Ruta `/bank/callback` que comprueba el `state` y llama a `POST /sessions`. Nada más conectar, descarga del historial completo, que solo está disponible la primera hora. Cuentas emparejadas por `identification_hash`, porque su identificador cambia al reconectar. Pantalla de cuentas con dueño y alias.
- **Hecha cuando:** las pruebas con respuestas grabadas pasan y tú conectas Ibercaja de verdad (paso 11).

### Fase 8 · Sincronización automática

- **Tareas:** tareas de 05:15 y 13:15 UTC. Saldos y movimientos de cada cuenta, paginando con `continuation_key` hasta que no venga. Los últimos 10 días en cada pasada, con identificadores estables. Una sesión caducada o revocada marca la cuenta y lanza el aviso de reconexión. Un límite de consultas del banco (`ASPSP_RATE_LIMIT_EXCEEDED`) se reintenta en la pasada siguiente. Todo queda en `sync_runs`.
- **Hecha cuando:** los movimientos llegan solos dos días seguidos y hay pruebas de paginación, caducidad y límite.

### Fase 9 · Categorías y resumen mensual

- **Tareas:** categorías, traspasos e inversión según las reglas. Cambiar la categoría de un movimiento tocándolo y editar las palabras clave. Vista mensual de ingresos, gastos, ahorro e invertido, por persona y conjunta.
- **Hecha cuando:** un cambio manual sobrevive a la siguiente sincronización y cada regla tiene su prueba.

### Fase 10 · App instalable y avisos

- **Tareas:** manifest con `display: standalone` e iconos. Service worker que solo guarda la interfaz, nunca datos. Avisos con `@pushforge/builder` y claves VAPID que la app genera la primera vez y guarda en D1. Botón *Activar avisos* que pide el permiso en el mismo toque. Avisos: permiso de banco que caduca en 14 y en 3 días, sincronización fallida dos veces seguidas, resumen semanal del domingo y recordatorio del CSV. Las suscripciones que responden 404 o 410 se borran.
- **Hecha cuando:** la app está instalada en los dos móviles y llega un aviso de prueba.

### Fase 11 · Seguridad, copias y entrega

- **Tareas:** cabeceras de seguridad y CSP estricta. Revisión de que ningún secreto aparece en logs, respuestas ni repo. Exportación de todos los datos en JSON y CSV desde la app. Dependabot para las dependencias. `README` de mantenimiento: renovar permisos, cambiar claves y recuperar la base de datos con Time Travel.
- **Hecha cuando:** la revisión no deja nada abierto y has hecho una exportación de prueba.

## Prompts para pegar en Claude Code

Cada prompt abre una sesión nueva en la pestaña **Code** con el repo `conjunta`. Comprueba antes que el modelo es Opus (`/model opus`). Lo que va en mayúsculas lo cambias tú.

**Fase 1 · Base del proyecto**

```text
Vamos a construir la app Cartera conjunta. El plan completo está en docs/PLAN.md: léelo entero antes de empezar.
Haz la Fase 1 tal como la describe el plan: crea CLAUDE.md con las "Reglas fijas para Opus" y monta la base del proyecto.
No me pidas claves ni contraseñas. Trabaja en una rama, con pruebas, y deja CI en verde.
Al terminar, dime en tres líneas qué tengo que hacer yo (pasos 4 y 5 del plan).
```

**Fase 2 · Solo vosotros dos**

```text
Lee docs/PLAN.md y CLAUDE.md y haz la Fase 2 completa. Access ya está activado en workers.dev solo para nuestros dos emails.
Rama nueva, pruebas y CI en verde; no me pidas claves.
Al terminar, dime cómo probar el inicio de sesión en un iPhone con la web añadida a la pantalla de inicio.
```

**Fase 3 · Base de datos y cartera manual**

```text
Lee docs/PLAN.md y CLAUDE.md y haz la Fase 3 completa, con todas las tablas del modelo de datos.
Rama nueva, pruebas y CI en verde; no me pidas claves.
Al terminar, dime en tres líneas qué pruebo en el móvil.
```

**Fase 4 · Precios diarios**

```text
Lee docs/PLAN.md y CLAUDE.md y haz la Fase 4 completa. La clave de EODHD está en el secreto EODHD_API_KEY; los fondos son los que he dado de alta en la app, con su ticker de Xetra.
Rama nueva, pruebas con respuestas grabadas y CI en verde; no me pidas claves.
Al terminar, dime en tres líneas qué pruebo en el móvil.
```

**Fase 5 · Valoración y panel**

```text
Lee docs/PLAN.md y CLAUDE.md y haz la Fase 5 completa, siguiendo al pie de la letra las reglas de valoración y estimación.
Rama nueva, pruebas y CI en verde; no me pidas claves.
Al terminar, dime en tres líneas qué pruebo en el móvil.
```

**Fase 6 · CSV de Trade Republic**

```text
Lee docs/PLAN.md y CLAUDE.md y haz la Fase 6 completa. Esta es mi muestra del CSV de Trade Republic, con datos inventados:
PEGA_AQUÍ_LA_MUESTRA
Si no cuadra con el formato del plan, adapta el lector a la muestra. No guardes la muestra tal cual en el repo: crea otra inventada con el mismo formato.
Rama nueva, pruebas y CI en verde; no me pidas claves.
Al terminar, dime en tres líneas qué pruebo en el móvil.
```

**Fase 7 · Conexión con los bancos**

```text
Lee docs/PLAN.md y CLAUDE.md y haz la Fase 7 completa. Los secretos se llaman EB_P1_APP_ID, EB_P1_KEY, EB_P2_APP_ID y EB_P2_KEY, y la redirección registrada en Enable Banking es https://cartera-conjunta.TU_SUBDOMINIO.workers.dev/bank/callback.
Desarrolla y prueba con respuestas grabadas: tú no tienes acceso a la API real ni a las claves.
Rama nueva, pruebas y CI en verde; no me pidas claves.
Al terminar, dime en tres líneas cómo conecto mi banco desde la app.
```

**Fase 8 · Sincronización automática**

```text
Lee docs/PLAN.md y CLAUDE.md y haz la Fase 8 completa, activando en wrangler.jsonc los crons del plan.
Rama nueva, pruebas y CI en verde; no me pidas claves.
Al terminar, dime en tres líneas cómo compruebo que la sincronización funciona.
```

**Fase 9 · Categorías y resumen mensual**

```text
Lee docs/PLAN.md y CLAUDE.md y haz la Fase 9 completa, con una prueba por cada regla de categorías y traspasos.
Rama nueva, pruebas y CI en verde; no me pidas claves.
Al terminar, dime en tres líneas qué pruebo en el móvil.
```

**Fase 10 · App instalable y avisos**

```text
Lee docs/PLAN.md y CLAUDE.md y haz la Fase 10 completa.
Rama nueva, pruebas y CI en verde; no me pidas claves.
Al terminar, dime cómo instalarla en iPhone y Android y cómo enviar un aviso de prueba.
```

**Fase 11 · Seguridad, copias y entrega**

```text
Lee docs/PLAN.md y CLAUDE.md y haz la Fase 11 completa. Revisa todo el repo con ojos de atacante: secretos, permisos, cabeceras, entradas sin validar y datos que no deberían salir del servidor.
Rama nueva, pruebas y CI en verde; no me pidas claves.
Al terminar, dame la lista de lo que revisaste y lo que cambiaste.
```

### Para después

**Reanudar una fase a medias**

```text
Continúa la Fase N donde se quedó. Lee docs/PLAN.md, CLAUDE.md y la rama o el PR abierto de esta fase, termina lo que falte y deja CI en verde.
```

**Arreglar un fallo**

```text
En la app pasa esto: DESCRIBE_QUÉ_VES. Encuentra la causa, arréglalo con una prueba que lo cubra y abre un PR. Respeta docs/PLAN.md y CLAUDE.md.
```

**Pedir un cambio**

```text
Quiero este cambio en la app: DESCRIBE_EL_CAMBIO. Respeta docs/PLAN.md y CLAUDE.md, añade pruebas y abre un PR.
```

## Modelo de datos y reglas

Esta sección es la especificación que Opus debe seguir al pie de la letra. La base de datos es D1 (SQLite). Las fechas se guardan como `YYYY-MM-DD` en hora de Madrid, los importes en euros con dos decimales y los precios de los ETF en euros (cierre de Xetra).

### Tablas

| Tabla | Qué guarda | Campos principales |
| --- | --- | --- |
| `people` | Las dos personas | `id` (p1, p2), `name`, `email` |
| `funds` | Cada ETF que tenéis o planeáis | `isin`, `ticker` (Xetra, por ejemplo EUNL), `name`, `index_key` (sp500, world, europe, em, worldew, otro), `ter` |
| `prices` | Precio de cierre de cada día | `isin`, `date`, `price`, `source` |
| `plans` | Planes semanales de Trade Republic | `id`, `person`, `isin`, `amount`, `weekday` (1 lunes a 7 domingo), `start`, `end` |
| `tr_trades` | Filas importadas del CSV de Trade Republic | `transaction_id`, `person`, `date`, `category`, `type`, `isin`, `shares`, `price`, `amount`, `fee`, `tax`, `description`, `import_id` |
| `imports` | Cada CSV subido | `id`, `person`, `filename`, `rows`, `first_date`, `last_date`, `imported_at` |
| `holdings` | Participaciones confirmadas por persona y ETF | `person`, `isin`, `shares`, `avg_price`, `as_of`, `source` (csv o manual) |
| `accounts` | Cuentas enlazadas por Enable Banking | `id`, `bank`, `name`, `iban_last4`, `currency`, `owner` (p1, p2, conjunta), `alias`, `balance`, `balance_date`, `consent_until`, `status`, `last_sync` |
| `bank_sessions` | Sesiones de Enable Banking | `session_id`, `bank`, `valid_until`, `created_at` |
| `movements` | Movimientos de las cuentas | `account_id`, `id`, `date`, `amount` (con signo), `description`, `counterparty`, `source` (banco o csv), `category`, `category_source` (auto, regla, manual, traspaso), `pair_id` |
| `category_rules` | Palabras clave que asignan categoría | `id`, `keyword`, `category`, `priority` |
| `snapshots` | Foto diaria del patrimonio | `date`, `portfolio_value`, `invested`, `p1_value`, `p2_value`, `cash`, `estimated` |
| `sync_runs` | Registro de cada tarea automática | `id`, `kind` (precios, bancos, foto, avisos), `started_at`, `ok`, `note` |
| `push_subs` | Móviles que reciben avisos | `id`, `person`, `endpoint`, `p256dh`, `auth` |

Ninguna tabla guarda contraseñas, el PIN de Trade Republic ni la clave privada de Enable Banking. La clave vive solo como secreto de Cloudflare.

### Participaciones confirmadas

Trade Republic no publica el formato, pero se conoce por exportaciones reales que usan otros programas: CSV en UTF-8 con cabecera y 23 columnas en inglés (`datetime`, `date`, `category`, `type`, `name`, `symbol`, `shares`, `price`, `amount`, `fee`, `tax`, `description`, `transaction_id` y otras), punto como decimal y fechas ISO. Hay una variante con punto y coma, así que el lector detecta el separador y busca cada columna por su nombre. Cada fila se identifica por `transaction_id` y las repetidas se ignoran. Las ejecuciones del plan son filas `TRADING` / `BUY` sin comisión; las compras sueltas llevan comisión. Para cada persona y ETF, `shares` es la suma de compras menos ventas, `avg_price` es el coste de lo que queda, comisiones incluidas, dividido entre `shares`, y `as_of` es la fecha de la última operación del CSV. Antes de escribir el lector, Opus confirma con tu muestra anonimizada (paso 8) cómo es el archivo de una cuenta española y qué columna trae el ISIN.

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
- Identificador estable: el `transaction_id` del banco, o `entry_reference`, o un hash de fecha, importe, descripción, contraparte y número de repetición dentro de la descarga, para que dos cafés iguales el mismo día no se fusionen.
- Cada sincronización vuelve a pedir los últimos 10 días y sustituye lo que haya cambiado, porque los bancos corrigen movimientos recientes.

En Trade Republic, Enable Banking solo da fecha, importe y dirección de cada movimiento. Al importar el CSV, sus filas de efectivo completan el concepto y la contraparte de los movimientos de esa persona con la misma fecha e importe, y añaden con `source` csv los que falten.

### Categorías

Se aplican en este orden y gana la primera que encaja, comparando sin mayúsculas ni tildes sobre la descripción más la contraparte.

1. **Cambio manual tuyo.** Siempre gana y nunca se recalcula.
2. **Traspaso entre cuentas.** Una salida en una cuenta y una entrada en otra cuenta vuestra, del mismo importe (con un margen de medio céntimo) y a 3 días o menos. Las dos quedan enlazadas por `pair_id` y no cuentan como ingreso ni gasto.
3. **Inversión.** Salidas de la cuenta de efectivo de Trade Republic sin descripción cuyo importe coincide con un plan activo del dueño de la cuenta, y también textos como plan de inversión, savings plan o sparplan.
4. **Reglas por palabra clave.** Nómina, intereses, supermercado, restaurantes, transporte, hogar y suministros, teléfono e internet, suscripciones, compras, salud, seguros, impuestos y tasas, efectivo y Bizum. La tabla `category_rules` empieza con las palabras clave de la tabla siguiente, y tú puedes añadir más desde la propia app.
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
- **Patrimonio:** valor de la cartera más el saldo de todas las cuentas.

Cada cuenta tiene dueño (tú, tu pareja o conjunta), así que todas las cifras se pueden ver por persona o juntas.

## Riesgos, costes y mantenimiento

### Costes

| Concepto | Coste |
| --- | --- |
| Cloudflare: Worker, D1, Cron Triggers, Access y Builds | 0 €. Zero Trust pide una tarjeta al darte de alta, pero el plan gratuito no cobra |
| Enable Banking | 0 € en modo restringido, para cuentas propias |
| EODHD | 0 € con 20 llamadas al día |
| GitHub | 0 € con repo privado |
| Claude | El plan que ya tienes; Claude Code en la nube necesita Pro o Max |
| Opcional: Workers de pago | 5 $ al mes, solo si algún día no bastan los 10 ms de CPU |
| Opcional: dominio propio | De pago, solo si el inicio de sesión falla dentro de la app instalada en iPhone |

### Riesgos y cómo se cubren

- **Trade Republic da poco por Enable Banking.** Solo la cuenta de efectivo, y cada movimiento llega con fecha, importe y dirección, sin concepto. El CSV mensual completa los conceptos y da las compras reales.
- **Trade Republic puede no aparecer para España.** Enable Banking lo anunció como *Trade Republic (DE)*. La fase 7 consulta la lista real; si no estuviera, la app sigue con Ibercaja y el CSV.
- **Un permiso puede caducar antes de tiempo.** Hay casos documentados de bancos españoles que cortan el permiso a las pocas horas. La app lo detecta en la siguiente lectura y te avisa para reconectar.
- **Ibercaja admite una sola sesión activa** con el mismo proveedor, porque va por Redsys. Reconectar sustituye a la anterior, así que no la conectes a la vez desde otra app que use Enable Banking.
- **El historial completo solo se descarga la primera hora** tras autorizar; después, normalmente 90 días. Por eso la fase 7 lo baja todo al conectar.
- **Precios.** El cierre de Xetra puede diferir un poco del precio al que compra Trade Republic, y el CSV lo corrige con el precio real. Las condiciones de EODHD son para uso personal y no dejan compartir los datos; una app privada para dos es una zona gris, así que la clave nunca sale del servidor y los datos no se publican. Si EODHD falla, queda Alpha Vantage como respaldo (25 llamadas al día, sin comprobar que cubra estos ETF) y el precio a mano.
- **Inicio de sesión dentro de la app instalada en iPhone.** No está documentado que el código por email de Access funcione en una web instalada; la fase 2 lo prueba antes de construir nada más.
- **Límites gratuitos.** 10 ms de CPU por ejecución y 5 tareas programadas por cuenta; el diseño usa 4 y gasta poca CPU.
- **Copias.** D1 permite volver a cualquier momento de los últimos 7 días. Para más, exporta los datos desde la app una vez al mes.

### Lo que no se hace, a propósito

- No se usa pytr ni nada que entre con tu PIN de Trade Republic: incumple su contrato y puede acabar en el cierre de la cuenta.
- No se usa Yahoo Finance: sus condiciones prohíben el acceso automático.
- La app solo lee; no compra, no vende y no mueve dinero.
- Esto es un análisis personal, no asesoramiento financiero regulado.

### Mantenimiento

| Cada | Quién | Qué |
| --- | --- | --- |
| Cambio que quieras | Tú y Opus | Un prompt de cambio, un PR, y lo fusionas con CI en verde |
| Mes | Cada uno | Subir su CSV de Trade Republic y exportar una copia de los datos |
| 90 días | Quien tenga Trade Republic conectado | Renovar el permiso desde la app cuando avise |
| 180 días | Titular de Ibercaja | Renovar el permiso desde la app cuando avise |
| Año | Tú | Fusionar las actualizaciones de dependencias y revisar que las claves siguen activas |

### Fuentes consultadas

- Cloudflare: [límites de Workers](https://developers.cloudflare.com/workers/platform/limits/), [límites de D1](https://developers.cloudflare.com/d1/platform/limits/), [Cron Triggers](https://developers.cloudflare.com/workers/configuration/cron-triggers/), [Workers Builds](https://developers.cloudflare.com/workers/ci-cd/builds/configuration/), [Access en workers.dev](https://developers.cloudflare.com/changelog/post/2025-10-03-one-click-access-for-workers/), [One-time PIN](https://developers.cloudflare.com/cloudflare-one/integrations/identity-providers/one-time-pin/)
- Supabase: [pausa de proyectos gratuitos](https://supabase.com/docs/guides/platform/free-project-pausing)
- Enable Banking: [referencia de la API](https://enablebanking.com/docs/api/reference/), [cuentas vinculadas](https://enablebanking.com/docs/api/linked-accounts/), [condiciones](https://enablebanking.com/terms/), [bancos de España](https://enablebanking.com/docs/markets/es/), [caso de permiso cortado antes de tiempo](https://github.com/securo-finance/securo/issues/1061)
- Precios: [límites de EODHD](https://eodhd.com/financial-apis/api-limits), [condiciones de EODHD](https://eodhd.com/financial-apis/terms-conditions), [Alpha Vantage](https://www.alphavantage.co/documentation/), [condiciones de Yahoo](https://legal.yahoo.com/us/en/yahoo/terms/otos/index.html)
- CSV de Trade Republic: [lector de Portfolio Performance](https://github.com/portfolio-performance/portfolio/blob/master/name.abuchen.portfolio/src/name/abuchen/portfolio/datatransfer/traderepublic/TradeRepublicCSVExtractor.java), [exportación real de ejemplo](https://github.com/portfolio-performance/portfolio/blob/master/name.abuchen.portfolio.tests/src/name/abuchen/portfolio/datatransfer/traderepublic/TransactionExport01.csv)
- Avisos en iPhone: [Web Push en iOS](https://webkit.org/blog/13878/web-push-for-web-apps-on-ios-and-ipados/), [pushforge](https://github.com/draphy/pushforge)
- Claude Code en el móvil: [Claude Code en la web](https://code.claude.com/docs/en/claude-code-on-the-web), [entornos en la nube](https://code.claude.com/docs/en/cloud-environments)
