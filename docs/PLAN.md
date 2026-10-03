# Plan de la app Cartera conjunta

Versión del 2 de octubre de 2026. Repositorio: `jorgemuniesa-sketch/conjunta`. Sustituye al plan del 1 de octubre, que era una web en Cloudflare. El mismo 2 de octubre se añadió el buzón cifrado para sincronizar los móviles por internet.

## Resumen

La app será una **APK de Android** solo para vosotros dos. No hay base de datos en la nube ni nada a lo que se pueda entrar desde internet: cada móvil guarda sus datos y habla directamente con los bancos y con la fuente de precios. Lo único que hay en internet es un buzón cifrado por el que los dos móviles se pasan los cambios: guarda bloques que solo vuestros móviles pueden descifrar. Las claves de los bancos se meten desde la propia app, así que cambiarlas nunca obliga a tocar el código.

**Decisiones tomadas**

- **App nativa de Android en Kotlin.** Los dos usáis Android. Se instala descargando la APK desde GitHub, sin Play Store.
- **Todo en el móvil.** Los datos legibles solo están en los móviles. La app solo sale a internet para hablar con Enable Banking, con EODHD y con el buzón cifrado. Solo acepta conexiones del otro móvil emparejado, dentro de la wifi de casa o por Bluetooth, nunca desde internet.
- **Buzón cifrado para sincronizar.** Cada móvil sube sus cambios cifrados a un buzón en internet y baja los del otro cuando tiene conexión, sin tener que coincidir ni estar juntos. El buzón no tiene la clave y no puede leer nada (ver *Buzón cifrado*).
- **Claves en Ajustes.** Cada uno importa su clave de Enable Banking desde la app. Se guarda cifrada con el almacén seguro de Android (Keystore) y nunca está en el código, en GitHub ni en la APK.
- **Las claves de los dos en los dos móviles.** Así cada móvil lee todas las cuentas sin depender del otro. Las claves y las sesiones de los bancos solo pasan de un móvil a otro al emparejarlos o al sincronizar estando juntos; nunca por el buzón. Los datos (movimientos, planes, cambios a mano) sí viajan por el buzón, cifrados.
- **Lo más automático posible.** Las participaciones de los ETF se estiman solas a partir de las salidas de efectivo de Trade Republic; el CSV queda como opción para corregirlas.
- **Cuatro vistas:** persona 1 (sus cuentas), persona 2 (las suyas), conjunta (la Ibercaja, sin repartir) y total.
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
- Participaciones de los ETF: cada ejecución de un plan saca dinero de la cuenta de efectivo de Trade Republic, la app la empareja con el plan y calcula las participaciones con el cierre de ese día. También detecta salidas que se repiten cada semana y propone el plan.
- Categorías de ingresos y gastos, traspasos entre vuestras cuentas e inversión.
- Sincronización entre los dos móviles por el buzón cifrado, estén donde estén.
- Avisos en el móvil: permiso de un banco a punto de caducar, lectura fallida y resumen semanal.

**Qué no puede ser automático**

- Decir una vez qué ETF compra cada plan. La salida de dinero no lo dice, así que al dar de alta el plan (o al aceptar el que propone la app) se elige el ETF. Las compras sueltas no se distinguen de un pago con tarjeta: se marcan tocando el movimiento.
- Las participaciones exactas. Las estimadas se desvían un poco porque el cierre de Xetra no es el precio exacto al que compra Trade Republic. Si un día queréis cifras exactas, se importa el CSV de Trade Republic (opcional).
- Renovar el permiso de cada banco: cada 180 días en Ibercaja y cada 90 en Trade Republic, entrando en el banco desde la app. Lo exige la normativa europea (PSD2).

## Arquitectura

```mermaid
flowchart LR
  subgraph M1["Móvil persona 1"]
    A1["App<br/>datos locales + claves cifradas"]
  end
  subgraph M2["Móvil persona 2"]
    A2["App<br/>datos locales + claves cifradas"]
  end
  A1 <-->|"Emparejar y claves: wifi de casa o<br/>Bluetooth estando juntos, sin internet"| A2
  A1 <-->|"cambios cifrados"| B["Buzón cifrado<br/>Cloudflare Worker"]
  A2 <-->|"cambios cifrados"| B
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
| Buzón cifrado (Cloudflare Worker con Durable Object, carpeta `buzon/`) | Sincronización automática de los datos entre los dos móviles, sin coincidir | Gratis: 100.000 peticiones al día en el plan gratuito; se usan unas decenas |
| Nearby Connections (Google Play Services) | Emparejar los móviles y pasar las claves estando juntos | Los móviles tienen que estar cerca |
| Wifi de casa (descubrimiento local y conexión cifrada) | Sincronización directa, también de claves y sesiones, cuando los dos coinciden en casa | Los dos en la misma wifi y despiertos a la vez |
| Enable Banking | Saldos y movimientos | Gratis en modo restringido, solo cuentas del titular de la aplicación |
| EODHD | Precio de cierre de cada ETF en Xetra | 20 llamadas al día en el plan gratuito |
| GitHub y GitHub Actions | Código, pruebas, compilación y publicación de la APK | Gratis con repo privado (2.000 minutos al mes) |

### Lecturas automáticas

| Tarea | Cuándo | Qué hace |
| --- | --- | --- |
| Bancos y precios, móvil de la persona 1 | Una vez al día, por la mañana | Saldos y movimientos de las tres cuentas; precios de los ETF |
| Bancos y precios, móvil de la persona 2 | Una vez al día, por la tarde | Lo mismo |
| Al abrir la app | Si la última lectura tiene más de 3 horas, o al tocar *Actualizar* | Lo mismo, con vosotros delante |
| Foto y avisos | Una vez al día, por la noche, en cada móvil; la foto, además, al abrir la app y cuando llegan precios | Valor del día, permisos a punto de caducar y resumen del domingo |
| Buzón cifrado | Al abrir la app, poco después de cada cambio y cada pocas horas, con cualquier conexión | Baja el bloque del otro móvil, lo une a los datos y sube el propio si ha cambiado |
| Sincronizar en casa | Al abrir la app y en turnos de dos horas a la misma hora en los dos móviles, si el móvil está en una wifi | El móvil de identificador menor anuncia su presencia en la red y busca al otro; el de identificador mayor solo abre un puerto cuando ve esa presencia. Si se encuentran, intercambian cambios, claves y sesiones. Un turno que Android retrasa más de tres minutos no busca a nadie |

Los bancos suelen permitir unas cuatro lecturas al día cuando no estás delante. Con un móvil por la mañana y otro por la tarde se hacen dos por cuenta. Si Enable Banking permite indicar que estás delante al abrir la app, esas lecturas no cuentan para ese límite; se comprueba en la fase 6. Cada tarea se puede repetir sin duplicar nada y recupera los días que se haya saltado.

### Por qué así

- **Sin datos legibles fuera de los móviles.** No hay base de datos que proteger en internet. Cada móvil tiene una copia completa, así que cada uno es la copia de seguridad del otro.
- **Buzón cifrado y no conexión directa.** Para hablarse directamente (wifi, Bluetooth o cualquier conexión entre móviles) los dos tienen que estar despiertos a la vez, y Android aplaza el trabajo en segundo plano cuando el móvil está en reposo: en la práctica había que tocar *Sincronizar* en los dos a la vez. Con el buzón cada móvil sube y baja cuando puede. El servicio es mínimo, no tiene la clave y, si desaparece, no se pierde nada: solo está de paso lo que ya tienen los móviles.
- **Kotlin nativo y no web.** El Keystore, la huella, las tareas en segundo plano y la sincronización cercana son de Android y se usan directamente.
- **Claves en Ajustes y no en el código.** Si estuvieran en el código acabarían en GitHub y dentro de la APK, y cada cambio de clave obligaría a compilar de nuevo.
- **Las claves de los dos en los dos móviles.** Tras emparejar, cada móvil puede leer las tres cuentas. Si a un móvil le falta la sesión de una cuenta que conectó el otro (por ejemplo, tras renovar un permiso), no pasa nada: esa cuenta la lee el otro móvil y sus movimientos llegan por el buzón.

### El riesgo que asumís

Enable Banking pide no incluir la clave privada en apps instaladas en los dispositivos de los usuarios ([referencia de la API](https://enablebanking.com/docs/api/reference/)). Esta app lo hace a sabiendas, porque es la única forma de no tener servidor. Se compensa así:

- La clave nunca está en la APK ni en el repo: se importa en el móvil y se guarda cifrada con una clave AES del Keystore, que no se puede sacar del móvil.
- En modo restringido la clave solo sirve para leer vuestras propias cuentas y la app nunca mueve dinero.
- La app pide huella o PIN, no deja hacer capturas en Ajustes y no entra en las copias de seguridad de Google.
- Si perdéis un móvil, se genera una clave nueva en el panel de Enable Banking y la anterior deja de servir (ver *Mantenimiento*).

## Tus pasos obligatorios

Son los pasos que solo podéis hacer vosotros. En la app tú eres la persona 1 y tu pareja la persona 2. Ninguna clave, token o contraseña se pega nunca en el chat con Claude ni en GitHub.

### Antes de la fase 1

1. **Repositorio.** Hecho: `jorgemuniesa-sketch/conjunta`, privado.
2. **Inicia sesión en GitHub en el PC de desarrollo** con `gh auth login --web --git-protocol https`, para que Claude pueda abrir y fusionar los PR.

La clave de firma de la APK la genera Claude en tu PC sin mostrarla: la sube como secretos de GitHub Actions (`ANDROID_KEYSTORE_B64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`) y te deja una copia en una carpeta de tu PC fuera del repo. Guarda esa carpeta en tu gestor de contraseñas o en un USB: Android solo deja actualizar la app si la nueva versión va firmada con la misma clave, y GitHub no deja leer los secretos una vez guardados.

### Cuando se fusione la fase 1

3. **Instala la app en los dos móviles.** En el móvil, entra en GitHub → repo → *Releases*, descarga la última APK y ábrela. Android pedirá permitir instalar apps desde el navegador; acéptalo solo para esa instalación. Play Protect puede avisar de que es una app desconocida: es normal en una APK propia. Las versiones siguientes se instalan encima igual.

### Antes de la fase 4

4. **Clave de precios.** Regístrate gratis en eodhd.com, copia tu API token y pégalo en la app → *Ajustes* → *Precios* en tu móvil. Llega al otro móvil al sincronizar.

### Antes de la fase 5, cada uno

5. **Crea tu aplicación de Enable Banking.** En enablebanking.com, entra en el *Control Panel* con tu email y registra una aplicación de *Production* llamada `Cartera conjunta`. La dirección de vuelta exacta la fija la fase 5 tras comprobar qué acepta Enable Banking; se puede cambiar después en el panel. Genera la clave en el navegador y se descargará un archivo `.pem`. Después usa *Activate by linking accounts* y vincula tus cuentas: cada uno su Trade Republic, y la Ibercaja conjunta solo uno de los dos, porque admite una sola sesión activa.
6. **Importa tu clave en tu móvil.** En la app → *Ajustes* → *Bancos* → *Importar clave*, elige el `.pem` y escribe el ID de tu aplicación. Después borra el `.pem` de *Descargas* y guárdalo en tu gestor de contraseñas. No lo mandes por chat, email ni nube: la clave de cada uno llega al otro móvil al sincronizar.

### Cuando se fusione la fase 5

7. **Conecta los bancos desde la app.** *Inicio* → *Cuentas* → *Gestionar* → *Conectar banco*. Cada uno conecta su Trade Republic, y quien vinculó la Ibercaja la conecta desde su móvil.

### Cuando se fusione la fase 7

8. **Empareja los móviles una vez.** Juntos, en los dos móviles: *Ajustes* → *Sincronizar* → *Emparejar*, y comprobad que el código de 6 cifras coincide. Se pasan las claves y las sesiones de los bancos. Desde entonces cada móvil lee las tres cuentas y se sincronizan solos en la wifi de casa.

### Cuando se fusione la fase 9

9. **Di qué ETF compra cada plan.** La app propone los planes que detecta en las salidas de Trade Republic; cada uno elige el ETF de los suyos una vez.

### Cuando se fusione la fase 11

10. **Deja que la app trabaje en segundo plano.** Acepta los avisos y, si el móvil lo pide, quita la app de la optimización de batería para que las lecturas diarias no se retrasen.

### Para el buzón cifrado

11. **Pon el buzón en tu Cloudflare.** Con una cuenta gratuita de Cloudflare (dash.cloudflare.com): *Workers & Pages* → *Create application* → *Import a repository* → tu cuenta de GitHub → repositorio `conjunta`. Nombre del proyecto: `cartera-conjunta-buzon`, igual que en `buzon/wrangler.jsonc`. Directorio raíz (*Root directory*): `buzon`. El resto, como viene. Toca *Save and Deploy* y apunta la dirección que te da, del tipo `https://cartera-conjunta-buzon.<tu-subdominio>.workers.dev`. No hay que copiar ninguna clave: esa dirección no es secreta y se la dices a Claude para que la app la use.

Los PR de cada fase los abre Claude, que los fusiona cuando CI está en verde.

## Fases

Cada fase termina en un PR con pruebas y CI en verde. Al fusionarla, GitHub Actions publica una APK nueva en *Releases* y basta con instalarla encima de la anterior.

### Fase 1 · Base de la app Android

- **Tareas:** retirar el Worker de Cloudflare (`src/`, `public/`, `web/`, `migrations/`, `scripts/`, `test/`, `wrangler.jsonc` y la configuración de Node). Proyecto Gradle con dos módulos: `core`, en Kotlin puro y sin Android, para modelos, reglas de dinero y clientes HTTP; y `app`, la app Android con Jetpack Compose. Pantalla inicial *Cartera conjunta* en español. `android:allowBackup="false"` y solo el permiso de internet. CI con pruebas, lint y compilación en cada PR; en cada fusión a `main`, APK firmada y publicada en *Releases*. Generar la clave de firma y guardarla como secretos.
- **Hecha cuando:** CI está en verde, la APK de *Releases* se instala y una segunda versión se instala encima sin borrar nada.

### Fase 2 · Primer arranque, bloqueo y Ajustes

- **Tareas:** al abrir por primera vez, preguntar quién es (persona 1 o 2) y el nombre de cada uno. Bloqueo con huella o PIN del móvil (`BiometricPrompt`) al abrir y al volver tras 5 minutos fuera. Almacén de secretos: clave AES-GCM en el Keystore que cifra las claves de Enable Banking, la de EODHD y las sesiones de banco, guardadas aparte de la base de datos. *Ajustes* con *Importar clave* (`.pem` desde el selector de archivos o pegado, más el ID de la aplicación) y la clave de EODHD. Si la clave llega como `BEGIN RSA PRIVATE KEY` en vez de PKCS#8, la app la convierte o da un mensaje claro. Las claves nunca se vuelven a mostrar, solo si están y la fecha de importación. `FLAG_SECURE` en Ajustes.
- **Hecha cuando:** las pruebas cubren el cifrado, el formato del `.pem` y que una clave no aparece en logs ni en pantalla, y el bloqueo funciona.

### Fase 3 · Datos locales y cartera

- **Tareas:** Room con todas las tablas del modelo de datos y migraciones probadas. Pantallas para fondos, planes y participaciones de partida, con validación de ISIN. Sin datos de ejemplo en el código.
- **Hecha cuando:** se dan de alta fondos y planes desde el móvil y las pruebas pasan.

### Fase 4 · Precios diarios

- **Antes, tú:** paso 4.
- **Tareas:** cliente de EODHD con el ticker de Xetra de cada fondo (`EUNL.XETRA`, por ejemplo). Lectura diaria con WorkManager y al abrir la app, sin pasar de 10 llamadas al día por móvil para que los dos juntos queden por debajo de las 20 gratuitas. Guardado por ISIN y fecha sin duplicar, y festivos de Xetra. Carga inicial de un año. Precio a mano y aviso de precio antiguo. Un precio a mano no cuenta como descargado: los cierres se piden desde el último cierre de EODHD guardado y el de un día con precio a mano lo sustituye.
- **Hecha cuando:** tras un día laborable cada ETF tiene su cierre, y las pruebas usan respuestas grabadas.

### Fase 5 · Conexión con los bancos

- **Antes, tú:** pasos 5 y 6.
- **Tareas:** firma del JWT RS256 en el móvil con la clave de la persona que conecta (máximo 24 horas de validez, según la referencia de Enable Banking). `GET /aspsps` para leer el nombre exacto de cada banco y sus días máximos de permiso; si Trade Republic no aparece en España, se busca en Alemania. `POST /auth` con un `state` aleatorio guardado. Vuelta del banco a la app que comprueba el `state` y llama a `POST /sessions`. **Primero se comprueba qué dirección de vuelta acepta Enable Banking:** una que la app capture sin web (lo preferido) o, si no, una página estática mínima sin datos que reenvía a la app; el PR explica qué se eligió. Nada más conectar, descarga del historial completo, que solo está disponible la primera hora. Cuentas emparejadas por `identification_hash`, porque su identificador cambia al reconectar. Pantalla de cuentas con titular (p1, p2 o conjunta) y alias.
- **Hecha cuando:** las pruebas con respuestas grabadas pasan y conectas Ibercaja de verdad (paso 7).

### Fase 6 · Lectura automática de los bancos

- **Tareas:** lectura diaria con WorkManager (móvil de la persona 1 por la mañana, de la persona 2 por la tarde) y al abrir la app si la última tiene más de 3 horas. Saldos y movimientos de cada cuenta, paginando con `continuation_key` hasta que no venga. Los últimos 10 días en cada pasada, con identificadores estables. Comprobar si Enable Banking deja indicar que estás delante y usarlo en las lecturas al abrir la app. Una sesión caducada o revocada marca la cuenta y lanza el aviso de reconexión. Un límite del banco (`ASPSP_RATE_LIMIT_EXCEEDED`) se reintenta en la pasada siguiente. Todo queda en `sync_runs`.
- **Hecha cuando:** los movimientos llegan solos dos días seguidos y hay pruebas de paginación, caducidad y límite.

### Fase 7 · Emparejar y sincronizar los dos móviles

- **Tareas:** emparejamiento en persona con Nearby Connections y un código de 6 cifras que se comprueba en las dos pantallas; se intercambia una clave de emparejamiento. Envío cifrado de las claves de Enable Banking, la de EODHD y las sesiones de banco. Sincronización automática en la wifi: cada pocas horas el móvil se anuncia en la red local y busca al otro; solo habla con el móvil emparejado, con conexión cifrada y autenticada con la clave de emparejamiento. Botón *Sincronizar* por Nearby Connections para cuando estéis juntos fuera de casa. Se intercambia lo que cambió desde la última vez: planes, participaciones de partida, ETF asignados, categorías puestas a mano, reglas, alias, titulares, sesiones renovadas y movimientos. Unión por identificador: gana el cambio más reciente (`updated_at`) y los borrados viajan como marcas. *Desemparejar este móvil* (con confirmación) borra la clave de emparejamiento y lo recordado del otro móvil y cancela las tareas de sincronización; no borra datos ni sesiones de banco.
- **Hecha cuando:** tras emparejar, cada móvil lee las cuentas que conectó el otro sin volver a autorizarlas, un cambio en un móvil llega al otro en la wifi sin tocar nada, y las pruebas de unión cubren cambios cruzados, borrados y sincronizar dos veces seguidas.

### Fase 8 · Categorías, traspasos e inversión

- **Tareas:** categorías, traspasos e inversión según las reglas. Cambiar la categoría de un movimiento tocándolo y editar las palabras clave.
- **Hecha cuando:** un cambio manual sobrevive a la siguiente lectura y a una sincronización, y cada regla tiene su prueba.

### Fase 9 · Inversiones automáticas de Trade Republic

- **Tareas:** emparejar cada salida de inversión de Trade Republic con un plan y calcular sus participaciones según *Compras automáticas*. Detectar planes: salidas sin descripción del mismo importe que se repiten cada semana, el mismo día o en un día que cambia, proponen un plan, y la persona solo elige el ETF. Marcar cualquier movimiento como inversión en un ETF tocándolo, para las compras sueltas. Importación opcional del CSV de Trade Republic que sustituye las estimaciones por las compras reales hasta su fecha.
- **Hecha cuando:** las pruebas cubren el emparejado (dos planes el mismo día, ejecución desplazada por festivo, plan terminado, salida sin plan), la detección de planes y que importar el CSV dos veces no duplica nada.

### Fase 10 · Panel, vistas y resumen mensual

- **Tareas:** módulo de valoración en `core`, sin efectos secundarios. Panel con patrimonio, invertido, ganancia o pérdida y rentabilidad, por ETF. Selector de vista: persona 1, persona 2, conjunta y total. Vista mensual de ingresos, gastos por categoría, ahorro e invertido en cada vista. Gráfico de evolución con `snapshots` y foto diaria con WorkManager. Las cifras con estimaciones van marcadas.
- **Hecha cuando:** las pruebas cubren fondos sin precio, planes con fecha de fin, redondeos y las cuatro vistas, y las cifras cuadran con un ejemplo hecho a mano.

### Fase 11 · Avisos, copias y seguridad

- **Tareas:** notificaciones locales: permiso de banco que caduca en 14 y en 3 días, lectura fallida dos veces seguidas, móviles sin sincronizar en 7 días y resumen semanal del domingo. Con el móvil bloqueado solo se ve «tienes un aviso», salvo que en ese móvil se encienda *Mostrar el detalle con el móvil bloqueado*; el aviso de algo ya resuelto se retira solo. Exportación de todos los datos en JSON y CSV, sin claves ni sesiones, y restauración en un móvil nuevo. Revisión de que ningún secreto aparece en logs, exportaciones, capturas ni repo. Dependabot. `README` de mantenimiento.
- **Hecha cuando:** llega un aviso de prueba, una exportación se restaura bien y la revisión no deja nada abierto.

### Después de la fase 11 · Control de gastos mensual

Añadidos sobre las once fases, todos en la pestaña Movimientos y con las reglas de *Totales*. La pestaña enseña la lista del mes nada más entrar, con los ingresos, los gastos y el ahorro en una línea; los presupuestos y los gráficos están en el análisis del mes:

- **Buscador:** texto (concepto, contraparte o importe), vista, periodo, cuentas, categorías, tipo, importe y orden, con los totales de lo filtrado, cambio de categoría y exportación a CSV de lo que se ve.
- **Análisis del mes:** gastos, ingresos y ahorro frente al mes anterior y a la media de los 6 meses previos, ritmo de gasto con previsión a fin de mes, gastos por categoría, comercios donde más se gasta, evolución de 12 meses y suscripciones y recibos que se repiten cada mes.
- **Presupuestos:** un límite de gasto al mes por vista y categoría, según *Presupuestos*. Se ven en el análisis del mes y se editan desde ahí o desde Ajustes.
- **Planes de cualquier día:** planes semanales que Trade Republic ejecuta cada semana en un día distinto.

### Después de la fase 11 · Buzón cifrado

- **Servicio** (`buzon/`): un Cloudflare Worker con un Durable Object que guarda, por cada pareja de móviles, dos bloques cifrados. Sin dependencias; pruebas en memoria y en el motor de Cloudflare.
- **App:** claves del buzón derivadas del emparejamiento, cifrado y pasada según *Buzón cifrado*; pasadas automáticas, estado en *Ajustes* → *Sincronizar* y las cuentas que conectó el otro móvil sin sesión local dejan de contar como lectura fallida.
- **Hecho cuando:** las pruebas cubren el cifrado (bloque alterado, de otro buzón o devuelto al remitente), la pasada completa entre dos móviles simulados sin coincidir, y dos móviles reales se ponen al día sin tocar nada.

### Después de la fase 11 · Inicio a medida

Decidido por el dueño tras la revisión de la app:

- **Inicio a tu gusto:** Inicio está hecho de tarjetas (patrimonio, este mes, cuentas, evolución, reparto, ganancia por ETF y detalle por ETF). Cada persona elige en su móvil cuáles salen y en qué orden desde *Personalizar Inicio*; se guarda en las preferencias de ese móvil y no viaja al otro. Una tarjeta que la app añada después entra visible detrás de la que la precede de fábrica.
- **Este mes en Inicio:** ingresos, gastos, ahorro e invertido del mes en curso de la vista elegida, con las reglas de *Totales*, y el presupuesto del gasto total de esa vista si lo hay. Lleva a Movimientos.
- **Rentabilidad anual:** además de la ganancia sobre lo aportado, la tarjeta del patrimonio da la rentabilidad que cuenta cuándo entró cada euro (TIR, en `core/.../inversiones/Tir.kt`). Las participaciones de partida cuentan por lo que valían en su fecha, no por lo que costaron, y las compras por su importe. Se busca la rentabilidad diaria con la que esas aportaciones suman el valor de hoy, con `BigDecimal`. Con un año de datos o más se da al año; con menos, la acumulada desde la primera aportación, sin anualizar; con menos de una semana, o sin precio en la fecha de una partida, no se da.
- **Cuatro pestañas:** Inicio, Movimientos, Cartera y Ajustes. Las cuentas no tienen pestaña: sus saldos están en una tarjeta de Inicio (las de la vista elegida, con el aviso de renovar el permiso) y su pantalla de siempre, para conectar un banco, renovar, cambiar el alias o el titular y pedir una lectura, se abre con *Gestionar* desde esa tarjeta o desde Ajustes. La lectura de bancos al abrir la app, que antes hacía la pestaña Cuentas, la hace ahora la app al entrar.
- **Una sola vista:** la vista elegida (persona 1, persona 2, conjunta o total) es la misma en toda la app: Inicio, Movimientos, el análisis del mes, el buscador y los presupuestos pintan esa, y cualquiera de sus selectores la cambia para todos. Se guarda en las preferencias de ese móvil, se recuerda al volver a abrir la app (la primera vez es la total) y no viaja al otro.
- **Pendiente en Cartera:** si hay planes detectados sin ETF o compras sin asignar, Inicio lo dice arriba, en una tarjeta que lleva a Cartera, donde se resuelven.
- **Un solo estilo:** el mismo chip de elegir en toda la app (el elegido, en verde y con marca), las mismas tarjetas en el buscador y en Ajustes, y la misma vuelta arriba en todas las pantallas interiores. En Inicio cada cuenta sale por su nombre o alias, con el banco debajo.
- **Sin tirones:** los cálculos de Inicio, Movimientos, el buscador y Cartera se hacen fuera del hilo de la pantalla; mientras llegan se ve «Cargando…» y no ceros ni un «no hay» falso. El buscador busca un cuarto de segundo después de la última tecla.

## Prompts para pegar en Claude Code

Cada sesión empieza en el repo `conjunta`, desde el móvil o desde cualquier PC. Lo que va en mayúsculas lo cambias tú.

**Una fase**

```text
Lee docs/PLAN.md y CLAUDE.md y haz la Fase N completa.
Rama nueva, pruebas y CI en verde; no me pidas claves. Si tienes una duda, pregúntame en vez de suponer.
Al terminar, dime en tres líneas qué pruebo en el móvil.
```

**Fase 5**, añade al prompt: `Desarrolla y prueba con respuestas grabadas: no tienes acceso a la API real ni a las claves.`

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
| `plans` | Planes semanales de Trade Republic | `id`, `person`, `isin`, `amount`, `weekday` (1 lunes a 7 domingo; 0 si se ejecuta cada semana en un día distinto), `start`, `end`, `source` (manual o detectado). Un plan detectado lleva `end` si otro plan del mismo importe empieza después |
| `purchases` | Compras de ETF deducidas de las salidas de inversión. La clave es (`person`, `movement_id`): el identificador de un movimiento solo es único dentro de su cuenta, y dos personas que invierten lo mismo el mismo día tienen movimientos con el mismo identificador | `movement_id`, `person`, `isin` (vacío si está sin asignar), `plan_id`, `date`, `amount`, `price`, `price_date`, `shares`, `assigned_by` (plan, manual) |
| `tr_trades` | Filas importadas del CSV de Trade Republic (opcional) | `transaction_id`, `person`, `date`, `category`, `type`, `isin`, `shares`, `price`, `amount`, `fee`, `tax`, `description`, `import_id` |
| `imports` | Cada CSV importado | `id`, `person`, `filename`, `rows`, `first_date`, `last_date`, `imported_at` |
| `holdings` | Participaciones de partida por persona y ETF | `person`, `isin`, `shares`, `avg_price`, `as_of`, `source` (csv o manual) |
| `accounts` | Cuentas enlazadas por Enable Banking. Desde la versión 4 de la base de datos, el alias y el titular llevan su propia hora y su propio móvil | `id`, `bank`, `name`, `iban_last4`, `currency`, `owner` (p1, p2, conjunta), `connected_by` (p1, p2), `alias`, `balance`, `balance_date`, `consent_until`, `status`, `last_sync`, `ajustes_en` (hora del último cambio de `alias` u `owner`; 0 si nadie los ha cambiado), `ajustes_origen` (móvil que lo hizo) |
| `movements` | Movimientos de las cuentas | `account_id`, `id`, `date`, `amount` (con signo), `description`, `counterparty`, `source` (banco o csv), `category`, `category_source` (auto, regla, manual, traspaso), `pair_id` |
| `category_rules` | Palabras clave que asignan categoría | `id`, `keyword`, `category`, `priority` |
| `budgets` | Presupuestos mensuales de gasto (desde la versión 2 de la base de datos) | `id` (vista, categoría y mes de inicio), `scope` (p1, p2, conjunta, total), `category` (una categoría de gasto, o `todos` para el gasto total), `amount_cents`, `desde` (`YYYY-MM`) |
| `snapshots` | Foto diaria del patrimonio | `date`, `portfolio_value`, `invested`, `p1_value`, `p2_value`, `cash`, `estimated` |
| `sync_runs` | Registro de cada tarea automática | `id`, `kind` (precios, bancos, foto, avisos, sincronizar), `started_at`, `ok`, `note` |

Ninguna tabla guarda claves, contraseñas, el PIN de Trade Republic ni los identificadores de sesión de los bancos. Esos secretos van en el almacén cifrado de la fase 2: claves de Enable Banking de p1 y p2 (con su ID de aplicación), clave de EODHD y una entrada por sesión de banco (`session_id`, banco, quién la conectó y `valid_until`).

**Unión de las cuentas.** La fila de `accounts` lleva lo que viene del banco y lo que elige una persona, y se une en dos partes. El resto de la fila sigue la regla de siempre: gana el `updated_at` más reciente y, si empatan, el móvil de identificador menor. El `alias` y el `owner` se toman de la versión con `ajustes_en` mayor (a igualdad, la del `ajustes_origen` menor); si ninguna de las dos tiene `ajustes_en`, siguen al resto de la fila. Cambiar el alias o el titular sella solo `ajustes_en` y `ajustes_origen`; leer el banco no los toca. Así una lectura del banco en un móvil no devuelve el alias anterior, ni un cambio de alias un saldo anterior. La fila viaja al otro móvil si cualquiera de sus dos cambios le puede faltar.

### Compras automáticas de ETF

Trade Republic no deja leer las participaciones por ninguna API legal, pero cada compra saca dinero de la cuenta de efectivo y esa salida llega por Enable Banking. Para cada persona:

1. **Punto de partida.** Las participaciones de `holdings`: las que metéis a mano una vez (lo que teníais en la fecha del primer movimiento descargado) o las de un CSV. Si no hay, se parte de cero. `as_of` es la fecha de ese punto de partida. Para no teclearlas una a una, *Cartera* → *Participaciones de partida* → *Importar los datos de partida* admite un archivo `.csv`, o su texto pegado, con una línea por dato (`ETF;ISIN;ticker;nombre;índice;TER` y `PARTIDA;persona;ISIN;participaciones;precio medio;fecha`, con `yo`, `p1` o `p2` como persona): pasa por la misma validación que los formularios y, si una línea no vale, no se importa nada.
2. **Compras.** Cada movimiento de la cuenta de efectivo de Trade Republic de esa persona con categoría inversión y fecha posterior a `as_of` es una compra.
3. **ETF de cada compra.** Si la persona lo asignó a mano, ese. Si no, el plan activo de esa persona (`start` ≤ fecha ≤ `end`) con el mismo importe (con un margen de medio céntimo) cuyo día de la semana sea el de la fecha del movimiento o uno de los 3 días anteriores, porque los festivos y la contabilización desplazan la fecha. Si varios planes encajan con varios movimientos del mismo día, se reparten por orden de plan, uno a cada uno. A un plan de cualquier día (`weekday` 0) le toca como mucho una salida de su importe en cada semana, de lunes a domingo, si el plan estaba activo en esa fecha; con varios planes de cualquier día del mismo importe, las salidas de la semana se reparten por orden de plan, una a cada uno. El reparto es el mismo que usan las categorías: las salidas van por fecha e identificador y a cada una le toca el primer plan libre por fecha de inicio e identificador; cada ejecución (un plan en su día, o en su semana si es de cualquier día) se lleva una sola salida, y el plan tiene que estar activo el día de la ejecución, no el del apunte. Por eso una salida sin texto que es inversión por un plan tiene siempre la compra de ese plan. Solo quedan *sin asignar*, a coste, las salidas marcadas a mano como inversión o con texto de plan a las que no les toca ninguno.
4. **Precio de compra.** El cierre de Xetra de ese día; si no hay, el último anterior. Si no hay ninguno, la compra cuenta a coste y se recalcula cuando llegue un precio.
5. **Participaciones.** Importe entre precio de compra, con 6 decimales. Las ejecuciones de los planes no llevan comisión.
6. **Valor e invertido.** Valor: (participaciones de partida + compradas) por precio actual, más lo que cuente a coste. Invertido: participaciones de partida por su precio medio, más el importe de las compras. El precio actual de todos los ETF es el cierre de un mismo día (ver *Totales*).
7. **Marcado.** Toda cifra que incluya compras deducidas se marca como estimada.

Detección de planes: para cada importe hacen falta tres o más semanas seguidas (de lunes a domingo) con alguna salida candidata; la persona solo elige el ETF. Son candidatas las salidas sin texto de la cuenta de Trade Republic que no son traspaso ni tienen la categoría puesta a mano en otra cosa, y las inversiones (a mano o por su texto) a las que no les toca ningún plan y nadie ha asignado a mano. Las ejecuciones de un plan que ya existe nunca son candidatas, tampoco las anteriores a `as_of`, que no tienen compra.

- **Cuántos planes.** Lo más repetido de las salidas por semana (con empate, lo menor) y como mucho 5, para que una semana con movimientos de más no haga proponer planes que no existen.
- **Día fijo.** Si al menos 3 de cada 4 salidas caen en días de la semana que se repiten semana tras semana, y esos días no son más que los planes por semana, se propone un plan por cada uno de esos días.
- **Cualquier día.** Si el día cambia de una semana a otra, se propone un plan de cualquier día (`weekday` 0).
- **Sin pisar planes que ya existen.** Un plan propuesto termina (`end`) la víspera del primer plan del mismo importe que empieza después de él (del mismo día de la semana o de cualquier día, si el propuesto es de día fijo), y solo se propone si antes de ese fin quedan tres semanas de la racha. Así no se lleva las compras de un plan dado de alta con una fecha de inicio posterior a sus primeras ejecuciones.
- **Planes ya dados de alta.** Un plan que aún no se ha llevado ninguna salida cuenta como ya propuesto si estaba activo al empezar la racha.

Límites sin CSV: Enable Banking no da el concepto de los movimientos de Trade Republic, así que una compra suelta de un ETF no se distingue de un pago con tarjeta del mismo importe. Aparece como gasto hasta que la tocáis y la marcáis como inversión en un ETF. Las ventas y los dividendos tampoco se reconocen solos: entran como ingresos y se pueden reclasificar igual.

### CSV de Trade Republic (opcional)

Sirve para tener cifras exactas. Trade Republic no publica el formato, pero se conoce por exportaciones reales que usan otros programas: CSV en UTF-8 con cabecera y 23 columnas en inglés (`datetime`, `date`, `category`, `type`, `name`, `symbol`, `shares`, `price`, `amount`, `fee`, `tax`, `description`, `transaction_id` y otras), punto como decimal y fechas ISO. Hay una variante con punto y coma, así que el lector detecta el separador y busca cada columna por su nombre. Cada fila se identifica por `transaction_id` y las repetidas se ignoran. Para cada persona y ETF, `shares` es la suma de compras menos ventas, `avg_price` es el coste de lo que queda, comisiones incluidas, dividido entre `shares`. Las operaciones se aplican por fecha y, dentro del mismo día, las compras antes que las ventas y después por `transaction_id` (`tr_trades` no guarda la hora), así que el resultado es el mismo se importe en uno o en varios archivos; una fila sin fecha, importe, categoría o tipo se ignora. `as_of` es la fecha de la última operación del CSV: se guarda en `holdings` como nuevo punto de partida y las compras deducidas hasta esa fecha dejan de contar. Sus filas de efectivo completan además el concepto y la contraparte de los movimientos de Trade Republic con la misma fecha e importe. Si algún día lo usáis, se confirma el formato con una muestra vuestra anonimizada.

### Movimientos de los bancos

- Solo se guardan movimientos contabilizados, nunca los pendientes.
- Importe con signo: positivo si entra dinero (`CRDT`), negativo si sale (`DBIT`).
- Fecha: la de contabilización; si falta, la de valor; si falta, la de la operación.
- Descripción: el concepto unido en una línea. Contraparte: el acreedor si sale dinero y el deudor si entra.
- Identificador estable: el `entry_reference` del banco (Enable Banking lo garantiza inmutable para la misma cuenta y no recomienda usar `transaction_id` como referencia única) o, si no viene, un hash de fecha, importe, descripción, contraparte y número de repetición dentro de la descarga, para que dos cafés iguales el mismo día no se fusionen. `transaction_id` no se usa: puede cambiar entre lecturas. Los dos móviles calculan el mismo identificador para el mismo movimiento, así que la sincronización no duplica.
- Cada lectura vuelve a pedir los últimos 10 días y sustituye lo que haya cambiado, porque los bancos corrigen movimientos recientes. Un cambio de categoría hecho a mano se conserva.
- Si el banco corrige la fecha o el texto de un movimiento sin `entry_reference`, su identificador de hash cambia y el corregido llega como nuevo. Por eso, tras una lectura completa, los movimientos de origen banco con identificador de hash de la ventana releída que el banco ya no devuelve se marcan como borrados. No se toca nada de los tres primeros días de la ventana, ni anterior a cinco días antes del movimiento más antiguo devuelto, ni nada si la respuesta llega vacía. El movimiento nuevo del mismo importe y texto a cinco días o menos (o del mismo día e importe con otro texto, si solo hay uno) hereda la categoría puesta a mano. Un movimiento dado de baja que el banco vuelve a devolver se recupera.
- Una lectura solo cuenta como hecha (`last_sync`) si llegó hasta la última página. Si se corta por el máximo de páginas o de peticiones, o falla a medias, lo que llegó se guarda, no se da de baja nada y la siguiente pasada vuelve a pedir la misma ventana, empezando por esa cuenta.

En Trade Republic, Enable Banking solo da fecha, importe y dirección de cada movimiento. Si se importa el CSV, completa el concepto y la contraparte (ver *CSV de Trade Republic*).

### Categorías

Se aplican en este orden y gana la primera que encaja, comparando sin mayúsculas ni tildes sobre la descripción más la contraparte.

1. **Cambio manual vuestro.** Siempre gana y nunca se recalcula.
2. **Traspaso entre cuentas.** Una salida en una cuenta y una entrada en otra cuenta vuestra, del mismo importe (con un margen de medio céntimo) y a 3 días o menos. Las dos quedan enlazadas por `pair_id` y no cuentan como ingreso ni gasto. Una salida que es inversión (regla 3) no se empareja: la ejecución de un plan no se pierde porque esos días entre el mismo importe en otra cuenta.
3. **Inversión.** Salidas de la cuenta de efectivo de Trade Republic sin descripción a las que les toca la ejecución de un plan del dueño de la cuenta, dado de alta o detectado, en el mismo reparto que las compras (ver *Compras automáticas de ETF*, punto 3): mismo importe, día de la semana del plan en la fecha del movimiento o en uno de los 3 días anteriores, plan activo el día de la ejecución y una sola salida por ejecución. También textos como plan de inversión, savings plan o sparplan. Una salida igual fuera de esos días, o que llega cuando la ejecución ya tiene su salida, es un gasto.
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
- **Día de los precios.** Toda la cartera se valora con cierres del mismo día: el último en que todos los ETF con participaciones tienen cierre, buscando como mucho 7 días naturales hacia atrás desde el cierre más reciente. Es el mismo día para las dos personas y para todas las vistas. Si en esos días no hay ninguno común (un ETF lleva más de una semana sin precio), se valora con el día del cierre más reciente, cada ETF con su último cierre, y la valoración dice qué ETF van atrasados. Un ETF sin participaciones o sin ningún precio no cuenta para elegir el día.
- **Foto diaria.** La fecha de una foto es el día de Madrid del momento en que se hace, esté donde esté el móvil. Se rehace por la noche, al abrir la app y cuando llegan precios; la del mismo día sustituye a la anterior y, si no cambia nada, no se escribe.
- **Previsión de fin de mes.** Una sola para el análisis y los presupuestos: con meses previos, lo gastado más la media mensual de ese gasto por la parte del mes que falta; sin meses previos, o si su media es cero, lo gastado al ritmo de lo que va de mes. En un mes cerrado es lo gastado.

Cada cuenta tiene titular (persona 1, persona 2 o conjunta) y cada cifra se ve en cuatro vistas:

- **Persona 1** y **Persona 2:** solo sus cuentas y su cartera.
- **Conjunta:** solo la Ibercaja conjunta, entera, sin repartir entre las personas.
- **Total:** todo junto. Los traspasos entre vuestras cuentas no cuentan, aunque sean entre una cuenta personal y la conjunta.

### Presupuestos

Un presupuesto es un límite de gasto al mes para una vista y una categoría de gasto, o para el gasto total del mes. No hay presupuestos de ingresos, traspasos ni inversión.

- **Desde cuándo vale.** Un cambio vale desde el mes en que se hace; los meses anteriores conservan el límite que tenían. Para cada vista, categoría y mes vale el límite con `desde` más reciente que no sea posterior a ese mes. Quitar un presupuesto lo quita de todos los meses.
- **Gastado.** Los gastos del mes de esa vista y categoría según *Totales*: sin traspasos ni inversión.
- **Color.** Verde por debajo del 75 % del límite, ámbar del 75 % al 100 % y rojo por encima, comparando céntimos exactos.
- **Ritmo diario.** Lo que queda entre los días que quedan del mes, hoy incluido.
- **Previsión.** La de *Totales*, con lo gastado y la media de los meses previos del gasto total o de la categoría del presupuesto; es la misma cifra que da el análisis del mes. Si pasa del límite, la app avisa antes de que ocurra.
- **Entre móviles.** El id sale de la vista, la categoría y el mes de inicio, así que el mismo presupuesto creado en los dos móviles es una sola fila.

### Buzón cifrado

Los dos móviles se pasan los cambios por un buzón en internet sin tener que coincidir. El servicio no tiene la clave: guarda dos bloques cifrados por pareja de móviles, uno de cada móvil, y cada subida sustituye a la anterior.

- **Claves.** De la clave de emparejamiento y de los identificadores de los dos móviles se derivan con HKDF-SHA256 tres valores independientes: el identificador del buzón, el token que se enseña al servicio y la clave de cifrado. La clave de emparejamiento y la de cifrado nunca salen de los móviles. Al volver a emparejar cambia todo y el buzón anterior caduca solo.
- **Cifrado.** Cada bloque va comprimido y cifrado con AES-256-GCM, con un nonce aleatorio. Los datos autenticados llevan el buzón, quién lo envía y para quién: un bloque alterado, de otro buzón o devuelto a quien lo envió se rechaza entero.
- **Qué lleva un bloque.** La marca de agua de quien lo envía (lo que ya ha recibido del otro), la marca del otro con la que se preparó y los registros que al otro le faltan según esa marca. Nunca lleva claves de banco, la de EODHD ni sesiones: esas solo viajan de móvil a móvil al emparejar o al sincronizar estando juntos.
- **Pasada.** Bajar el bloque del otro si ha cambiado, unir sus registros con la regla de siempre (gana el cambio más reciente) y subir el propio si ha cambiado. La marca propia solo avanza si ya cubría la marca con la que el otro preparó el bloque; si no, los registros se unen igual y el otro prepara el siguiente bloque con la marca nueva. Repetir una pasada o recibir un bloque antiguo no cambia nada. Bajar y subir no dependen uno del otro: si el bloque del otro no se puede aplicar (por ejemplo, porque su app es de otra versión), el propio se sube igual.
- **Solape.** Cada bloque vuelve a llevar lo de los 5 minutos anteriores a la marca del otro. Una fila lleva la hora de cuando se preparó, no la de cuando se guardó, y sin ese margen una fila guardada tarde podría quedarse sin viajar.
- **Tras restaurar una copia.** La marca del móvil que restaura vuelve a cero y el otro le manda todo, también lo que hizo el propio móvil que restaura después de la copia. Al emparejar por primera vez pasa lo mismo: los datos viajan enteros una vez en cada sentido.
- **Versión de la base de datos.** Cada bloque dice con qué versión de la base de datos se hizo y solo se aplica si es la del móvil que lo recibe. Tras una actualización que la cambie, los móviles no se pasan nada hasta que los dos tienen la app nueva; no se pierde nada, porque cada uno sigue dejando su bloque.
- **Hora de los cambios.** Cada cambio se sella con la hora del móvil, que nunca se repite ni retrocede aunque el reloj se atrase, y nunca queda por debajo de lo último recibido del otro (`RelojDeCambios`). Si lo recordado se aleja más de un día del reloj, se descarta.
- **Cuándo.** Al abrir la app, poco después de cada cambio y cada pocas horas en segundo plano, con cualquier conexión a internet. Una pasada pedida mientras hay otra en espera o en marcha no se duplica ni cancela a la otra.
- **Bancos.** Cada móvil lee las cuentas de las que tiene sesión. Las que conectó el otro y no tienen sesión en este móvil llegan por el buzón y no cuentan como lectura fallida. Solo el móvil de quien conectó una cuenta la da por caducada: la sesión del otro puede ser una copia antigua.
- **Servicio.** Solo acepta a quien enseña el token del buzón y guarda de él un resumen, no el token. Bloques de hasta 8 MB (32 MB sin comprimir), 8 buzones a la vez y borrado de los buzones sin uso en 90 días. Un buzón nuevo que no cabe se rechaza antes de leer su bloque. No escribe logs. Lo que ve: cuándo se conecta cada móvil, desde qué dirección y cuánto ocupa cada bloque.
- **Límites conocidos.** Quien conozca la dirección puede ocupar los 8 buzones y dejar sin sitio a una pareja nueva durante 90 días; el buzón que ya existe no se ve afectado. Se arregla desplegando el servicio con otro nombre. Al volver a emparejar, el buzón anterior no se borra: caduca solo.

## Riesgos, costes y mantenimiento

### Costes

| Concepto | Coste |
| --- | --- |
| Enable Banking | 0 € en modo restringido, para cuentas propias |
| Buzón cifrado en Cloudflare | 0 € en el plan gratuito de Workers (100.000 peticiones al día; se usan unas decenas) |
| EODHD | 0 € con 20 llamadas al día |
| GitHub y Actions | 0 € con repo privado |
| Claude | El plan que ya tienes |

### Riesgos y cómo se cubren

- **La clave privada vive en los móviles.** Ver *El riesgo que asumís*.
- **El buzón está en internet.** Quien entrara en el servicio o en la cuenta de Cloudflare solo vería bloques cifrados: la clave no sale de los móviles y las claves de los bancos no pasan por el buzón. Si alguien lo llenara o lo borrara, los móviles dejarían de ponerse al día hasta arreglarlo, pero no se pierde nada: cada móvil conserva todos sus datos y la sincronización estando juntos sigue funcionando.
- **La dirección del buzón va en la app.** No es secreta: sin el token, que sale de la clave de emparejamiento, el servicio no deja leer ni escribir.
- **Trade Republic da poco por Enable Banking.** Solo la cuenta de efectivo, y cada movimiento llega con fecha, importe y dirección, sin concepto. Las compras de los planes se deducen solas; los pagos con tarjeta de Trade Republic quedan como *otros gastos* salvo que los recategoricéis o importéis el CSV.
- **Trade Republic puede no aparecer para España.** Enable Banking lo anunció como *Trade Republic (DE)*. La fase 5 consulta la lista real; si no estuviera, la app sigue con Ibercaja y las participaciones de Trade Republic se meten a mano o con el CSV.
- **La vuelta del banco a la app.** No está comprobado qué direcciones de vuelta acepta Enable Banking. Lo comprueba la fase 5; en el peor caso hace falta una página estática mínima, sin datos, que reenvía a la app.
- **Un permiso puede caducar antes de tiempo.** Hay casos documentados de bancos españoles que cortan el permiso a las pocas horas. La app lo detecta en la siguiente lectura y avisa para reconectar.
- **Ibercaja admite una sola sesión activa** con el mismo proveedor, porque va por Redsys. Por eso la conecta un solo móvil y el otro recibe la sesión al sincronizar. No la conectéis a la vez desde otra app que use Enable Banking.
- **El historial completo solo se descarga la primera hora** tras autorizar; después, normalmente 90 días. Por eso la fase 5 lo baja todo al conectar.
- **Android retrasa las tareas en segundo plano** para ahorrar batería. Por eso la app también lee al abrirla, y el paso 10 quita la optimización de batería si hace falta.
- **Perder la clave de firma de la APK** obliga a desinstalar y borra los datos de ese móvil. Se recuperan del otro móvil con *Sincronizar* o desde una exportación.
- **Sincronización en la wifi.** El móvil solo abre un puerto en la red local cuando ve en ella al móvil emparejado, y solo mientras dura el intento. Atiende las conexiones de una en una, da cinco segundos al saludo y cierra en el acto si no vale; tras 20 conexiones que no se autentican deja de escuchar. Solo responde al móvil emparejado, con la conexión cifrada y autenticada con la clave del emparejamiento, y nunca desde internet.
- **Precios.** El cierre de Xetra puede diferir un poco del precio al que compra Trade Republic, así que las participaciones deducidas se desvían un poco; el CSV opcional lo corrige con el precio real. Las condiciones de EODHD son para uso personal y no dejan compartir los datos. Si EODHD falla, queda el precio a mano.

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
| Mes | Uno de los dos | Exportar una copia de los datos |
| 90 días | Cada uno | Renovar el permiso de su Trade Republic desde la app cuando avise |
| 180 días | Quien conectó Ibercaja | Renovar el permiso desde la app cuando avise y sincronizar |
| Si se pierde un móvil | El dueño de cada clave | En el panel de Enable Banking, generar una clave nueva para su aplicación, importarla en el móvil que queda y volver a conectar los bancos |
| Año (o al caducar) | Tú | Renovar el token de EODHD y pegarlo en *Ajustes* → *Precios* |
| Mes | Claude o tú | Fusionar el PR de Dependabot si CI está en verde |
| Cuando cambie `buzon/` | Nadie | Cloudflare vuelve a desplegar el buzón solo al fusionar a `main` |
| Tras renovar un permiso o cambiar una clave | Los dos, si queréis | *Sincronizar* estando juntos para que el otro móvil también tenga la sesión o la clave nueva; no es obligatorio |

### Fuentes consultadas

- Enable Banking: [referencia de la API](https://enablebanking.com/docs/api/reference/), [cuentas vinculadas](https://enablebanking.com/docs/api/linked-accounts/), [condiciones](https://enablebanking.com/terms/), [bancos de España](https://enablebanking.com/docs/markets/es/), [caso de permiso cortado antes de tiempo](https://github.com/securo-finance/securo/issues/1061)
- Precios: [límites de EODHD](https://eodhd.com/financial-apis/api-limits), [condiciones de EODHD](https://eodhd.com/financial-apis/terms-conditions), [condiciones de Yahoo](https://legal.yahoo.com/us/en/yahoo/terms/otos/index.html)
- CSV de Trade Republic: [lector de Portfolio Performance](https://github.com/portfolio-performance/portfolio/blob/master/name.abuchen.portfolio/src/name/abuchen/portfolio/datatransfer/traderepublic/TradeRepublicCSVExtractor.java), [exportación real de ejemplo](https://github.com/portfolio-performance/portfolio/blob/master/name.abuchen.portfolio.tests/src/name/abuchen/portfolio/datatransfer/traderepublic/TransactionExport01.csv)
- Android: [Keystore](https://developer.android.com/privacy-and-security/keystore), [BiometricPrompt](https://developer.android.com/identity/sign-in/biometric-auth), [WorkManager](https://developer.android.com/develop/background-work/background-tasks/persistent), [Nearby Connections](https://developers.google.com/nearby/connections/overview), [firma de apps](https://developer.android.com/studio/publish/app-signing)
