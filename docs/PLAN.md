# Plan de la app Cartera conjunta

Versión del 2 de octubre de 2026. Repositorio: `jorgemuniesa-sketch/conjunta`. Sustituye al plan del 1 de octubre, que era una web.

> **Nota del 13 de octubre de 2026: se quita el buzón cifrado.** El 2 de octubre se había añadido un buzón cifrado en internet (un Cloudflare Worker, carpeta `buzon/`) para que los móviles se pasaran los cambios sin coincidir. El dueño pidió quitarlo: «no quiero que tenga nada de salida a internet para que nadie pueda acceder a la app desde fuera de nuestros dispositivos móviles». Se quitan el servicio, su CI, el cliente, las pasadas automáticas y su tarjeta de *Ajustes* → *Sincronizar*. La app solo sale a internet para hablar con Enable Banking y con EODHD, y los dos móviles se sincronizan estando juntos (Nearby Connections) o en la misma wifi de casa. El servicio nunca llegó a desplegarse, así que no hubo datos que migrar. Lo que queda abajo ya no cuenta con él.

## Resumen

La app será una **APK de Android** solo para vosotros dos. No hay base de datos en la nube, servidor ni nada a lo que se pueda entrar desde internet: cada móvil guarda sus datos y habla directamente con los bancos y con la fuente de precios. Los dos móviles se pasan los cambios entre ellos, sin pasar por internet. Las claves de los bancos se meten desde la propia app, así que cambiarlas nunca obliga a tocar el código.

**Decisiones tomadas**

- **App nativa de Android en Kotlin.** Los dos usáis Android. Se instala descargando la APK desde GitHub, sin Play Store.
- **Todo en el móvil.** Los datos legibles solo están en los móviles. La app solo sale a internet para hablar con Enable Banking y con EODHD. Solo acepta conexiones del otro móvil emparejado, dentro de la wifi de casa o por Bluetooth, nunca desde internet.
- **Sincronizar solo de móvil a móvil.** Los dos móviles se pasan los cambios estando juntos (Bluetooth) o en la misma wifi de casa, cifrados con la clave del emparejamiento (ver *Sincronización entre móviles*). Ningún servicio en internet guarda ni ve nada.
- **Claves en Ajustes.** Cada uno importa su clave de Enable Banking desde la app. Se guarda cifrada con el almacén seguro de Android (Keystore) y nunca está en el código, en GitHub ni en la APK.
- **Las claves de los dos en los dos móviles.** Así cada móvil lee todas las cuentas sin depender del otro. Las claves y las sesiones de los bancos solo pasan de un móvil a otro al emparejarlos o al sincronizar, estando juntos o en casa, igual que los datos (movimientos, planes, cambios a mano).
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
- Sincronización entre los dos móviles en la wifi de casa, al abrir la app y cada dos horas. Fuera de casa, tocando *Sincronizar ahora* estando juntos.
- Avisos en el móvil: permiso de un banco a punto de caducar, lectura fallida y resumen semanal.

**Qué no puede ser automático**

- Decir una vez qué ETF compra cada plan. La salida de dinero no lo dice, así que al dar de alta el plan (o al aceptar el que propone la app) se elige el ETF. Las compras sueltas no se distinguen de un pago con tarjeta: se marcan tocando el movimiento.
- Las participaciones exactas al instante. Las que salen de las compras se cuentan con el cierre de Xetra de su día, que no es el precio exacto al que compra Trade Republic; cuadrar con Trade Republic (o importar su CSV) las deja exactas desde ese día.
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
  A1 <-->|"Emparejar, cambios y claves: wifi de casa o<br/>Bluetooth estando juntos, sin internet"| A2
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
| Nearby Connections (Google Play Services) | Emparejar los móviles y sincronizar, también las claves, estando juntos | Los móviles tienen que estar cerca |
| Wifi de casa (descubrimiento local y conexión cifrada) | Sincronización directa, también de claves y sesiones, cuando los dos coinciden en casa | Los dos en la misma wifi y despiertos a la vez |
| Enable Banking | Saldos y movimientos | Gratis en modo restringido, solo cuentas del titular de la aplicación |
| EODHD | Precio de cierre de cada ETF en Xetra | 20 llamadas al día en el plan gratuito |
| GitHub y GitHub Actions | Código, pruebas, compilación y publicación de la APK | Gratis con repo privado (2.000 minutos al mes) |

### Lecturas automáticas

| Tarea | Cuándo | Qué hace |
| --- | --- | --- |
| Bancos y precios, móvil de la persona 1 | Una vez al día, a las 8:00 | Saldos y movimientos de las tres cuentas; precios de los ETF |
| Bancos y precios, móvil de la persona 2 | Una vez al día, a las 19:00 | Lo mismo |
| Al abrir la app | Las cuentas que nadie ha leído en 6 horas (su `last_sync` es común a los dos móviles), con un intento por hora como mucho en cada móvil; una caducada, solo si ya tiene aquí su sesión renovada; al tocar *Actualizar*, todas | Lo mismo, con vosotros delante |
| Avisos | Una vez al día, a las 9:30, en cada móvil | Permisos a punto de caducar, lecturas fallidas, móviles sin sincronizar y, el lunes, el resumen de la semana anterior |
| Foto | Una vez al día, por la noche, en cada móvil; además, al abrir la app y cuando llegan precios | Valor del día |
| Sincronizar en casa | Al abrir la app y en turnos de dos horas a la misma hora en los dos móviles, si el móvil está en una wifi | El móvil de identificador menor anuncia su presencia en la red y busca al otro; el de identificador mayor solo abre un puerto cuando ve esa presencia. Si se encuentran, intercambian cambios, claves y sesiones. Un turno que Android retrasa más de tres minutos no busca a nadie |

Los bancos suelen permitir unas cuatro lecturas al día cuando no estás delante. Con un móvil por la mañana y otro por la tarde se hacen dos por cuenta. Las tareas diarias van siempre a su hora: cada ejecución fija la siguiente con `setNextScheduleTimeOverride` (una tarea periódica de un día cuenta desde que acaba la anterior y se va retrasando). Una pasada de lectura dura como mucho 8 minutos (WorkManager corta las tareas a los 10) y queda en `sync_runs` también si se corta; lo que falta se lee en la siguiente. El *Historial de lecturas* cuenta, por cuenta, las veces que el banco no dejó leerla por su límite. Si Enable Banking permite indicar que estás delante al abrir la app, esas lecturas no cuentan para ese límite; se comprueba en la fase 6. Cada tarea se puede repetir sin duplicar nada y recupera los días que se haya saltado.

### Por qué así

- **Sin datos legibles fuera de los móviles.** No hay base de datos que proteger en internet. Cada móvil tiene una copia completa, así que cada uno es la copia de seguridad del otro.
- **Solo conexión directa entre los móviles.** Nada de la app está en internet, así que nadie puede entrar en ella desde fuera de los dos móviles. El precio es que los dos tienen que coincidir: en la wifi de casa se buscan solos al abrir la app y cada dos horas, y fuera de casa se toca *Sincronizar ahora* en los dos estando juntos.
- **Kotlin nativo y no web.** El Keystore, la huella, las tareas en segundo plano y la sincronización cercana son de Android y se usan directamente.
- **Claves en Ajustes y no en el código.** Si estuvieran en el código acabarían en GitHub y dentro de la APK, y cada cambio de clave obligaría a compilar de nuevo.
- **Las claves de los dos en los dos móviles.** Tras emparejar, cada móvil puede leer las tres cuentas. Si a un móvil le falta la sesión de una cuenta que conectó el otro (por ejemplo, tras renovar un permiso), esa cuenta la lee el otro móvil y sus movimientos llegan la próxima vez que sincronicéis; mientras, este móvil avisa de que le falta la sesión.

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

4. **Clave de precios.** Regístrate gratis en eodhd.com, copia tu API token y pégalo en la app → *Ajustes* → *Precios de los ETF* en tu móvil. Llega al otro móvil al sincronizar.

### Antes de la fase 5, cada uno

5. **Crea tu aplicación de Enable Banking.** En enablebanking.com, entra en el *Control Panel* con tu email y registra una aplicación de *Production* llamada `Cartera conjunta`. La dirección de vuelta exacta la fija la fase 5 tras comprobar qué acepta Enable Banking; se puede cambiar después en el panel. Genera la clave en el navegador y se descargará un archivo `.pem`. Después usa *Activate by linking accounts* y vincula tus cuentas: cada uno su Trade Republic, y la Ibercaja conjunta solo uno de los dos, porque admite una sola sesión activa.
6. **Importa tu clave en tu móvil.** En la app → *Ajustes* → *Claves de los bancos* → *Importar .pem*, elige el `.pem` y escribe el ID de tu aplicación. Después borra el `.pem` de *Descargas* y guárdalo en tu gestor de contraseñas. No lo mandes por chat, email ni nube: la clave de cada uno llega al otro móvil al sincronizar.

### Cuando se fusione la fase 5

7. **Conecta los bancos desde la app.** *Inicio* → *Cuentas* → *Gestionar* → *Conectar banco*. Cada uno conecta su Trade Republic, y quien vinculó la Ibercaja la conecta desde su móvil.

### Cuando se fusione la fase 7

8. **Empareja los móviles una vez.** Juntos, en los dos móviles: *Ajustes* → *Sincronizar* → *Emparejar*, y comprobad que el código de 6 cifras coincide. Se pasan las claves y las sesiones de los bancos. Desde entonces cada móvil lee las tres cuentas y se sincronizan solos en la wifi de casa.

### Cuando se fusione la fase 9

9. **Di qué ETF compra cada plan.** La app propone los planes que detecta en las salidas de Trade Republic; cada uno elige el ETF de los suyos una vez.

### Cuando se fusione la fase 11

10. **Deja que la app trabaje en segundo plano.** Acepta los avisos y, si el móvil lo pide, quita la app de la optimización de batería para que las lecturas diarias no se retrasen.

Los PR de cada fase los abre Claude, que los fusiona cuando CI está en verde.

## Fases

Cada fase termina en un PR con pruebas y CI en verde. Al fusionarla, GitHub Actions publica una APK nueva en *Releases* y basta con instalarla encima de la anterior.

### Fase 1 · Base de la app Android

- **Tareas:** retirar la web anterior (`src/`, `public/`, `web/`, `migrations/`, `scripts/`, `test/` y la configuración de Node). Proyecto Gradle con dos módulos: `core`, en Kotlin puro y sin Android, para modelos, reglas de dinero y clientes HTTP; y `app`, la app Android con Jetpack Compose. Pantalla inicial *Cartera conjunta* en español. `android:allowBackup="false"` y solo el permiso de internet. CI con pruebas, lint y compilación en cada PR; en cada fusión a `main`, APK firmada y publicada en *Releases*. Generar la clave de firma y guardarla como secretos.
- **Hecha cuando:** CI está en verde, la APK de *Releases* se instala y una segunda versión se instala encima sin borrar nada.

### Fase 2 · Primer arranque, bloqueo y Ajustes

- **Tareas:** al abrir por primera vez, preguntar quién es (persona 1 o 2) y el nombre de cada uno. Bloqueo con huella o PIN del móvil (`BiometricPrompt`) al abrir y al volver tras 5 minutos fuera. Almacén de secretos: clave AES-GCM en el Keystore que cifra las claves de Enable Banking, la de EODHD y las sesiones de banco, guardadas aparte de la base de datos. *Ajustes* con *Importar clave* (`.pem` desde el selector de archivos o pegado, más el ID de la aplicación) y la clave de EODHD. Si la clave llega como `BEGIN RSA PRIVATE KEY` en vez de PKCS#8, la app la convierte o da un mensaje claro. Las claves nunca se vuelven a mostrar, solo si están y la fecha de importación. `FLAG_SECURE` en Ajustes.
- **Hecha cuando:** las pruebas cubren el cifrado, el formato del `.pem` y que una clave no aparece en logs ni en pantalla, y el bloqueo funciona.

### Fase 3 · Datos locales y cartera

- **Tareas:** Room con todas las tablas del modelo de datos y migraciones probadas. Pantallas para fondos, planes y participaciones de partida, con validación de ISIN. Sin datos de ejemplo en el código.
- **Hecha cuando:** se dan de alta fondos y planes desde el móvil y las pruebas pasan.

### Fase 4 · Precios diarios

- **Antes, tú:** paso 4.
- **Tareas:** cliente de EODHD con el ticker de Xetra de cada fondo (`EUNL.XETRA`, por ejemplo). Lectura diaria con WorkManager y al abrir la app, sin pasar de 10 llamadas al día por móvil para que los dos juntos queden por debajo de las 20 gratuitas. Guardado por ISIN y fecha sin duplicar, y festivos de Xetra. Carga inicial de un año. Precio a mano y aviso de precio antiguo. Un precio a mano no cuenta como descargado: los cierres se piden desde el último cierre de EODHD guardado y el de un día con precio a mano lo sustituye. Si EODHD aún no tiene el último cierre de un ETF (pasadas las 18:00 lo publica a veces más tarde), el móvil recuerda que lo pidió sin cierre nuevo y no lo vuelve a pedir en 2 horas, para no gastar una llamada por ETF cada vez que se abre la app.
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

### Después de la fase 11 · Sincronizar por internet (quitado)

Se hizo y se quitó el 13 de octubre de 2026 sin llegar a usarse: ver la nota del principio.

### Después de la fase 11 · Inicio a medida

Decidido por el dueño tras la revisión de la app:

- **Inicio a tu gusto:** Inicio está hecho de tarjetas (patrimonio, cómo va la bolsa, destacado, este mes, próximos cargos, cuentas, cuenta conjunta, objetivos, evolución, reparto, ganancia por ETF y detalle por ETF). Cada persona elige en su móvil cuáles salen y en qué orden desde *Personalizar Inicio*; se guarda en las preferencias de ese móvil y no viaja al otro. Una tarjeta que la app añada después entra visible detrás de la que la precede de fábrica.
- **Este mes en Inicio:** ingresos, gastos, ahorro e invertido del mes en curso de la vista elegida, con las reglas de *Totales*, y el presupuesto del gasto total de esa vista si lo hay. Lleva a Movimientos.
- **Rentabilidad anual:** además de la ganancia sobre lo aportado, la tarjeta del patrimonio da la rentabilidad que cuenta cuándo entró cada euro (TIR, en `core/.../inversiones/Tir.kt`). Las participaciones de partida cuentan por lo que valían en su fecha, no por lo que costaron, y las compras por su importe. Se busca la rentabilidad diaria con la que esas aportaciones suman el valor de hoy, con `BigDecimal`. Con un año de datos o más se da al año; con menos, la acumulada desde la primera aportación, sin anualizar; con menos de una semana, o sin precio en la fecha de una partida, no se da.
- **Cuatro pestañas:** Inicio, Movimientos, Cartera y Ajustes. Las cuentas no tienen pestaña: sus saldos están en una tarjeta de Inicio (las de la vista elegida, con el aviso de su permiso) y cada una se abre tocándola. La lista de cuentas, para conectar un banco o pedir una lectura, se abre con *Gestionar* desde esa tarjeta o desde Ajustes. La lectura de bancos al abrir la app, que antes hacía la pestaña Cuentas, la hace ahora la app al entrar.
- **Una sola vista:** la vista elegida (persona 1, persona 2, conjunta o total) es la misma en toda la app: Inicio, Movimientos, el análisis del mes, el buscador y los presupuestos pintan esa, y cualquiera de sus selectores la cambia para todos. Se guarda en las preferencias de ese móvil, se recuerda al volver a abrir la app (la primera vez es la total) y no viaja al otro.
- **Pendiente en Cartera:** si hay planes detectados sin ETF o compras sin asignar, Inicio lo dice arriba, en una tarjeta que lleva a Cartera, donde se resuelven.
- **Un solo estilo:** el mismo chip de elegir en toda la app (el elegido, en verde y con marca), las mismas tarjetas en el buscador y en Ajustes, y la misma vuelta arriba en todas las pantallas interiores. En Inicio cada cuenta sale por su nombre o alias, con el banco debajo.
- **Sin tirones:** los cálculos de Inicio, Movimientos, el buscador y Cartera se hacen fuera del hilo de la pantalla; mientras llegan se ve el esqueleto de la pantalla y no ceros ni un «no hay» falso. El buscador busca un cuarto de segundo después de la última tecla.

### Versión 2 · La app, a fondo

Una tanda sobre la app ya completa, pedida por el dueño: Inicio cuenta lo importante del mes, cada cuenta y cada ETF tienen su pantalla, Movimientos explica cada categoría y deja corregirla desde el propio movimiento, y Ajustes es un menú. Las reglas de cada cosa están en *Modelo de datos y reglas*. La base de datos pasa a la versión 5 (tablas `goals` y `pair_settings`, y `snapshots` empieza a viajar entre móviles): los dos móviles tienen que actualizar para volver a pasarse cambios (ver *Sincronización entre móviles*).

#### Inicio

- **Destacado y próximos cargos:** dos tarjetas más en Inicio, de la vista elegida. *Destacado* dice en como mucho tres frases, con sus cifras y sin consejos, lo más importante del mes (ver *Destacados*); al tocarla se va a Movimientos. *Próximos cargos* enseña los recibos y suscripciones que quedan por llegar este mes, los ingresos que faltan y el saldo previsto a fin de mes, y avisa si alguna cuenta se quedaría en negativo (ver *Próximos cargos*). Si no tienen nada que decir, no salen.
- **Cuenta conjunta:** las cifras en bruto de la cuenta común. En las vistas conjunta y total, y solo si hay alguna cuenta de titular conjunta, la tarjeta *Cuenta conjunta* enseña lo que ha entrado, lo que ha salido y lo que queda este mes, lo que ha salido frente a lo que ha entrado, lo que ha quedado en el año y el saldo de hoy. Al tocarla se abre su pantalla: el periodo (este mes, este año, 12 meses), lo que queda con lo que entra y lo que sale, el saldo de hoy, las barras por mes, de dónde viene lo que entra y en qué se va lo que sale (por categoría) y todos los movimientos del periodo, por días y de 25 en 25, que se tocan para ver su detalle. No dice de quién es el dinero ni compara a las dos personas. Las reglas están en *Cuenta conjunta*.
- **Vuestro patrimonio:** al tocar la tarjeta del patrimonio se abre su pantalla, de la vista elegida: lo de hoy (el mismo patrimonio que Inicio, con el efectivo y la cartera), lo que ha cambiado desde el primer día que se sabe, la evolución semana a semana del último año y en qué está hoy, por tipo (efectivo y cartera) o por cuenta, con lo que es del total y lo que ha cambiado cada parte. Las reglas están en *Patrimonio*.
- **Objetivos:** una tarjeta de Inicio con el progreso de los objetivos de ahorro de la vista elegida, según *Objetivos*, y su pantalla para crearlos, cambiarlos y borrarlos. Sin objetivos, la tarjeta es una línea que invita a crear el primero.
- **Tirar para actualizar:** tirando de Inicio se leen los bancos (la misma lectura con la persona delante que *Actualizar*), y los cierres que falten, en ese orden. Si ya hay una lectura en marcha no se pide otra: se espera a esa. Sin conexión no se intenta nada. Se espera como mucho 45 s a los bancos y 20 s a los precios; lo que no ha terminado sigue en segundo plano. El resultado se dice en una línea debajo del selector de vista que se va sola a los 4 s; manda, por este orden: un banco que no se ha podido leer, la falta de conexión, lo que sigue en segundo plano, «todo al día» y «aún no hay nada que actualizar».
- **Frescura:** debajo del selector de vista, «Actualizado hace 35 min»: la lectura más antigua de las cuentas de esa vista que se siguen leyendo. No cuentan las cuentas con el permiso caducado ni las que aún no se han leído. Menos de un minuto es «ahora mismo»; después, minutos, horas, «ayer» y días, siempre hacia abajo.
- **Primeros pasos:** mientras falte alguno, lo primero de Inicio es su lista: tener en el móvil una clave de Enable Banking (importada o recibida al emparejar), conectar un banco, añadir algún ETF, emparejar con el otro móvil y activar los avisos. Cada paso pendiente lleva a donde se hace. Con la app aún vacía (sin cuentas ni cartera) Inicio es solo el saludo y esa lista, entera; con datos, la lista va encima de las tarjetas y solo con lo que falta. *Ya lo haré* la cierra en ese móvil; sigue en *Ajustes* → *Primeros pasos* mientras quede alguno, y cuando están todos desaparece de los dos sitios.
- **La espera:** mientras llegan las primeras cifras se ve el esqueleto de la pantalla, con un brillo suave que no se mueve si el móvil tiene las animaciones quitadas; los lectores de pantalla leen «Cargando…». Inicio sale entero de una vez, cuando ya están sus cifras, las del mes, las cuentas y los primeros pasos; al presupuesto del mes y a las tarjetas de destacado, próximos cargos, cuenta conjunta y objetivos que estén a la vista los espera como mucho 2 s, y lo que no haya llegado aparece después.
- **Sin estimaciones:** no hay interruptor ni marca de estimado; la cartera cuenta siempre todo lo que se sabe (ver *Compras automáticas de ETF*, punto 7).
- **Ocultar importes:** el ojo de la cabecera de Inicio, o el interruptor de *Apariencia*, tapa con `••••` los importes de las tarjetas de Inicio; se recuerda en ese móvil y no viaja. Se quedan los porcentajes (rentabilidad, tasa de ahorro, presupuesto gastado) y la forma de los gráficos, sin cifras en los ejes; las participaciones también se tapan. Solo afecta a las tarjetas de Inicio: sus pantallas interiores (cuentas, cuenta conjunta, objetivos) y las demás pestañas enseñan siempre los importes, y ahí no hay ojo.

#### Las cuentas

- **Lista de cuentas** (*Gestionar*): arriba el saldo total y los botones *Actualizar* y *Conectar banco*; debajo, cada cuenta en una fila (nombre o alias, banco y últimas cifras, saldo) agrupadas por titular en este orden: conjunta, persona 1, persona 2, con el subtotal de cada grupo. Una fila solo lleva aviso si a su permiso le quedan 14 días o menos, si ha caducado (lo diga el estado de la cuenta o su fecha) o si su última lectura falló por la clave. Al final, cuándo fue la última lectura y su nota. Tocar una fila abre la pantalla de la cuenta.
- **Pantalla de una cuenta:** el nombre o alias, el banco, las últimas cifras y el titular; el saldo con su fecha y cuándo se leyó; el gráfico del saldo de los últimos 90 días (ver *Saldo de cada día de una cuenta*) con el saldo más bajo y el más alto; lo que ha entrado y salido este mes; los últimos 20 movimientos por día, con *Ver más* que carga 20 más; el estado del permiso (hasta cuándo y cuántos días quedan), la última lectura y quién la conectó; y el alias, el titular y para qué se usa (solo para invertir o también para pagar; ver *Categorías*, regla 3). *Leer ahora* lee solo esa cuenta, con el mismo tope de peticiones; queda en `sync_runs` como `bancos.cuenta`, no cuenta como la lectura de todas, y la pantalla dice si se está leyendo, si espera red o, si falló, por qué. *Reconectar* solo sale cuando la cuenta lleva aviso, arriba del todo, y abre el diálogo de conexión con quien la conectó y su banco ya elegidos.
- **Desde Inicio:** cada fila de la tarjeta de cuentas abre directamente la pantalla de esa cuenta, y de ella se vuelve a Inicio. Desde la lista, se vuelve a la lista.
- **Pegar la dirección de vuelta:** solo hace falta si el navegador no vuelve solo a la app al terminar en el banco. Está al final de la lista, en pequeño. Si en este móvil hay una conexión empezada que aún vale (una hora), se ofrece arriba, en la lista y en la pantalla de la cuenta, junto con *Descartar*, que olvida esa conexión.
- **Cuándo pasó algo** se dice como lo diría una persona, con los días de Madrid: «ahora mismo» (menos de un minuto), «hace 35 minutos», «hace 3 horas» (menos de seis), «hoy a las 8:15», «ayer a las 20:10», «anteayer a las 20:10», «el lunes a las 9:30» (de tres a seis días), «el 12 de septiembre» y, si es de otro año, «el 12 de septiembre de 2025» (`core/.../banco/TiempoDicho.kt`).
- **Avisos:** los de un permiso que caduca, una cuenta caducada o una que da error al leerse dicen dónde se arregla: se toca la cuenta en Inicio y ahí está *Reconectar* (y, si da error, por qué). El permiso lo renueva quien conectó la cuenta, en su móvil: en el de la otra persona, el aviso dice «Luis tiene que renovarlo en su móvil» en vez de pedir que se reconecte allí. El de lecturas fallidas (dos pasadas seguidas) dice el motivo de la última en palabras; no son fallos las páginas que quedan por leer, el tope de 50 peticiones, una pasada cortada ni la cuenta de la otra persona sin sesión en este móvil. El resumen semanal sale el lunes desde las 9:00, tras la lectura de la mañana, con la semana de lunes a domingo ya cerrada (si ese día no se pudo, el martes).

#### Movimientos

- **Detalle de un movimiento:** tocar un movimiento (en la lista del mes, en el buscador o en los movimientos de una categoría) abre su detalle: el concepto entero, el importe, la fecha, la cuenta, la categoría y por qué la tiene (la palabra clave que la puso, un cambio a mano, el traspaso con la otra cuenta y su fecha, o el plan cuya ejecución es) y, si es una compra de ETF deducida, el ETF, las participaciones y el cierre con el que se calcularon, con el cierre de su día. Desde ahí se cambia la categoría, se vuelve a la automática o se crea una regla con su comercio.
- **Regla con un comercio:** la app propone la palabra clave a partir del texto del banco (el comercio, sin las palabras de relleno de delante ni los números de operación, las fechas o la ciudad de detrás), se puede cambiar, y antes de guardar enseña cuántos movimientos cambian de categoría y cuáles, contados con el mismo categorizador que la aplicará.
- **Por revisar:** la lista del mes dice cuántos movimientos no ha sabido clasificar la app y lleva a ellos, agrupados por comercio, según *Por revisar*.
- **Del análisis a los movimientos:** tocar una categoría (en el reparto de gastos o en la lista frente a la media) o un comercio de «Dónde más gastáis» abre sus movimientos de ese mes con su total, que es la misma cifra del análisis: lo de la categoría en *Totales*, con lo devuelto ya restado, y debajo de dónde sale («120 € gastado − 30 € devuelto»); lo que entra y no resta (un ingreso, o lo devuelto que sobra) se dice aparte.
- **Resumen del año:** desde el análisis, el año natural en curso y los anteriores con datos, según *Resumen del año*.

#### Cartera

La pestaña Cartera es donde se entiende la inversión de un vistazo y se llega a cada ETF. Pinta la vista elegida, la misma de toda la app; la conjunta no tiene cartera y lo dice.

- **La pestaña, de arriba abajo:** lo pendiente (planes detectados sin ETF y compras sin asignar, en todas las vistas), el resumen de la vista (valor, ganancia en euros y en porcentaje, invertido, coste al año, día de los cierres), si las participaciones llevan compras desde el último dato real o son las de Trade Republic, con el botón de cuadrar, los ETF de la vista como filas que se tocan (valor de la posición, peso en la cartera y ganancia; debajo, las compras sin ETF a coste y los ETF dados de alta sin participaciones, con su último precio), cómo va la bolsa, el gráfico «Aportado y valor», lo que cuesta al año, la cuenta de «¿Y si sigo así?» y, debajo, la gestión.
- **Gestión plegada:** planes semanales, participaciones de partida, compras deducidas, CSV de Trade Republic y precios van en una tarjeta, cada sección en una línea que resume lo que hay y se abre al tocarla. No se pierde ninguna acción: añadir, editar y borrar planes y participaciones, importar los datos de partida, importar el CSV, asignar el ETF de una compra y poner un precio a mano.
- **La pantalla de un ETF:** se abre al tocar su fila y se vuelve con «Cartera» o con atrás. Lleva el nombre, ISIN, ticker, índice y TER; la posición total y la de cada persona (participaciones, valor, invertido, precio medio y ganancia); el gráfico de su precio con los rangos 1M, 3M, 1A y Todo, el último cierre con su fecha y el aviso de precio antiguo; sus compras deducidas, con las participaciones y el cierre de su día; los planes que lo compran; lo que cuesta al año; y las acciones que antes estaban en la lista: precio a mano, editar y borrar, que ahora pregunta antes.
- **Lo que cuesta al año** y **«¿Y si sigo así?»** siguen los apartados *Coste anual de la cartera* y *Proyección*.

#### Ajustes y apariencia

- **Ajustes es un menú:** filas agrupadas (*Vosotros*: nombres, cuentas y presupuestos; *Datos*: sincronizar y copias; *Conexiones*: claves de los bancos y precios de los ETF; *La app*: apariencia, avisos y primeros pasos), cada una con una línea que dice cómo está eso ahora y, si pide atención, en ámbar. Cada fila abre su pantalla interior, con la vuelta arriba; tocar la pestaña Ajustes estando dentro vuelve al menú. Toda la pestaña va con `FLAG_SECURE`. Si las claves guardadas no se pueden descifrar, el menú lo avisa arriba y deja borrarlas; el resto de Ajustes sigue a mano.
- **Sincronizar, copias y avisos:** cada una de esas pantallas lleva el título de su fila y, en una frase, lo que hay que saber: que los cambios, las claves y los permisos de los bancos solo pasan de móvil a móvil, que la exportación va sin cifrar y sin claves ni sesiones, y de qué avisa la app. Al exportar bien se apunta la fecha en ese móvil, y la fila de *Copias de los datos* dice hace cuánto fue la última exportación.
- **Tema:** como el móvil, claro u oscuro, en *Ajustes* → *Apariencia*. Se guarda en las preferencias de ese móvil, se aplica al momento en toda la app (también en la pantalla de la vuelta del banco) y no viaja al otro. Las pantallas del sistema (huella, selector de archivos) siguen el tema del móvil.
- **Primer arranque:** la pantalla dice que los nombres van en el mismo orden en los dos móviles, porque la persona 1 tiene que ser la misma en los dos, y que de quién es el móvil no se cambia después.

#### Hecha cuando

Las pruebas de `core` cubren las reglas nuevas (saldo de cada día, coste anual, proyección y precio medio, por revisar, resumen del año, próximos cargos, destacados, objetivos y cuenta conjunta); las de pantalla, cada pantalla nueva y el recorrido completo de la app (de Inicio a una cuenta, a la cuenta conjunta, a vuestro patrimonio y a los objetivos, de un movimiento a su detalle, de la cartera a un ETF y cada fila de Ajustes, con su vuelta), que con los importes ocultos ninguna tarjeta de Inicio enseña una cifra, la migración de la base de datos a la versión 5 y que los objetivos y las fotos diarias llegan de un móvil al otro; y todas las pantallas salen con datos inventados en claro y en oscuro.

### Después de la versión 2 · Inversiones al céntimo

Pedida por el dueño: que la cartera sea la de verdad y ver cómo le va la bolsa a cada uno. La base de datos pasa a la versión 6 (tabla `share_checks` y columna `accounts.invest_only`): los dos móviles tienen que actualizar para volver a pasarse cambios.

- **De partida, una vez:** lo que ya se tenía entra con *Importar los datos de partida* (o el CSV de Trade Republic). Desde ahí todo es automático.
- **Lo que Trade Republic invierte es inversión, no gasto:** las salidas sin concepto de Trade Republic a las que les toca la ejecución de un plan se suman solas a las participaciones de su ETF (ver *Categorías*, regla 3). Con Trade Republic también se paga, así que las demás salidas son un gasto mientras nadie las marque como inversión. En la pantalla de la cuenta, *Para qué se usa* deja decir que una cuenta es *solo para invertir*: entonces todas sus salidas sin concepto que no son un traspaso cuentan como inversión, y las que no son de un plan quedan como compras sin asignar, arriba en Cartera, hasta que se les elige el ETF. (En la 1.0.109 las cuentas de Trade Republic eran solo para invertir de fábrica; el dueño dijo que con ellas también se paga y desde la versión siguiente ninguna lo es si nadie lo dice.)
- **La inversión no es un gasto:** pedido por el dueño al ver la lista de movimientos. Una inversión se trata como un traspaso del efectivo a la cartera: nunca contó en los gastos, y ahora tampoco lo parece (ver *Totales*). Lo que vuelve de la cartera deja de contar como ingreso.
- **Traspasos con el fin de semana por medio:** una transferencia entre vuestras cuentas no cuenta como gasto ni como ingreso aunque tarde en llegar. Los tres días de margen entre la salida y la entrada pasan a ser tres días de lunes a viernes (ver *Categorías*, regla 2): la que sale un viernes y llega el martes también se empareja.
- **Cada ETF cuenta desde su propia partida** (ver *Compras automáticas de ETF*, punto 2): dar de alta más tarde la partida de un ETF nuevo no se lleva por delante las compras de los demás.
- **Cuadrar con Trade Republic:** las participaciones que la app deduce se cuentan con el cierre de Xetra de cada día; copiando las que pone el bróker pasan a ser las de verdad (ver *Cuadrar con Trade Republic*). Bajo el resumen de Cartera, una tarjeta dice si las participaciones de la vista llevan compras desde el último dato real o son las de Trade Republic, y lleva a la pantalla de cuadrar; también se llega desde la pantalla de un ETF. En ella se elige la persona, y por cada ETF se ve lo que calcula la app y se escribe lo que pone Trade Republic (o se toca *Coincide*); lo que se deja en blanco no se toca. Al escribir sale lo que se aparta y, si es más de lo que explica calcular con el cierre del día, un aviso de que puede faltar una compra o una venta. Con las participaciones escritas se puede apuntar también el precio medio de compra del bróker. Debajo, los cuadres anteriores de esa persona, que se pueden borrar.
- **Cómo va la bolsa:** lo que ha hecho el mercado con la cartera de cada vista, sin contar lo aportado (ver *Cómo va la bolsa*), en una tarjeta de Cartera y otra de Inicio.
  - *En Cartera*, debajo de los ETF de la vista: se elige el periodo (día, semana, mes, 3 meses, este año, 12 meses o todo; solo salen los que se pueden contar, y se abre con el mes). Enseña de qué día a qué día va la cuenta, lo ganado o perdido en euros y, al lado, el tanto por ciento. Si la cartera empieza después del principio del periodo, lo dice. La línea del periodo va en tantos por ciento sobre el principio, no en dinero: marca el punto de partida, lo más alto y lo más bajo, va en verde si acaba por encima y en rojo si acaba por debajo, y al tocarla dice cómo iba ese día. Debajo, lo que valía la cartera al empezar, lo aportado en ese tiempo (que no cuenta como ganancia) y una fila por ETF con lo que ha supuesto en euros y lo que ha cambiado su precio («—» si no hay precios tan atrás). Una nota explica la diferencia entre el porcentaje de cada ETF y el de la cartera, y con qué cierres está hecha la cuenta. Sin nada que contar, la tarjeta no sale.
  - *En Inicio*, detrás de la del patrimonio: hasta tres celdas de la cartera de la vista elegida, el último día (con su fecha), un mes y este año (con el día desde el que cuentan), cada una con su tanto por ciento y sus euros. La celda de un periodo que no se puede contar no sale; sin ninguna, tampoco la tarjeta. Al tocarla se va a Cartera. Con los importes ocultos se tapan los euros y se quedan los porcentajes. Se puede ocultar y mover en *Personalizar Inicio*.
- **Hecha cuando:** las pruebas de `core` cubren los cuadres (valor, invertido y precio medio antes y después, con y sin el precio medio del bróker), el punto de partida por ETF, las cuentas solo para invertir (categorías, compras y detección de planes) y la cuenta de cómo va la bolsa con un ejemplo hecho a mano; las de la app, la migración a la versión 6, que los cuadres y el uso de la cuenta llegan de un móvil a otro, y las pantallas de cuadrar, de la cuenta y de las dos tarjetas.

### Versión 3 · Cada pantalla a tu gusto y las cifras del banco al céntimo

Pedida por el dueño el 9 de octubre: que toda la app se pueda personalizar («qué mostrar en cada pantalla») y que los ingresos, los gastos y las inversiones que llegan del banco sean los de verdad. La base de datos pasa a la versión 7 (tablas `movement_notes` y `shared_settings`, y columnas `movements.bank_code` y `movements.mcc`): los dos móviles tienen que actualizar para volver a pasarse cambios. La tabla `movement_notes` queda preparada para las notas y etiquetas de los movimientos, que llegarán en otra tanda.

- **Cada pantalla a tu gusto:** igual que Inicio, Movimientos, el análisis del mes, Cartera, la pantalla de un ETF y la de una cuenta están hechas de secciones que cada persona muestra, oculta y ordena en su móvil; se guarda en sus preferencias (una clave por pantalla: `inicio_tarjetas` para Inicio, `pantalla_<id>` para las demás) y no viaja al otro. La disposición (`core/.../pantallas/Disposicion.kt`) se guarda como los ids en orden separados por comas, con un guion delante de los ocultos; al leerla se salta un id que ya no existe, cuenta la primera vez uno repetido, ignora el guion de una sección que no se puede ocultar y mete una sección nueva visible detrás de la que la precede de fábrica. Lo que hace falta para no perderse (título, volver, selector de vista y de mes, los avisos de la conexión de una cuenta, los botones de un ETF) no es una sección. Se mueven pero no se ocultan, y lo dicen con un candado: lo pendiente de Cartera (Inicio manda allí a resolverlo) y la lista de Movimientos. La pantalla de un ETF y la de una cuenta tienen una sola disposición para todos los ETF y todas las cuentas. Lo oculto no deja hueco y, si es caro, no se calcula (los 12 meses de ingresos y gastos, el análisis del mes, el detalle y los últimos movimientos de una cuenta). En Cartera, si la vista no tiene nada que enseñar (sin ETF, la conjunta o sin participaciones), lo que dice qué hacer va donde estaría la primera de sus secciones a la vista. Se personaliza desde un acceso discreto al final de cada pantalla, con el editor común (interruptor, subir, bajar y «Volver a lo de fábrica»), o en *Ajustes* → *Apariencia* → *Qué se ve en cada pantalla*, que lista todas las pantallas con cómo están y abre el editor de cada una. Ahí también se elige con qué pestaña se abre la app (Inicio, Movimientos o Cartera; Inicio si no se elige); el botón atrás del móvil vuelve a esa pestaña desde las demás.
- **Lo que dice el banco:** el tipo de comercio (MCC) y el tipo de operación de cada movimiento, si el banco los da, se guardan y sirven para categorizar (ver *Movimientos de los bancos* y *Categorías*, reglas 3, 3 bis y 5). En el detalle de un movimiento sale una fila «Según el banco», y un movimiento sin concepto se nombra por lo que dice el banco («Pago con tarjeta · Gasolineras»).
- **Devoluciones:** lo que devuelve un gasto resta de ese gasto en vez de contar como ingreso (ver *Categorías*, regla 3 bis, y *Totales*).
- **Saldo que cuadra:** si el saldo del banco y los movimientos guardados dejan de cuadrar, la pantalla de la cuenta lo dice con la diferencia y entre qué días (ver *Saldo que cuadra*).
- **Leer ahora** en la pantalla de una cuenta lee solo esa cuenta.
- **Emparejar por Bluetooth** (arreglos 1.0.115 y 1.0.117): Nearby tenía en el manifiesto los permisos del estado de la wifi limitados a Android 12 y no empezaba en Android 13 o posterior; y la app exigía en Android 17 el permiso de red local, que algunos móviles no conceden, y volvía a pedir permisos ya dados. Ahora la conexión es por Bluetooth sin tocar la wifi (`NON_DISRUPTIVE`), solo se exigen los permisos del Bluetooth que el móvil puede conceder (la red local es opcional: solo la usa la wifi de casa) y, si Nearby no empieza, la pantalla dice por qué, con su código y un botón al ajuste que lo arregla.

### Versión 3 · Segunda tanda: cifras reales, cuenta conjunta en bruto y lo que faltaba

Pedida por el dueño el 9 de octubre: «nada de deber a nadie», «la cartera conjunta es conjunta, nada de aportaciones de un lado o de otro», «no quiero que quites ninguna operación… quiero todos los datos en bruto de todas las cuentas» y, al ver un patrimonio distinto en cada móvil, «tienes que eliminar lo de la estimación y hacer los datos 100 % reales en ambas cuentas». La base de datos sigue en la versión 7.

- **Las vistas, solo grupos de cuentas:** persona 1 = su Trade Republic, persona 2 = la suya, conjunta = Ibercaja, total = todo. Nada se reparte ni se compara entre los dos.
- **Cuenta conjunta en bruto:** fuera las aportaciones de cada uno, lo sin identificar, el equilibrio y el reparto acordado; la tarjeta y la pantalla enseñan lo que entra, sale y queda, por categoría y con todos sus movimientos (ver *Cuenta conjunta*).
- **Vuestro patrimonio:** pantalla interior de Inicio (ver *Patrimonio*).
- **Sin estimaciones y mismas cifras en los dos móviles:** desaparecen el interruptor «Con estimaciones», el aviso de cifras estimadas y la marca «≈» de todas las pantallas y de los widgets; la cartera cuenta siempre la partida, los cuadres, las compras de los planes (al cierre de Xetra de su día de ejecución) y lo invertido que aún no tiene ETF. La valoración solo depende de las tablas que viajan y del día de hoy en Madrid; Inicio y Cartera vuelven a valorar al cambiar el día y al volver a la app. Un ETF cuenta a coste mientras el móvil no tenga ningún cierre suyo: los cierres que baja un móvil llegan al otro con el siguiente paso de cambios. Al actualizar, si hay compras guardadas, se vuelven a deducir una vez con las reglas nuevas (`Reparaciones`). Una prueba de dos móviles que se sincronizan comprueba que, tras sincronizar y recalcular, las tablas y las cifras de Inicio de las cuatro vistas son iguales al céntimo.
- **Notas y etiquetas, recibos y suscripciones, avisos inteligentes:** ver sus apartados en *Modelo de datos y reglas*.
- **Emparejar estando juntos, por Bluetooth:** cada móvil se anuncia y busca a la vez (P2P_POINT_TO_POINT, conexión no disruptiva: no toca la wifi) durante minuto y medio, así que da igual cuál toque antes. Pide la conexión el de nombre aleatorio menor; el otro la pide a los 6 s si el primero no lo ha visto. Una petición que falla o una conexión que no termina en 20 s se reintentan solas, con esperas de 2 a 8 s y algo de azar, mientras el otro siga a la vista. Si Nearby anuncia dos veces la misma conexión, no se rechaza. El papel en el protocolo sale de los nombres. La pantalla no se apaga mientras se busca. La ubicación se declara y se pide en todas las versiones de Android (sin ella Nearby falla con 8034) y, con la aproximada, no se exige la precisa. Si no sale, la pantalla dice en palabras qué pasa y qué hacer, el código de Nearby y el botón del ajuste que lo arregla (activar el Bluetooth, la ubicación, los permisos de la app, Play Store), con «Volver a probar»: no se ha visto al otro, se ve pero no conecta, Bluetooth apagado o sin responder (8007), permisos (8029–8039), ubicación (8025), otra app usando Nearby (8050) y servicios de Google Play (1, 2, 3, 9, 17, 18). Las pruebas con un Nearby simulado cubren que un móvil empiece antes, que solo uno vea al otro, peticiones que fallan, los dos pidiendo a la vez y conexiones a medias.
- **Widgets de la pantalla de inicio** (módulo `escritorio`, con `RemoteViews` y `AppWidgetProvider`, solo en la pantalla de inicio del móvil):
  - *Este mes*: lo gastado en el mes de la vista (`Totales.delMes`) frente a lo gastado el mes pasado a estas alturas (del día 1 al mismo día, o al último si el mes pasado era más corto), con «N % más / menos que en <mes>» y una barra; a lo ancho, también ingresos y ahorro.
  - *Cuentas*: el saldo de cada cuenta de la vista tal como lo da el banco, su suma y de cuándo son.
  - *Cartera*: el valor de la cartera de la vista, lo que ha hecho en la última sesión (con su fecha) y la línea del último mes; con la vista conjunta, que no tiene cartera, enseña la total y lo dice.
  - Siguen la vista elegida en la app; el ojo de Inicio tapa los importes y deja los tantos por ciento. Con bloqueo de huella solo enseñan cifras con la app delante y desbloqueada o hasta 5 minutos después de salir de ella; si no, ningún número y «Toca para ver las cifras». Tocar abre la app con su bloqueo, en su pestaña («Cuentas», en la cuenta tocada). Se ponen al día con cada cambio en Room de lo que enseñan y pasada la medianoche de Madrid; nunca salen a internet ni usan `updatePeriodMillis`.

### Versión 3 · Tercera tanda: cada gasto en su categoría y cada inversión en su ETF

Pedida por el dueño el 11 de octubre: «absolutamente todo tiene que estar en su gasto correspondiente… que todos los gastos se asocien automáticamente con el concepto que tienen y las inversiones lo mismo», «que los bizum no cuenten como ingresos, sino como devoluciones» y que las cifras de «Este mes» lleven a sus movimientos. La base de datos sigue en la versión 7.

- **Todo el texto del banco:** la lectura junta en la descripción el concepto, la nota y, si no hay ninguno, la operación del banco cuando nombra algo más que el tipo; sin nombre ni texto, la contraparte es el IBAN de la otra parte. El identificador de un movimiento no cambia (ver *Movimientos de los bancos*). Los ya guardados cogen la descripción nueva al releerse.
- **Muchas más palabras clave** (unas 670), palabras enteras donde hace falta, la más concreta gana, las de ingresos solo para lo que entra (ver *Categorías*). Al actualizar se recategoriza todo una vez, sin tocar lo puesto a mano (`Reparaciones`).
- **La app aprende de lo que hacéis a mano** (ver *Categorías*). En *Palabras clave* salen primero las vuestras, resaltadas, y de las de fábrica unas pocas por categoría y el resto al pedirlo.
- **Un Bizum que entra es una devolución**, no un ingreso (ver *Categorías*, regla 3 ter, y *Totales*). Desde el 13 de octubre de 2026, todo Bizum va a Bizum y lo recibido que sobra resta de los gastos del mes en total.
- **Sin «Sin concepto» si el banco da algo** (ver *Categorías*, el comercio y el concepto).
- **Cada inversión a su ETF, sin CSV:** por el concepto, por el plan o con un toque (ver *Compras automáticas de ETF*, puntos 3, 3 bis y 4). Lo pendiente de *Cartera* («ETF por dar de alta», planes y compras sin ETF) se resuelve con un toque y una propuesta. Al actualizar se vuelven a deducir una vez las compras y los planes, sin tocar lo asignado a mano.
- **Cada cifra del mes se toca:** en «Este mes» de Inicio, Ingresos, Gastos, Ahorro e Invertido son botones (con un chevron) que llevan a Movimientos, al mismo mes y vista, con lo que compone esa cifra; con atrás (o «‹ Inicio») se vuelve a Inicio. Lo mismo hacen las cifras del resumen del análisis del mes. Las pantallas siguen *De dónde sale cada cifra*.
- **El ahorro, dicho claro:** la baldosa del ahorro dice «Queda el X % de lo que entra» o «Sale más de lo que entra»; con inversión en el mes, la tarjeta aclara que lo invertido no es un gasto ni baja el ahorro y, si es más de lo ahorrado, que sale del saldo de las cuentas.
- **Destacados que no se repiten y llevan a sus movimientos** (ver *Destacados*).

### Versión 3 · Cuarta tanda: todas las categorías

Pedida por el dueño el 11 de octubre: «Añade todas las categorías existentes… mascota, ocio… Todo. No quiero tener que añadir ningún gasto a ninguna categoría a mano, se tiene que autoasignar siempre, lo único que quiero poder hacer es cambiar de categoría un gasto si está en una errónea.» **La base de datos pasa a la versión 8** (sin cambios en las tablas): los dos móviles tienen que actualizar para volver a pasarse cambios, por Nearby o por la wifi de casa. Una copia de la versión 7 se restaura igual.

- **32 categorías** en vez de 18 (ver *Categorías*): ocio, viajes, coche, vivienda, luz, agua y gas, ropa y calzado, cuidado personal, deporte, educación, mascotas, regalos y donaciones, comisiones del banco, ayudas y prestaciones y ventas; «Hogar y suministros» pasa a ser Hogar e «Intereses» pasa a ser «Intereses y dividendos». Los ids de siempre no cambian.
- **Todo se clasifica solo:** unas 1.590 palabras de fábrica, cada tipo de comercio a su categoría y un pago con tarjeta en un comercio desconocido a compras (regla 5 bis). Lo que la persona hace es solo cambiar la categoría de un movimiento si está mal; la app aprende de ello como hasta ahora.
- **Al actualizar** se recategoriza todo una vez (`Reparaciones`, marca `todas_las_categorias_v1`), sin tocar lo puesto a mano. Si la app se cierra antes de terminar ese recálculo, el siguiente arranque lo repite. Las palabras de fábrica que cambiaron de categoría se retiran, las vuestras siguen en su categoría y los presupuestos no cambian.
- **El selector de categoría** del detalle y de una regla va por grupos, con desplazamiento, y para una entrada de dinero enseña primero los ingresos. Los filtros del buscador también van por grupos. Cada categoría tiene su icono y su color en claro y en oscuro.
- **El donut** del análisis junta las categorías pequeñas en «Resto», con su propio icono.
- **«Por revisar»** queda solo para lo realmente desconocido, en una fila discreta.
- **Revisión de la app:** una cuenta que nunca se leyó entera vuelve a pedir 90 días; con versiones distintas de la base de datos los dos móviles dicen el motivo; los recálculos de categorías van de uno en uno; restaurar una copia que falla lo dice en vez de quedarse trabajando.

### Versión 3 · Quinta tanda: Trade Republic con su comercio, calendario, colchón y gasto del día a día

Pedida por el dueño el 11 de octubre, tras la investigación de mejoras (eligió previsión y calendario, fondo de emergencia y gasto del día a día; y que el concepto de Trade Republic llegue solo, sin CSV). La base de datos sigue en la versión 8.

- **Trade Republic con su comercio** leyendo sus notificaciones en el móvil (ver *Notificaciones de Trade Republic*).
- **Calendario** de cobros y pagos a 60 días con el saldo previsto de cada día y la próxima nómina (ver *Calendario*); el aviso de saldo en negativo mira hasta la nómina.
- **Vuestro colchón** y **Gasto del día a día** (ver sus apartados).
- **Presupuestos de Hogar** pasan a luz, agua y gas (ver *Presupuestos*).

### Versión 3 · Estabilidad: el detalle que se cerraba y el registro de cierres

- **Expresiones regulares que entienda Android.** En el móvil, `java.util.regex` es ICU, no el motor de la JVM de las pruebas: una marca como `(?U)` pasa todas las pruebas y cierra la app. `Etiquetas` la usaba y por eso abrir el detalle de cualquier movimiento cerraba la app (v1.0.127). Regla: sin marcas fuera de `i d m s u w x` ni clases `\p{java…}`; para los espacios de Unicode, `[\s\p{Z}\u0085]`. `PatronesEnAndroidTest` revisa todas las de core.
- **Mayúsculas sin descuadrar.** Para buscar algo en mayúsculas y usar sus posiciones en el texto original, se pasa letra a letra (`uppercaseChar`), nunca con `uppercase()`: «ß» se convierte en «SS» y las posiciones dejan de casar.
- **El detalle de un movimiento no se cierra por una línea de explicación.** El porqué del ETF de una compra se calcula aparte; si falla, no se dice.
- **Último cierre inesperado.** Un manejador de errores sin recoger, encadenado con el del sistema, guarda solo el último informe en `noBackupFilesDir/cierres/`: versión de la app y de Android, hora de Madrid, hilo y traza con solo clases y métodos, sin textos ni importes de los movimientos. Al volver a abrir la app sale una vez un aviso discreto para copiar el informe, y en Ajustes, al final, la fila «Último cierre inesperado» con «Copiar» y «Borrar». Un fallo de algo que la app hacía por detrás (su ámbito de corrutinas) no la cierra, pero también deja su informe, el último, con el mismo formato: se ve debajo, en la fila «Último fallo en segundo plano», sin aviso al abrir. Nada sale del móvil. La versión publicada no cambia los nombres de clases y métodos (`-dontobfuscate`).
- **Recorrido de humo.** `EstabilidadTest` recorre todas las pantallas con la app vacía, con los datos de las capturas y con un juego al límite. Ninguna puede cerrar la app. Es casi la mitad del tiempo de las pruebas: solo corre con `ESTABILIDAD=1`; CI la pasa en un paso aparte en los PR que cambian lo que pintan las pantallas: el código de la app o de core, las versiones o la configuración de Gradle, o la propia prueba (`.github/scripts/cambia_la_app.sh`; `herramientas/ci-local.sh`, igual). En main solo si lo fusionado no es justo lo que probó el PR (entonces se prueba todo otra vez).
- **El nombre de una cuenta no es un código.** Si el banco manda como nombre un código del tipo de cuenta («checking_account», como Trade Republic), se enseña el nombre del banco (`NombreCuenta`).

### Versión 3 · Rediseño «Pino y salvia»

Pedido por el dueño: «el mejor diseño gráfico de la app que se haya visto». La guía es `docs/DISENO.md` y manda sobre el aspecto de cualquier pantalla; las cifras y las reglas no cambian. La base de datos sigue en la versión 8.

- **Sistema:** un solo color de marca (el verde pino del icono) sobre un lienzo de salvia muy clara, o un verde casi negro en oscuro; tarjetas con borde fino y sin sombras; el color solo dice algo (ganar, perder, pedir atención), siempre con signo, flecha o palabra; contraste AA en los dos temas. Inter Display para las cifras grandes y los títulos de pantalla e Inter para todo lo demás, siempre con cifras de ancho fijo (archivos OFL en la APK, con su licencia; antes eran Fraunces e Instrument Sans). Las cifras grandes llevan los céntimos más pequeños y se encogen para caber. 77 iconos propios con el mismo trazo; icono de la app adaptativo con monocromo; pantalla de arranque del sistema en verde pino.
- **Estructura:** cabecera y barra de pestañas propias, fundido al cambiar de pestaña, pantallas interiores que entran desde la derecha, bloqueo a pantalla completa con los dos aros que se juntan, fundido entre bloqueo, primer arranque y app.
- **Pantallas:** Inicio con el patrimonio al aire; Movimientos con filas comunes de 64 dp, cabeceras de día («Hoy · …») y el detalle en una hoja; Cartera con la cifra en portada, la marca de cada ETF y lo pendiente que se resuelve con un toque; las pantallas interiores de Inicio con una sola cifra protagonista y los avisos en ámbar con icono (`BandaAviso`); el calendario con baldosas por día y el cero marcado; Ajustes con interruptores de la marca, emparejar con los aros que se acercan con cada paso y el código en baldosas; los widgets con los tokens de la paleta.
- **Accesibilidad:** 48 dp para todo lo que se toca, letra grande comprobada al 130 %, papeles y estados anunciados, las animaciones respetan «quitar animaciones». Mientras algo carga se ve el esqueleto de lo que va a llegar.

### Versión 3 · Lo elegido tras la revisión de octubre

Elegido por el dueño el 16 de octubre de 2026, de las propuestas de la revisión.

- **Aportaciones en la gráfica.** La línea de evolución de la cartera (Inicio en modo Cartera y en cada persona, y «Aportado y valor») marca con un punto pequeño, del color de la línea, los días con compras de ETF de las personas de la vista. Cuentan todas las compras deducidas (de planes, sueltas y sin ETF); el CSV corrige las participaciones de esas mismas compras y no añade otras. Las de un día sin foto se marcan en el punto siguiente (`Aportaciones.porPunto`). Al elegir un día con compra se dice «Aportado: X». La descripción del gráfico dice cuántos días hubo aportaciones y cuánto sumaron. El patrimonio no se marca: comprar ETF mueve dinero de la cuenta a la cartera y no lo hace crecer.
- **Periodo recordado.** Cada gráfica con periodo (Inicio, Cartera, ETF, patrimonio, Cómo va la bolsa, proyección y cuenta conjunta) recuerda en este móvil el último elegido (`Preferencias.periodo`, una clave por gráfica). No viaja al otro móvil. Si lo guardado ya no es una opción, vale el de fábrica.
- **Historial de lecturas.** En *Ajustes* → *Cuentas* → *Historial de lecturas* se ven las lecturas de los bancos de este móvil en los últimos 90 días: cada cuenta con su última lectura y sus fallos y, día a día, las lecturas con problemas (cuántas cuentas se leyeron y, por cuenta, el motivo en palabras de la app) y las que fueron bien, juntas. Sale de `sync_runs`, que no viaja: cada móvil ve las suyas. Las notas de una lectura llevan un aviso por línea («cuenta: motivo») y nunca claves, tokens ni sesiones. Cada lectura de los bancos borra de `sync_runs` lo de más de un año, salvo la última fila buena y la última fallida de cada tipo.
- **El € nunca solo y fechas iguales.** Ver *Números* en `docs/DISENO.md`: espacio que no se parte antes de €, % y «mil €», y fechas como «18 feb 2026» en toda la app (dd/mm/aaaa solo al escribirlas).

### Versión 3 · Traspasos por la cuenta de destino

Pedido por el dueño el 16 de octubre de 2026: «si es un movimiento de transferencia a una de las cuentas que está en la app no debe contabilizarse el movimiento como ingreso ni gasto […] los 400 van a una cuenta externa a las que tenemos, ese sí que tendría que contar como gasto […] tiene que ser todo automático». Ibercaja llama «Transferencia Interna» tanto a lo que manda a Trade Republic como a la hipoteca, así que el nombre no sirve: decide la cuenta de destino que da el banco (regla 2 de *Categorías*, `movements.counterparty_account`, base de datos versión 9). La regla anterior, que solo emparejaba una transferencia interna con una cuenta del mismo banco, se quita.

### Versión 3 · Revisión de octubre

Pedido por el dueño el 16 de octubre de 2026: revisar todo y arreglar lo que falle, sin funciones nuevas sin preguntar.

- **Gráficos:** al arrastrar, solo se cambia de día al pasar a otro y nunca se suelta el elegido (tocarlo otra vez, sí): antes la cifra de arriba saltaba entre el día y el último y se veía borrosa. Lo de encima del gráfico no encoge mientras se arrastra, y lo que va más arriba (el calendario) cambia al soltar. La cifra de la cabecera de una cuenta no funde mientras se arrastra.
- **Estabilidad:** una notificación que Android no sabe leer se ignora; un id de persona desconocido no cierra la app. Antes de guardar movimientos del banco o del otro móvil se apunta que hay que recategorizar; si Android cierra la app antes de terminar, el siguiente arranque lo hace. Las peticiones de recálculo seguidas (las cuentas de una lectura, varias notificaciones) se juntan en una sola pasada: las de los 300 ms siguientes y las que llegan durante otra, que van en la siguiente; ninguna se pierde. Y nunca espera más de una pasada de las notificaciones: si hay una por empezar, ve también lo nuevo; si hay una en marcha, va otra detrás.
- **Cifras:** el análisis, los presupuestos y los destacados cuentan lo devuelto, el Bizum recibido y las entradas puestas a mano en una categoría de gasto igual que *Totales*; una prueba (`CoherenciaCifrasTest`) comprueba que todas las pantallas dan lo mismo.

### Versión 3 · Letra profesional y repaso de todas las pantallas

Pedido por el dueño: «la font me parece horrible, tiene que ser más profesional, revisa todo el diseño y crea la mejor app, intuitiva, moderna y bonita». Se queda «Pino y salvia»; cambia la letra y se pule cada pantalla. No se quita ninguna función ni dato y no cambia cómo se cuenta nada. La base de datos sigue en la versión 8.

- **Letra:** Inter (texto) e Inter Display (cifras grandes y títulos, solo en seminegrita), generadas con `herramientas/diseno/fuentes.py` desde google/fonts. Cifras de ancho fijo solo en los números (la puntuación conserva su ancho) y el guion delante de una cifra se dibuja como signo menos; el texto de los importes no cambia. En los widgets, que usan la letra del sistema, el guion delante de una cifra se pinta como «−» (U+2212).
- **Nombre de un movimiento en pantalla.** Las listas, el detalle, «Por revisar», los comercios del análisis, los recibos, la pantalla de una cuenta y la de la cuenta conjunta enseñan el concepto del banco legible (`NombreVisible`): sin mayúsculas sostenidas, sin lo que el banco pone delante de una compra o un recibo («COMPRA TARJ.», «PAGO MOVIL EN», «PAYPAL *», «RECIBO»…), sin números de tarjeta ni referencias de 3 cifras o más, y sin la forma de la sociedad del final. No se quita la ciudad, no se corta el nombre y se deja delante la operación que no es una compra (Bizum, transferencia, traspaso, nómina). Un texto que ya trae minúsculas o una sigla de 4 caracteres o menos se enseña tal cual. Solo cambia lo que se ve: la categorización, las reglas, el buscador y la exportación usan el texto del banco, y el detalle lo enseña entero en «Texto del banco».
- **Detalle de un movimiento:** la categoría va arriba, justo bajo el importe, y la fila entera se toca para cambiarla; «Crear una regla» y «Volver a automática» van justo debajo. Las filas dicen primero la categoría y luego la cuenta.
- **Tarjetas de Inicio:** título sin icono, con su subtítulo si hace falta; a la derecha, un chevron si la tarjeta entera abre su pantalla, o un botón de texto si hace otra cosa («Gestionar», «Ver todos», «Ver movimientos»), que acaba en el borde del contenido. En «Próximos cargos», lo más bajo hasta la nómina va antes del saldo previsto a fin de mes, y el calendario y los recibos se abren desde dos baldosas al pie. La tarjeta «Cuenta conjunta» dice lo que queda en el año como una fila con signo («Queda en 2026  −2.796,19 €»), junto al saldo de hoy, sin nada de reparto entre las personas.
- **Cartera:** cuadrar va en una tarjeta que se toca entera: «Participaciones por cuadrar» si hay compras desde el último dato real, o «Participaciones exactas» si no las hay. Cada compra deducida dice «al cierre del día» si el precio es el del mismo día, «(cierre del 18 feb 2026)» si es de otro, o «según el concepto»; debajo, por qué va a su ETF, en tinta secundaria, o en ámbar si aún no tiene ETF.
- **Ajustes:** arriba, bajo «Vosotros», la tarjeta de los dos (iniciales, nombres y de quién es este móvil), que lleva a Nombres. Mientras quede algún primer paso, «Primeros pasos» va justo debajo y dice cuál toca. Después, los grupos Vuestro dinero (Cuentas, Presupuestos), Datos (Sincronizar, Copias), Conexiones (Claves, Precios de los ETF, Notificaciones de Trade Republic) y Este móvil (Avisos, Apariencia). Cada fila dice cómo está eso ahora y pide atención, en ámbar con icono y palabras, si falta una clave, hay permisos por renovar, la última sincronización falló o se lleva más de un día sin sincronizar.
- **Sincronizar:** con los móviles emparejados empieza por cómo vais («Al día con X», «Sin sincronizar con X», «Emparejados con X»); sin emparejar, los tres pasos de emparejar y, mientras se empareja, la etapa (buscar, código, listo). Un fallo de Bluetooth da primero el ajuste que lo arregla y después «Volver a probar». Un botón apagado dice por qué (también «Ir al banco» al conectar uno y «Empezar» en el primer arranque).
- **Notificaciones de Trade Republic**, desactivadas, explican cómo se activan en tres pasos, cada uno con su botón.

### Versión 3 · Mejoras de octubre: movimientos y reglas

Con autonomía del dueño (octubre de 2026), para lo que Trade Republic e Ibercaja no dicen solos. La base de datos sigue en la versión 10: nada de esto cambia tablas.

- **Una notificación en espera, a mano.** En el detalle de un movimiento sin texto de la cuenta de Trade Republic de quien usa el móvil salen, si las hay, hasta tres notificaciones de este móvil que esperan su movimiento y son de su importe (o del importe más el euro de comisión, si son de una compra o una venta de valores), de 14 días antes a 14 después, primero las del importe exacto y la más cercana: «¿Es de esta notificación?». «Poner» la deja como si se hubieran emparejado solas: el concepto con su sello, que viaja al otro móvil, `notificaciones.mov:` con de dónde salió, y la notificación deja de esperar (`RepositorioNotificaciones.asignar`, `EmparejarNotificaciones.candidatas`). Sirve cuando el banco apunta el movimiento fuera de los días en que se empareja solo.
- **«Es un Bizum» de un toque.** «Por revisar» enseña también las salidas sin ningún concepto que la app dejó en otros gastos (sobre todo Trade Republic sin notificación: un Bizum enviado desde allí no deja ninguna), las cinco más recientes («Aquí van las 5 más recientes de 12»), cada una con «Es un Bizum», que la pone a mano en Bizum con un aviso que deja deshacerlo. Tocar la fila abre su detalle, para cualquier otra categoría o para poner una notificación. Cuentan en la fila de la lista del mes.
- **Reglas por la cuenta de destino.** Ver *Categorías*, regla 4, y *Aprender de lo puesto a mano*: lo que va a (o viene de) una cuenta que no está en la app se clasifica por esa cuenta antes que por cualquier palabra, y el detalle ofrece «Crear una regla con esta cuenta» en vez de con el comercio. Así los 400 € de la hipoteca van solos a vivienda y «Transferencia Interna → Vivienda» deja de hacer falta (no se borra sola: es vuestra).
- **Compras (supuesto).** «Por revisar» enseña, agrupados por comercio (`NombreComercio`), los pagos con tarjeta que están en compras solo por el paso 5 bis (`PorRevisar.esSupuesto`): solo los de comercios con dos pagos o más en los 90 días, o con uno de 50 € o más, y como mucho 8 comercios, los que más se repiten primero. Elegir su categoría crea la regla; «Es compras, dejarlo así» crea una palabra de compras y no vuelven a salir.
- **Cambiar una pata de un traspaso.** Lo puesto a mano no se empareja: si al cambiar la categoría de una pata la otra (o las otras, en un reparto) dejaría de ser un traspaso, antes se dice cuál y a qué categoría pasaría (con el mismo categorizador del recálculo) y se elige entre «Poner los dos en <categoría>» y «Solo este». Si la otra se empareja con otra cosa o no queda suelta, no se pregunta.
- **Sin regla con un Bizum.** El detalle de un Bizum no ofrece «Crear una regla con este comercio»: la otra parte es una persona y un Bizum va siempre a Bizum (regla 3 ter), así que la regla no serviría de nada.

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
| `plans` | Planes semanales de Trade Republic | `id`, `person`, `isin`, `amount`, `weekday` (1 lunes a 7 domingo; 0 si se ejecuta cada semana en un día distinto), `start`, `end`, `source` (manual o detectado). Un plan detectado lleva `end` si otro plan del mismo importe empieza después o si ha dejado de ejecutarse (ver *Planes parados*) |
| `purchases` | Compras de ETF deducidas de las salidas de inversión. La clave es (`person`, `movement_id`): el identificador de un movimiento solo es único dentro de su cuenta, y dos personas que invierten lo mismo el mismo día tienen movimientos con el mismo identificador | `movement_id`, `person`, `isin` (vacío si está sin asignar), `plan_id`, `date`, `amount`, `price`, `price_date`, `shares`, `assigned_by` (plan, manual) |
| `tr_trades` | Filas importadas del CSV de Trade Republic (opcional) | `transaction_id`, `person`, `date`, `category`, `type`, `isin`, `shares`, `price`, `amount`, `fee`, `tax`, `description`, `import_id` |
| `imports` | Cada CSV importado | `id`, `person`, `filename`, `rows`, `first_date`, `last_date`, `imported_at` |
| `holdings` | Participaciones de partida por persona y ETF | `person`, `isin`, `shares`, `avg_price`, `as_of`, `source` (csv o manual) |
| `share_checks` | Cuadres con Trade Republic: las participaciones de verdad de una persona en un ETF un día (desde la versión 6 de la base de datos) | `person`, `isin`, `date`, `shares`, `avg_price` (el precio medio de compra del bróker, opcional) |
| `accounts` | Cuentas enlazadas por Enable Banking. Desde la versión 4 de la base de datos, lo que elige una persona (el alias, el titular y, desde la versión 6, si es solo para invertir) lleva su propia hora y su propio móvil | `id`, `bank`, `name`, `iban_last4`, `currency`, `owner` (p1, p2, conjunta), `connected_by` (p1, p2), `alias`, `balance`, `balance_date`, `consent_until`, `status`, `last_sync`, `invest_only` (1 si es solo para invertir, 0 si también se paga con ella, vacío si nadie lo ha dicho), `ajustes_en` (hora del último cambio de `alias`, `owner` o `invest_only`; 0 si nadie los ha cambiado), `ajustes_origen` (móvil que lo hizo) |
| `movements` | Movimientos de las cuentas. Desde la versión 10 de la base de datos, la categoría que pone o quita una persona lleva su propia hora y su propio móvil | `account_id`, `id`, `date`, `amount` (con signo), `description`, `counterparty`, `source` (banco o csv), `category`, `category_source` (auto, regla, manual, traspaso), `pair_id`, `categoria_en` (hora del último cambio a mano de `category`, `category_source` o `pair_id`; 0 si nadie la ha tocado), `categoria_origen` (móvil que lo hizo) |
| `category_rules` | Palabras clave que asignan categoría | `id`, `keyword`, `category`, `priority` |
| `budgets` | Presupuestos mensuales de gasto (desde la versión 2 de la base de datos) | `id` (vista, categoría y mes de inicio), `scope` (p1, p2, conjunta, total), `category` (una categoría de gasto, o `todos` para el gasto total), `amount_cents`, `desde` (`YYYY-MM`) |
| `goals` | Objetivos de ahorro (desde la versión 5 de la base de datos) | `id` (aleatorio), `name`, `target_cents`, `deadline` (`YYYY-MM-DD`, opcional), `scope` (p1, p2, conjunta, total), `counts` (todo, cuentas, cartera, cuenta), `account_id` (solo si cuenta una cuenta), `icon` (meta, casa, colchon, viaje, coche, estudios), `created_at` |
| `pair_settings` | Lo que la pareja acuerda sobre la cuenta conjunta (desde la versión 5 de la base de datos) | `id` (`reparto`, `palabra:<palabra>` o `asignacion:<cuenta y movimiento>`), `value` (el porcentaje de la persona 1; `p1` o `p2`; `p1`, `p2` o `no`) |
| `snapshots` | Foto diaria del patrimonio. Viaja entre móviles desde la versión 5 de la base de datos | `date`, `portfolio_value`, `invested`, `p1_value`, `p2_value`, `cash`, `estimated` |
| `sync_runs` | Registro de cada tarea automática | `id`, `kind` (precios, bancos, bancos.cuenta, foto, avisos, sincronizar), `started_at`, `ok`, `note` |

Ninguna tabla guarda claves, contraseñas, el PIN de Trade Republic ni los identificadores de sesión de los bancos. Esos secretos van en el almacén cifrado de la fase 2: claves de Enable Banking de p1 y p2 (con su ID de aplicación), clave de EODHD y una entrada por sesión de banco (`session_id`, banco, quién la conectó y `valid_until`).

**Unión de las cuentas.** La fila de `accounts` lleva lo que viene del banco y lo que elige una persona, y se une en dos partes. El resto de la fila sigue la regla de siempre: gana el `updated_at` más reciente y, si empatan, el móvil de identificador menor. El `alias`, el `owner` y `invest_only` se toman de la versión con `ajustes_en` mayor (a igualdad, la del `ajustes_origen` menor); si ninguna de las dos tiene `ajustes_en`, siguen al resto de la fila. Cambiar el alias, el titular o para qué se usa la cuenta sella solo `ajustes_en` y `ajustes_origen`; leer el banco no los toca. Así una lectura del banco en un móvil no devuelve el alias anterior, ni un cambio de alias un saldo anterior. La fila viaja al otro móvil si cualquiera de sus dos cambios le puede faltar.

**Unión de los movimientos.** Desde la versión 10 de la base de datos, `movements` se une igual en dos partes: lo del banco (y el concepto que pone una notificación) con `updated_at`, y `category`, `category_source` y `pair_id` con `categoria_en` y `categoria_origen`. Ese sello solo lo ponen una persona al poner una categoría a mano o al quitarla; la lectura del banco, el concepto de una notificación y el recálculo automático reescriben la fila sin tocarlo. Por eso lo puesto a mano gana siempre a lo automático del otro móvil aunque sea más viejo: si Ana pone «Viajes» y el móvil de Luis, antes de sincronizar, relee ese movimiento con un dato nuevo, los dos se quedan con el dato nuevo y con «Viajes». Entre dos cambios a mano gana el más reciente. Sin sello en ninguna de las dos versiones, la categoría sigue al resto de la fila. Al actualizar a la versión 10 (y al restaurar una copia anterior), lo puesto a mano se sella con la hora y el móvil de su fila. El movimiento que sustituye a otro al corregirlo el banco hereda la categoría puesta a mano con su sello.

### Compras automáticas de ETF

Trade Republic no deja leer las participaciones por ninguna API legal, pero cada compra saca dinero de la cuenta de efectivo y esa salida llega por Enable Banking. Para cada persona:

1. **Punto de partida.** Las participaciones de `holdings`: las que metéis a mano una vez (lo que teníais en la fecha del primer movimiento descargado) o las de un CSV. Si no hay, se parte de cero. `as_of` es la fecha de ese punto de partida. Para no teclearlas una a una, *Cartera* → *Gestión* → *Participaciones de partida* → *Importar los datos de partida* (o el botón de la cartera aún vacía) admite un archivo `.csv`, o su texto pegado, con una línea por dato (`ETF;ISIN;ticker;nombre;índice;TER` y `PARTIDA;persona;ISIN;participaciones;precio medio;fecha`, con `yo`, `p1` o `p2` como persona): pasa por la misma validación que los formularios y, si una línea no vale, no se importa nada.
2. **Compras.** Cada movimiento de la cuenta de efectivo de Trade Republic de esa persona con categoría inversión es una compra, si el día de la compra (punto 4) es posterior a `as_of`. Lo ejecutado hasta el día de la partida ya va en ella, aunque el banco lo apunte después. El `as_of` es el de la partida de la persona en el ETF de la compra; si no tiene partida en ese ETF, o la compra aún no tiene ETF, la más antigua de sus partidas, que es el día en que apuntó todo lo que tenía. Así dar de alta más tarde la partida de un ETF nuevo no quita las compras de los demás. Sin ninguna partida, cuentan todas.
3. **ETF de cada compra.** Si la persona lo asignó a mano, ese. Si no, el que dice el concepto o la contraparte de la salida (`ConceptoInversion`): un ISIN con formato y dígito de control válidos (aunque el ETF aún no esté dado de alta: la compra va a ese ISIN, a coste hasta que tenga cierres), o, si no trae ISIN, el ticker de Xetra de un ETF dado de alta como palabra suelta, o su nombre como palabras completas (si encajan varios, el más largo), o, al revés, el nombre que pone Trade Republic (un trozo del texto sin las palabras de la operación, de dos palabras o más: «Plan de inversión · Core S&P 500 USD (Acc)») con sus palabras, en el mismo orden, dentro del nombre de un ETF de la persona (con partida, compras o planes), si solo encaja en uno. Si dice varios ETF posibles, no vale. Se prevén los textos de Trade Republic en español, inglés y alemán («Savings plan execution», «Sparplan», «Ejecución del plan de ahorro», «Kauf», «Buy trade», «Compra»…). Lo que dice el concepto gana al plan: la salida sigue siendo la ejecución de ese plan (sin comisión), pero va al ETF del concepto. Si no, el plan activo de esa persona (`start` ≤ fecha ≤ `end`) con el mismo importe (con un margen de medio céntimo) cuyo día de la semana sea el de la fecha del movimiento o uno de los 3 días anteriores, porque los festivos y la contabilización desplazan la fecha; con festivos de Xetra de por medio, se cuenta en días de negociación: vale hasta el día de negociación siguiente al de la compra (el primero en que Xetra abre desde el día del plan). Así un plan de los viernes en Semana Santa de 2027 (Viernes Santo 26 de marzo y lunes 29) compra el martes 30 y el banco puede apuntarlo el martes o el miércoles 31, y uno de los jueves en Navidad de 2026 (24 y 25 de diciembre) compra el lunes 28 y se apunta el lunes o el martes. Si varios planes encajan con varios movimientos del mismo día, se reparten por orden de plan, uno a cada uno. A un plan de cualquier día (`weekday` 0) le toca como mucho una salida de su importe en cada semana, de lunes a domingo, si el plan estaba activo en esa fecha; con varios planes de cualquier día del mismo importe, las salidas de la semana se reparten por orden de plan, una a cada uno. El reparto es el mismo que usan las categorías y se hace con todas las salidas, también las anteriores a `as_of`: las salidas van por fecha e identificador y a cada una le toca el primer plan libre por fecha de inicio e identificador; cada ejecución (un plan en su día, o en su semana si es de cualquier día) se lleva una sola salida, y el plan tiene que estar activo el día de la ejecución, no el del apunte. Por eso una salida sin texto que es inversión por un plan tiene siempre la compra de ese plan. Quedan *sin asignar*, a coste, las inversiones sin ETF en su concepto a las que no les toca ningún plan con ETF: las marcadas a mano, las que lo dicen en su texto y, en una cuenta solo para invertir, cualquier salida sin texto que no sea de un plan ni un traspaso.
3 bis. **Planes detectados y propuestas.** Un plan detectado recibe su ETF solo, como si se lo hubieran elegido (vale para todas sus ejecuciones), cuando no hay duda: si sus ejecuciones dicen en su concepto el mismo ETF y está dado de alta (si no lo está, espera a que se dé de alta); si la persona solo tiene un ETF (con partida, cuadre, compras o planes) y ningún otro plan, salvo que un cuadre diga que ese ETF no creció con sus ejecuciones; o si tiene tantos planes como ETF, los que ya tienen ETF en ETF distintos, y de las formas de repartir los planes sin ETF entre los ETF que quedan solo una encaja con los cuadres (entre un dato real y el cuadre siguiente, lo que creció menos las compras con ETF tiene que ser lo que compraron esos planes al cierre de Xetra, con un 5 % de margen) y cada plan sin ETF tiene un cuadre que lo confirma. Dos repartos que solo intercambian los ETF de planes iguales (mismo importe y día, como dos planes de 30 € de los viernes que Trade Republic ejecuta a la vez) son el mismo: de ellos vale el primero, con los planes por inicio e id y los ETF por ISIN. Si no, la persona lo elige con un toque en *Cartera*: se propone el ETF más probable (el único de la persona, o el único suyo que no compra ningún plan) y, si no lo hay, sus ETF salen como chips. Una compra sin ETF lleva igual su propuesta: el único ETF de la persona, o el único cuyo cuadre siguiente tiene de más justo las participaciones que compraría. Las propuestas no se aplican hasta que alguien las acepta. Un ISIN que dicen los conceptos y no está dado de alta sale arriba en *Cartera* («ETF por dar de alta»), con el nombre que dice el concepto, sus compras y los planes que lo esperan; al darlo de alta, con el ISIN y ese nombre ya escritos y el ticker que escribe la persona, sus planes reciben el ETF solos. Todo sale de las tablas que viajan, así que los dos móviles llegan a lo mismo. Cada compra dice por qué va a su ETF: «Por el ISIN del concepto», «Por el ticker del concepto», «Por el nombre del ETF en el concepto», «Por el plan de los lunes de 25 €», «Elegido a mano».
4. **Día y precio de compra.** El día de la compra es el de la ejecución del plan (su día de la semana, entre la fecha del apunte y los 3 días anteriores o, con festivos de Xetra, el día de negociación anterior al apunte) o, si Xetra no abre ese día, el siguiente día en que abre, sin pasar de la fecha del apunte. Sin plan de día fijo (una compra suelta o un plan de cualquier día), la fecha del apunte. Es la fecha de la compra para todo: el precio, los cuadres y la rentabilidad. El precio es el cierre de Xetra de ese día; si no hay, el último anterior. Si no hay ninguno, la compra cuenta a coste y se recalcula cuando llega un precio. Si el concepto dice las participaciones y el precio y su producto es lo que salió de la cuenta (con o sin el euro de comisión, con un 2 % de margen), la compra lleva esas participaciones y ese precio, que son los de verdad; con solo las participaciones, el precio es lo comprado entre ellas, y con solo el precio, las participaciones son lo comprado entre él, si queda a menos del 20 % del cierre de Xetra.
5. **Participaciones.** Lo que compró entre el precio de compra, con 6 decimales (mitades hacia arriba). Las ejecuciones de los planes no llevan comisión. Una compra suelta (asignada a mano y que no es la ejecución de ningún plan) lleva 1 € de comisión de Trade Republic, que no compra participaciones: se divide el importe menos 1 €. Lo invertido es siempre todo el importe que salió de la cuenta. La ejecución de un plan que la app no conoce, cuando su concepto lo dice («savings plan», «Sparplan», «plan de ahorro»), tampoco lleva comisión.
6. **Valor e invertido.** Valor: las participaciones de cada persona en cada ETF por el precio actual, más lo que cuente a coste. Las participaciones son las de su último dato real (la partida o, si lo hay, el último cuadre con Trade Republic) más las de las compras posteriores a él. Invertido: participaciones de partida por su precio medio, más el importe de las compras. El precio actual de todos los ETF es el cierre de un mismo día (ver *Totales*).
7. **Siempre todo.** No hay cifras «estimadas» ni forma de quitar compras: todas las vistas cuentan siempre la partida, los cuadres, las compras y lo que aún no tiene ETF (a su importe). Lo que separa la app de Trade Republic es el precio: el bróker valora con el precio en directo de su mercado y compra por la mañana, y la app usa los cierres de Xetra. Cuadrar deja las participaciones exactas desde ese día.

Detección de planes: para cada importe hacen falta tres o más semanas seguidas (de lunes a domingo) con alguna salida candidata; la persona solo elige el ETF. Son candidatas las salidas sin texto de la cuenta de Trade Republic que no son traspaso ni tienen la categoría puesta a mano en otra cosa, y las inversiones a las que no les toca ningún plan y nadie ha asignado a mano, también las que van a su ETF por su concepto: si se repiten, son un plan, y se da de alta con ese ETF. Las ejecuciones de un plan que ya existe nunca son candidatas, tampoco las anteriores a `as_of`, que no tienen compra.

- **Cuántos planes.** Lo más repetido de las salidas por semana (con empate, lo menor) y como mucho 5, para que una semana con movimientos de más no haga proponer planes que no existen.
- **Día fijo.** Si al menos 3 de cada 4 salidas caen en días de la semana que se repiten semana tras semana, y esos días no son más que los planes por semana, se propone un plan por cada uno de esos días.
- **Cualquier día.** Si el día cambia de una semana a otra, se propone un plan de cualquier día (`weekday` 0).
- **Sin pisar planes que ya existen.** Un plan propuesto termina (`end`) la víspera del primer plan del mismo importe que empieza después de él (del mismo día de la semana o de cualquier día, si el propuesto es de día fijo), y solo se propone si antes de ese fin quedan tres semanas de la racha. Así no se lleva las compras de un plan dado de alta con una fecha de inicio posterior a sus primeras ejecuciones.
- **Planes ya dados de alta.** Un plan que aún no se ha llevado ninguna salida cuenta como ya propuesto si estaba activo al empezar la racha.
- **Planes parados.** Un plan sin fin que, desde su última ejecución con salida, lleva 3 ejecuciones seguidas sin la suya, todas ya leídas del banco (el último apunte posible de cada una es anterior al día de la última lectura de su cuenta de Trade Republic: una conexión caducada no para nada), está parado y su fin es esa última ejecución con salida (`PlanesParados`). Uno detectado se termina solo; uno dado de alta a mano sale en *Cartera* con la propuesta de terminarlo ese día. Con dos planes iguales (misma persona, importe y día) y salidas solo para uno, las salidas siguen yendo al primero por inicio e id, como siempre, y el parado es el otro; *Cartera* lo dice durante cinco semanas («sigue el de S&P 500») y, si se paró el otro, un toque lo cambia: termina el que seguía el mismo día y quita el fin al parado. Así la proyección deja de contar el plan parado y sus salidas no van a otro ETF.

Límites sin CSV: si el banco da el concepto de los movimientos de Trade Republic, cada inversión va sola a su ETF y con sus cifras (ver punto 3). Si no, Enable Banking no da el concepto de los movimientos de Trade Republic, así que una compra suelta de un ETF no se distingue de un pago con tarjeta del mismo importe. Con la cuenta también se paga (así vienen todas de fábrica), de modo que aparece como gasto hasta que la tocáis y la marcáis como inversión en un ETF; en una cuenta marcada como solo para invertir es una inversión sin asignar hasta que se le elige el ETF. Los dividendos no se reconocen solos: entran como ingresos y se pueden reclasificar igual. Una venta sí, si su concepto (el de la notificación de Trade Republic: «Venta de valores · <ISIN> <ETF>, 1,5 participaciones a 100 €») dice que es una venta y de qué ETF: cuenta como una compra en negativo del día del apunte, que resta esas participaciones y lo que entró de lo invertido (el precio medio pasa a ser lo invertido entre las participaciones que quedan, y la rentabilidad anual la cuenta como dinero que vuelve). Las participaciones y el precio son los del concepto si su producto es lo que entró con o sin el euro de comisión; si no los dice (o no cuadran), se estiman como en las compras: lo vendido (lo que entró más el euro de comisión) entre el cierre de Xetra de ese día o el último anterior, para que la cartera baje y el patrimonio no cuente el mismo dinero dos veces; sin ningún cierre aún no resta nada y se recalcula cuando llega uno. Una venta nunca resta más de lo que se conoce: como mucho, las participaciones de ese ETF hasta la víspera (la partida o el último cuadre, con las compras y ventas posteriores) más las compras y ventas de su mismo día (un cuadre del mismo día no cuenta: puede ser de después de vender). De una venta mayor solo resta lo conocido, con la parte de lo que entró que le toca; el resto sigue siendo dinero que vuelve de la cartera y se recoge al cuadrar. La de un valor del que no se conoce nada no resta nada: nunca quedan participaciones ni valor en negativo (`ComprasAutomaticas`, pedido el 23 de octubre de 2026). Una entrada que alguien puso a mano en otra categoría que no es inversión no es una venta. Las participaciones que llegan sin que salga dinero de la cuenta (un regalo del bróker, un redondeo) no se ven: se recogen al cuadrar.

### Cuadrar con Trade Republic

La app no ve a qué precio compró Trade Republic, solo cuánto dinero salió, y cuenta cada compra con el cierre de Xetra de su día. Un **cuadre** (`share_checks`) son las participaciones que una persona tiene de verdad en un ETF un día, copiadas del bróker.

- **Qué cambia.** Desde el día del cuadre, las participaciones de esa persona en ese ETF son las del cuadre más las de las compras de fecha posterior. Las compras de ese día o anteriores (por su día de compra) ya van dentro de lo que se contó, también las que aún no tenían precio.
- **Qué no cambia.** Lo invertido: es dinero que salió de la cuenta, no una estimación, así que sigue siendo la partida a su precio medio más el importe de todas las compras. La rentabilidad anual (TIR), que sale de esos mismos importes, tampoco.
- **Con el precio medio del bróker.** Si el cuadre trae el precio medio de compra que da Trade Republic, lo invertido hasta ese día pasa a ser participaciones por ese precio (redondeado a céntimos), y solo se suman las compras posteriores. Sirve cuando hubo compras o ventas que la app no vio.
- **Cuál manda.** El último cuadre hasta el día que se valora. Una partida de fecha posterior a un cuadre es un dato más reciente y el cuadre deja de contar. Cada persona y cada ETF tienen los suyos; juntando a las dos personas, un ETF solo está cuadrado si lo está el de las dos.
- **Con compras después.** Si hay compras posteriores al último dato real, la pestaña Cartera y la pantalla del ETF dicen desde cuándo cuentan con el precio de cierre de la bolsa de su día («Participaciones al día») y dejan cuadrar; solo piden cuadrar («Participaciones por cuadrar») si ese último dato tiene ya 4 semanas (28 días) o hay un posible split sin cuadrar: con un plan semanal siempre hay compras, y pedirlo cada semana era ruido. Si no hay compras, dicen desde cuándo son las de Trade Republic.
- **Lo que se escribe.** Participaciones de 0 en adelante, con seis decimales como mucho; cero vale (se vendió todo). El precio medio es opcional y solo vale con participaciones. El cuadre es siempre del día en que se hace; repetirlo ese día lo sustituye, y borrarlo es marcarlo.
- **El día de un plan.** Un cuadre o una partida de hoy ya cuentan las compras de hoy. Si hoy toca un plan de día fijo de esa persona (su día o, con festivo, el primero en que Xetra abre) y su compra aún no ha llegado (ni su movimiento ni, en el móvil de esa persona, la notificación de plan ejecutado de hoy), antes de guardar se pregunta «¿Trade Republic ya muestra la compra de hoy?»: si no, el cuadre o la partida se guardan con fecha de ayer y la compra se suma cuando llega (`CompraDeHoy`). Cerrar la pregunta no guarda nada.
- **Posible split.** Un cierre que se aparta más de un 30 % del anterior del mismo ETF es un posible split (`HistoricoPrecios.saltos`): Trade Republic habrá cambiado las participaciones y la app sigue con las de antes. Si es posterior al último dato real de alguien que tiene ese ETF, *Cartera* lo dice arriba y lleva a cuadrar. *Cómo va la bolsa* no cuenta ese día (el ETF no se mueve) y lo que cambia el precio de cada ETF se mide sin él.
- **La diferencia.** Lo de verdad menos lo que calculaba la app. Es mucha si pasa del 5 % de las participaciones que venían de compras deducidas desde el último dato real (o de una milésima de participación, si no había ninguna): calcular con el cierre del día no explica tanto, y puede faltar una compra o una venta.
- **Entre móviles.** Los cuadres viajan como las demás tablas.

### CSV de Trade Republic (opcional)

Sirve para tener cifras exactas. Trade Republic no publica el formato, pero se conoce por exportaciones reales que usan otros programas: CSV en UTF-8 con cabecera y 23 columnas en inglés (`datetime`, `date`, `category`, `type`, `name`, `symbol`, `shares`, `price`, `amount`, `fee`, `tax`, `description`, `transaction_id` y otras), punto como decimal y fechas ISO. Hay una variante con punto y coma, así que el lector detecta el separador y busca cada columna por su nombre. Cada fila se identifica por `transaction_id` y las repetidas se ignoran. Para cada persona y ETF, `shares` es la suma de compras menos ventas, `avg_price` es el coste de lo que queda, comisiones incluidas, dividido entre `shares`. Es compra cualquier fila con ISIN y participaciones que compra (`BUY`, y también los planes, redondeos y Saveback aunque vengan con otro tipo, como `SAVINGS_PLAN`), y venta la de `SELL`. Las operaciones se aplican por fecha y, dentro del mismo día, las compras antes que las ventas y después por `transaction_id` (`tr_trades` no guarda la hora), así que el resultado es el mismo se importe en uno o en varios archivos; una fila sin fecha, importe, categoría o tipo se ignora. `as_of` es la fecha de la última operación del CSV. Antes de guardar nada, la app enseña para cada ETF que menciona el CSV lo que tiene ese día y lo que tendrá («antes → después») y solo guarda si la persona lo confirma (`PropuestaCsv`): si el CSV empieza el día de la partida de ese ETF o antes (o no hay partida), es la nueva partida en `holdings` y las compras deducidas hasta esa fecha dejan de contar; si empieza después, no trae lo de antes, así que lo que había la víspera de su primera fila más lo que cambian sus filas es un cuadre (`share_checks`) del día de su última fila y la partida se queda; si la partida es posterior a la última fila, se queda como está. Un ETF que el CSV no menciona no se toca nunca. Sus filas de efectivo completan además el concepto y la contraparte de los movimientos de Trade Republic con la misma fecha e importe. Si algún día lo usáis, se confirma el formato con una muestra vuestra anonimizada.

### Movimientos de los bancos

- Solo se guardan movimientos contabilizados, nunca los pendientes. La app pide todos los estados y guarda solo `BOOK`: un pendiente no se guarda, no cuenta en ningún total ni saldo, no cambia la numeración de los movimientos iguales y, cuando se contabiliza, entra una sola vez.
- Si el banco los da, se guardan además el tipo de comercio de un pago con tarjeta (`merchant_category_code`, MCC de cuatro cifras de la ISO 18245; un número sin los ceros de delante se completa, `0000` no vale) en `movements.mcc`, y el tipo de operación (`bank_transaction_code`: `code`, `sub_code` y `description`) en `movements.bank_code` como `código/subcódigo: descripción`, sin lo que falte, con los espacios juntos, sin `/` ni `:` dentro de los códigos y con 120 caracteres como mucho. Se leen en cualquier forma (texto, número, objeto) y lo que no se entiende se ignora sin hacer fallar la lectura. No forman parte del identificador. Una lectura que no los trae no borra los que había, y cambiarlos no toca la categoría.
- También, si lo da, el IBAN de la otra cuenta (`creditor_account` si sale dinero, `debtor_account` si entra; solo un IBAN, en grupos de cuatro) en `movements.counterparty_account`, desde la versión 9 de la base de datos, haya concepto o no. No forma parte del identificador, una lectura que no lo trae no lo borra y decide los traspasos (regla 2 de *Categorías*). El detalle de un movimiento lo enseña como «Cuenta de destino» o «Cuenta de origen», con el nombre de la cuenta si es vuestra o «Fuera de la app». Al actualizar a la versión 9, cada móvil relee una vez sus cuentas enteras (90 días) para rellenarlo en lo ya guardado (`cuenta_otra_parte_v1`) y recategoriza.
- Importe con signo: positivo si entra dinero (`CRDT`), negativo si sale (`DBIT`).
- Fecha: la de contabilización; si falta, la de valor; si falta, la de la operación.
- Descripción: todo el texto útil del banco, en una línea y sin repetir. Primero el concepto (`remittance_information`), con las líneas juntas; las líneas repetidas cuentan una vez, una línea sin letras (una referencia) se quita si hay otras con texto, y de los conceptos SEPA con etiquetas solo queda el para qué (`SVWZ+`) y quién paga o cobra (`ABWA+`, `ABWE+`). Detrás, con « · », la nota del banco (`note`) si tiene letras y dice algo nuevo. Si no hay ninguno de los dos, la descripción de la operación (`bank_transaction_code.description`) si nombra algo más que el tipo de operación («RECIBO IBERDROLA CLIENTES» sí; «Card transaction», «Savings plan execution» o «TRANSFERENCIA EMITIDA» no). Contraparte: el nombre del acreedor si sale dinero y el del deudor si entra; sin nombre ni descripción, el IBAN de esa otra parte (`creditor_account`/`debtor_account`) en grupos de cuatro. Así lo que llega sin texto (Trade Republic) sigue sin texto.
- Identificador estable: el `entry_reference` del banco (Enable Banking lo garantiza inmutable para la misma cuenta y no recomienda usar `transaction_id` como referencia única) o, si no viene, un hash de fecha, importe, descripción, contraparte y número de repetición dentro de la descarga, para que dos cafés iguales el mismo día no se fusionen. `transaction_id` no se usa: puede cambiar entre lecturas. Los dos móviles calculan el mismo identificador para el mismo movimiento, así que la sincronización no duplica. El hash se calcula con el concepto unido como se hacía hasta la versión 3 (las líneas de `remittance_information` juntas con un espacio) y el nombre de la contraparte, nunca con la descripción y la contraparte de ahora: así los movimientos ya guardados no vuelven como nuevos, y cogen la descripción nueva cuando se releen.
- Cada lectura vuelve a pedir los últimos 10 días y sustituye lo que haya cambiado, porque los bancos corrigen movimientos recientes. Un cambio de categoría hecho a mano se conserva.
- Si el banco corrige la fecha o el texto de un movimiento sin `entry_reference`, su identificador de hash cambia y el corregido llega como nuevo. Por eso, tras una lectura completa, los movimientos de origen banco con identificador de hash de la ventana releída que el banco ya no devuelve se marcan como borrados. No se toca nada de los tres primeros días de la ventana, ni anterior a cinco días antes del movimiento más antiguo devuelto, ni nada si la respuesta llega vacía. El movimiento nuevo del mismo importe y texto a cinco días o menos (o del mismo día e importe con otro texto, si solo hay uno) hereda la categoría puesta a mano. Un movimiento dado de baja que el banco vuelve a devolver se recupera.
- Una lectura solo cuenta como hecha (`last_sync`) si llegó hasta la última página. Si se corta por el máximo de páginas o de peticiones, o falla a medias, lo que llegó se guarda, no se da de baja nada y la siguiente pasada vuelve a pedir la misma ventana, empezando por esa cuenta.

En Trade Republic, Enable Banking solo da fecha, importe y dirección de cada movimiento. Si se importa el CSV, completa el concepto y la contraparte (ver *CSV de Trade Republic*).


Una cuenta que nunca se ha leído entera (el historial de la conexión falló, se cortó o no le quedaron peticiones) pide en cada pasada los últimos 90 días, lo que da el banco pasada la primera hora tras autorizar, hasta que una lectura llega a la última página; desde entonces, los últimos 10 días o desde la última lectura. Trade Republic, por PSD2, no da ningún texto de sus movimientos (ni concepto, ni comercio, ni MCC, ni identificadores; ver securo-finance/securo#1049 y actualbudget/actual#8846): no es un fallo de la lectura ni depende de cuántas veces se lea. El texto solo puede llegar con el CSV de Trade Republic.

### Notificaciones de Trade Republic

Trade Republic no da por PSD2 ningún texto de sus movimientos. Para que su concepto llegue solo, sin CSV:

- **Qué se lee.** Con el permiso de acceso a las notificaciones que la persona da en los ajustes del móvil (*Ajustes* → *Conexiones* → *Notificaciones de Trade Republic*), un `NotificationListenerService` mira de qué app es cada notificación y solo lee las de Trade Republic (`de.traderepublic.app`) y Google Wallet (`com.google.android.apps.walletnfcrel`); de las demás no lee nada. De Google Wallet se ignoran las que nombran la tarjeta de otro banco y no la de Trade Republic. Sin la app configurada no hace nada. Nada sale a internet ni va al registro del sistema. Se lee todo el texto de la notificación, esté donde esté (título, texto largo o corto, líneas de bandeja, mensajes, subtexto y resumen). Al abrir la app, si el permiso está dado, se pide a Android que vuelva a enganchar el servicio (tras una actualización o un ahorro de batería puede quedarse sin recibir nada con el permiso puesto); al engancharse repasa las que siguen en la barra.
- **Qué se entiende.** Reglas ordenadas (`core/.../notificaciones/LectorNotificaciones.kt`), en español, inglés y alemán: primero lo que dice que no pasó (rechazado, cancelado…), que se ignora; después Saveback, redondeo, devolución, retirada, plan de inversión, venta, compra de valores, dividendo, intereses, pago, envío e ingreso. Importes con moneda, coma o punto decimal y signo. Lo que habla de dinero y no se entiende se guarda «sin entender», con su texto, para ajustar las reglas. Las reglas incluyen el pasado simple («Gastaste 21,78 € en …», «Pagaste», «Recibiste», «Enviaste», «Sacaste», «Te devolvieron»), que es como escribe Trade Republic en España. Antes de cada emparejado, las guardadas «sin entender» se vuelven a leer con las reglas de ahora: con un formato nuevo aprendido, las que ya habían llegado pasan a esperar su movimiento sin que la notificación vuelva a llegar.
- **Qué se guarda.** Solo en el móvil, cifrado con una clave del Keystore y fuera de copias, exportaciones y sincronización: hora, importe, moneda, comercio, ISIN, participaciones y precio si los dice, tipo y app; nunca el texto. Se borra al usarse o a los 60 días. Un mismo pago avisado por Trade Republic y Google Wallet cuenta una vez; una que ya juntó las dos apps no se junta con otra más. La misma notificación que Android vuelve a dar (misma clave y hora) no se guarda otra vez, ni el pago que la app actualiza (misma clave, tipo, importe y comercio a 10 minutos o menos, y el mismo texto: se guarda una huella, un resumen del texto que no deja sacarlo, nunca el texto). Dos pagos iguales seguidos que la app avisa con la misma clave (dos viajes de metro, dos cafés) son dos si su texto cambia. Los planes, compras, ventas y redondeos solo por clave y hora: Trade Republic avisa de cada plan ejecutado sustituyendo la notificación del anterior, y dos planes del mismo importe a la vez son dos movimientos (caso del 16 de octubre de 2026: dos planes de 30 €, uno se quedaba sin concepto). En «Plan de inversión ejecutado» el «de» es el del plan: «inversión» o «ahorro» nunca son el nombre del ETF.
- **A mano.** Si una no se empareja sola, el detalle del movimiento la ofrece (ver *Versión 3 · Mejoras de octubre: movimientos y reglas*).
- **Emparejar.** Antes de cada recategorización y tras llegar una notificación: cada notificación en euros, por orden de hora, se lleva el movimiento sin texto de la cuenta de Trade Republic de quien usa el móvil, del mismo importe exacto con el signo de su tipo, del día de la notificación (Madrid) a 5 días después. Si el aviso llegó de madrugada (antes de las 2:00 en Madrid), también del día anterior: un pago a las 23:59 avisado a las 00:00, o uno de pasada la medianoche que el banco apunta con su fecha en UTC, lleva la del día anterior. A otra hora no: el aviso de un café el martes por la mañana no se queda con el café igual del lunes, que también llega sin concepto. Con varios, el más cercano en fecha y, a igual distancia, el de después. Una compra de valores sin su importe exacto prueba con el euro de comisión. Una notificación va a un movimiento y un movimiento recibe una.
- **Qué se escribe.** La descripción del movimiento pasa a ser «Pago con tarjeta · MERCADONA», «Devolución · ZARA», «Plan de inversión · <ISIN> <ETF>…», etc., con su sello, y se recategoriza como cualquier concepto. El identificador no cambia y una lectura posterior no borra el concepto. En `shared_settings` queda `notificaciones.mov:<cuenta>|<movimiento>`: el detalle dice «Según la notificación de Trade Republic del 10 oct, 13:42» en los dos móviles, y si una lectura del otro móvil dejó el movimiento sin texto, cualquiera de los dos lo vuelve a poner.
- **En pantalla.** *Ajustes* → *Notificaciones de Trade Republic* (estado, botón al ajuste del sistema, qué hacer con «Ajuste restringido», las 10 últimas que esperan su movimiento, con el concepto que pondrán y su importe, y las no entendidas para copiar) y, en la cuenta de Trade Republic, cuántos movimientos siguen sin concepto y la propuesta de activarlo.
### Saldo de cada día de una cuenta

El banco solo da el saldo de ahora. El de los días anteriores se reconstruye hacia atrás con los movimientos guardados (`core/.../banco/SaldoReconstruido.kt`); no se guarda en ninguna tabla.

- El saldo de un día es el saldo guardado de la cuenta (`balance`, de fecha `balance_date`) menos todo lo que se movió después de ese día. El saldo de un día cuenta todos los movimientos de ese día. Solo cuentan los movimientos no borrados.
- Si el saldo no tiene fecha, o la trae posterior a hoy, vale como de hoy. Si es de un día anterior, los días siguientes suman lo que se movió después de su fecha. Los movimientos con fecha posterior a hoy no cuentan.
- La serie va de hoy menos 90 días hasta hoy, con un punto por día. Un día sin movimientos repite el saldo del día anterior.
- Si el movimiento más antiguo guardado de la cuenta es posterior al principio del periodo, la serie empieza ese día: de antes no hay datos y no se pinta un saldo plano que no se conoce.
- Sin ningún movimiento guardado solo se conoce el saldo de hoy y no hay gráfico; sin saldo, tampoco.
- Es una reconstrucción: los movimientos pendientes no se guardan, así que el saldo de un día puede diferir en lo que el banco tuviera retenido.
- El saldo grande de la pantalla es siempre el guardado, con su fecha.

### Saldo que cuadra

En cada lectura completa con saldo contable (`ITBD` o `CLBD`) se apunta el día del saldo, el saldo y lo que no explican los movimientos guardados: el saldo menos la suma de los movimientos vivos de la cuenta hasta ese día, contada al leer. Se guarda en `shared_settings`, una lista por cuenta y móvil (`bancos.saldos:<cuenta>@<móvil>`, desde la versión 10 de la base de datos; la de antes, `bancos.saldos:<cuenta>`, pasa a la del móvil que lee): así, si los dos leen antes de sincronizarse, una lista no pisa a la otra. Cuenta la unión de las listas: una lectura por día (la última, por la hora en que se hizo) de los últimos 90. Si todos los movimientos están, ese valor no cambia nunca. Un valor solo cuenta si se repite dos días seguidos de lecturas; la referencia es el más antiguo así y lo de ahora, el más reciente. Si son distintos, la pantalla de la cuenta avisa, en ámbar y debajo del gráfico, de la diferencia y de entre qué días: si es positiva falta un ingreso o sobra un gasto, y si es negativa, al revés. Con saldo disponible (con lo pendiente o el descubierto) no se comprueba.

**Lo que entra y sale de una cuenta en un mes** (`EntradasYSalidas`) es su extracto: cuenta todo lo que se mueve en ella, también los traspasos entre cuentas vuestras y lo que sale a invertir, que en *Totales* no son ingreso ni gasto. Así la diferencia es justo lo que ha cambiado el saldo de la cuenta en el mes.

### Categorías

Se aplican en este orden y gana la primera que encaja, comparando sin mayúsculas ni tildes sobre la descripción, la contraparte y la descripción de la operación que da el banco.

1. **Cambio manual vuestro.** Siempre gana y nunca se recalcula.
2. **Traspaso entre cuentas.** Una salida en una cuenta y una entrada en otra cuenta vuestra, del mismo importe (con un margen de medio céntimo) y a 3 días o menos sin contar sábados ni domingos: una transferencia que no es inmediata no se mueve en fin de semana, y la que sale un viernes puede llegar el martes (como mucho, 5 días naturales). Si hay varias candidatas gana la más cercana en días naturales. Las dos quedan enlazadas por `pair_id` y no cuentan como ingreso ni gasto en ninguna vista. Si la app empareja dos movimientos que no son un traspaso (un pago y un ingreso del mismo importe en esos días), basta con cambiar a mano la categoría de uno: lo manual no se empareja y el otro vuelve a su regla. Una salida que es inversión (regla 3) no se empareja: la ejecución de un plan no se pierde porque esos días entre el mismo importe en otra cuenta. Si el banco dice a qué cuenta va el dinero (o de cuál viene: `creditor_account` o `debtor_account`, guardado en `movements.counterparty_account`), solo se empareja con la cuenta de la app cuyo IBAN acaba igual; si no acaba como ninguna (y de todas se sabe cómo acaba), va fuera de la app y nunca es un traspaso: cuenta como gasto o ingreso, con la categoría de sus reglas. Así, los 400 € que Ibercaja manda cada mes a la cuenta de la hipoteca, que no está en la app, son un gasto aunque esos días entren 400 € en Trade Republic, y los 1.000 € a cada Trade Republic son traspasos, aunque Ibercaja llame a todo «Transferencia Interna» y haya una palabra clave que lleve ese texto a vivienda: el traspaso gana a las palabras clave. El nombre de la transferencia no cuenta. Si el banco no dice la cuenta, se empareja solo por importe y fecha. Si la cuenta que da el banco es otra de la app, es un traspaso aunque su otra pata aún no esté (no se ha leído, o llega tarde): lleva su propio `pair_id` (`Traspasos.parIdSinPareja`, el hash de esa pata) y no cuenta como gasto ni ingreso; la otra pata se empareja con ella al llegar, y con la cuenta confirmada el plazo es de 10 días hábiles (16 naturales) en vez de 3. Un pago con tarjeta (o su devolución), una retirada de efectivo, un recibo o una comisión no se emparejan como traspaso aunque cuadren en importe y fecha: lo dice el banco (su operación o un tipo de comercio) o el texto («COMPRA TARJ.», «Pago con tarjeta · …», «RECIBO», «Retirada de efectivo», «comisión»…), salvo que el banco diga que el dinero va a la otra cuenta. Revisión de octubre de 2026 (segunda tanda). Un traspaso puede repartirse: una salida de 100 € o más que llega a la vez a dos o tres cuentas vuestras distintas (2.000 € de la conjunta: 1.000 € a cada Trade Republic), o dos o tres salidas de cuentas distintas que llegan juntas a una, con el mismo plazo y sumando exactamente lo mismo; todas las patas llevan el mismo `pair_id`. Primero se empareja uno a uno y con lo que queda se buscan los repartos, de dos patas antes que de tres y las más cercanas en fecha. Al actualizar a esta versión se recategoriza todo una vez (`traspasos_repartidos_v1`).
3. **Inversión.** Salidas de la cuenta de efectivo de Trade Republic sin descripción a las que les toca la ejecución de un plan del dueño de la cuenta, dado de alta o detectado, en el mismo reparto que las compras (ver *Compras automáticas de ETF*, punto 3): mismo importe, día de la semana del plan en la fecha del movimiento o en uno de los 3 días anteriores, plan activo el día de la ejecución y una sola salida por ejecución. También las salidas cuyo texto lo dice: plan de inversión, plan de ahorro, ejecución del plan, savings plan, sparplan, compra de valores, Wertpapierkauf, suscripción de fondos, buy trade, o un ISIN válido (país de emisión, nueve letras o cifras y dígito de control correcto) en una salida que no dice que sea una venta. Y, en una **cuenta solo para invertir**, cualquier otra salida sin texto que no sea un traspaso: de esa cuenta no se paga nada, así que el dinero que sale va a la cartera. Esa sí se empareja antes como traspaso si lo es (sacar el dinero a otra cuenta vuestra). Una cuenta es solo para invertir si alguien lo ha dicho en su pantalla (`invest_only`); si nadie ha dicho nada no lo es ninguna, tampoco las de Trade Republic. En una cuenta con la que también se paga, una salida igual fuera de los días del plan, o que llega cuando la ejecución ya tiene su salida, es un gasto. También es inversión una salida, de cualquier cuenta, que el banco dice que es una compra de valores (códigos ISO 20022 `SECU`, o `SETT` con `TRAD`, `SUBS`, `REDM` o `SWIC`, o una descripción como «compra de valores», «savings plan», «Wertpapierkauf»); se empareja antes como traspaso si lo es, y si le toca la ejecución de un plan es del plan. Lo que el banco dice que es otra cosa (un pago con tarjeta, una retirada de efectivo, una comisión, o algo con categoría por su tipo de comercio o su operación) no es la ejecución de un plan ni, en una cuenta solo para invertir, dinero que va a la cartera; un tipo de comercio sin categoría no cuenta. Saveback también es inversión. Y lo es, de vuelta, una **entrada** que dice que es una venta («venta de valores», «Wertpapierverkauf», «Verkauf», «sell trade», el reembolso de un fondo), que el banco dice que es de valores, o que lleva un ISIN y no dice que sea un dividendo o unos intereses: es dinero que vuelve de la cartera, no un ingreso (ver *Totales*), y no se empareja como traspaso ni como devolución. «Venta de valores · IE00B4L5Y983 …» (de las notificaciones de Trade Republic) es inversión; «Dividendo · US0378331005 …», intereses y dividendos.
3 bis. **Devolución.** Una entrada de la misma cuenta y el mismo comercio (la clave de *Dónde más gastáis* sin las palabras de devolución; sin texto, el mismo tipo de comercio) que un gasto de los 60 días anteriores, del mismo importe o de menos si dice que es una devolución (devolución, reembolso, anulación, refund…, o el banco: la devolución de un pago con tarjeta o un recibo devuelto), lo devuelve: lleva la categoría que ha quedado en ese gasto, si es de gasto, y su `pair_id` es `devolucion|cuenta|id del gasto`. Cada gasto se devuelve una vez; gana el del mismo importe y, a igualdad, el más cercano. No se empareja como traspaso. Una salida que es la pata de un traspaso no es un gasto: lo que vuelve de la cuenta a la que se mandó no la devuelve. Una inversión tampoco: la ejecución de un plan no es lo que devuelve «Devolución de un pago con tarjeta», aunque esté más cerca que el pago. Una entrada que dice que es una devolución y no encuentra su gasto se marca (`pair_id` = `devolucion`) si su categoría es de gasto y no es otros gastos. Una que dice que es una devolución sin nombrar el comercio («Devolución de un pago con tarjeta», de las notificaciones de Trade Republic) devuelve un gasto de su cuenta del mismo importe exacto, sea del comercio que sea (antes un pago con tarjeta que otra cosa). La devolución de un pago con tarjeta que no encuentra su gasto ni otra categoría resta de compras, como devolución sin gasto conocido: es donde va un pago con tarjeta que nada reconoce (5 bis); como en 5 bis, no si el banco da un tipo de comercio que la tabla conoce sin categoría (un banco, un cambio de divisa).
3 ter. **Bizum.** Todo lo que es un Bizum (lo dice su texto o el banco), entre o salga, va a Bizum, diga lo que diga su concepto: «BIZUM DE ANA CENA» es Bizum, no restaurantes. Gana a las palabras clave (también a las de ingresos), a lo que dice el banco y a la devolución de la regla 3 bis; solo le ganan lo puesto a mano, el traspaso entre vuestras cuentas (un Bizum solo se empareja como traspaso con otro Bizum) y la inversión. El que **sale** es un gasto de Bizum. El que **entra** no es un ingreso: es una devolución sin gasto conocido (`pair_id` = `devolucion`) que resta de lo gastado (ver *Totales*), y no se lleva el gasto de otra devolución. Pedido por el dueño el 13 de octubre de 2026: «todo lo que ponga bizum vaya a la etiqueta de bizum» y que no salga como ingreso. Al actualizar se recategoriza todo una vez (`bizum_todo_a_bizum_v1`). Una entrada puesta a mano en una categoría de gasto también es una devolución.
4. **Reglas por palabra clave.** La tabla `category_rules` empieza con las palabras de fábrica (ver debajo) y podéis añadir más. Las palabras de nómina, intereses y otros ingresos solo valen para lo que entra, y las de otros gastos para lo que sale. Si encajan varias, gana la de más prioridad (la categoría que va antes en la tabla) y, dentro de la misma, la más larga; pero si otra que también encaja contiene a esa palabra y es más larga, gana la más larga («repsol luz», hogar, le gana a «repsol», transporte), salvo las de «dejarlo como está», que nunca ganan así. Si la misma palabra está dos veces, una de fábrica y otra vuestra, vale la vuestra. Unos intereses que se pagan (una salida con una palabra de intereses y ninguna otra que diga qué es) van a comisiones del banco. Una palabra puede estar a la vez en una categoría de ingresos (para lo que entra) y en otra (para lo que sale): «wallapop» es una venta si entra y una compra si sale; «seguridad social», una ayuda si entra e impuestos si sale. Al crear una regla desde un comercio se puede elegir además inversión o traspaso (esas palabras van en el último bloque de prioridad). Una palabra solo asigna una categoría. Una palabra de otros gastos u otros ingresos sirve para dejar un comercio como está (ver *Por revisar*) y lleva la prioridad más baja.
   - **Reglas por cuenta** (mejoras de octubre de 2026). Una palabra que es un IBAN entero (se guarda junto y en minúsculas, `es9121000418450200051332`, sin cambiar la tabla: `Categorizador.esPalabraDeCuenta`) no se busca en el texto: encaja con lo que va a (o viene de) esa cuenta según el banco (`movements.counterparty_account`) y gana a todas las demás palabras, con el mismo sentido que ellas (una de nómina solo para lo que entra). No puede ser de traspaso: lo que va fuera de la app no lo es nunca, y lo que va a una cuenta de la app ya es un traspaso por la regla 2. En *Palabras clave* se ve como «Cuenta ···4444» y en el motivo, «Por la regla de la cuenta ···4444».
   - **Las vuestras** (no las de fábrica) se buscan en todo el texto y solo como palabra entera: «interna» no está en «INTERNACIONAL». Una palabra de traspaso no vale si el banco dice que el dinero va a una cuenta que no está en la app: la regla «interna» → traspaso no convierte en traspaso los 400 € a la hipoteca.
   - **En una transferencia,** las de fábrica se buscan en el concepto y no en el nombre de quien envía o recibe, cuando el banco lo da aparte (la contraparte, o lo que va detrás de «Transferencia recibida ·» o «Transferencia enviada ·»); en el nombre solo valen las de organismos y empresas que dicen de qué es el dinero (nómina, ayudas, impuestos, vivienda, luz, agua y gas, teléfono, seguros y educación: «SEGURIDAD SOCIAL», «AGENCIA TRIBUTARIA»).
   - **Palabras corrientes o nombres.** Las de fábrica que también son una palabra corriente o un nombre de persona (`Categorizador.SOLO_COMERCIO`: dia, luz, once, dice, regalo, regalos, mango, puma, home, store…) solo cuentan como el comercio que se paga, si empieza por ellas (detrás de «COMPRA TARJ.», «PAGO MOVIL», «Pago con tarjeta ·», «RECIBO»…), y nunca en una transferencia: «TRANSFERENCIA A FAVOR DE ANA CENA DIA 12» es restaurantes, «… A FAVOR DE LUZ MARIA PEREZ» se queda en otros gastos y «RECIBO REGALO DE CUMPLEAÑOS DIA DEL PADRE» es regalos.
   - **Cadenas que venden de todo.** Si la palabra que encaja es de fábrica, de supermercado o de compras, y el banco da un tipo de comercio con otra categoría, gana el banco: «E.S. CARREFOUR» en una gasolinera es del coche, y El Corte Inglés con el tipo de una agencia de viajes, de viajes.
5. **Lo que dice el banco.** La categoría del tipo de comercio (tabla `CategoriasPorMcc`, ver debajo) y, si no la tiene, la de la operación: retirada de efectivo a efectivo, Bizum a Bizum, intereses, dividendos y nómina si entran, impuestos a impuestos y tasas si salen, y comisiones e intereses pagados a comisiones del banco si salen.
5 bis. **Pago con tarjeta.** Una salida que el banco o su texto dicen que es un pago con tarjeta («COMPRA TARJ.», «PAGO MOVIL», el código de tarjeta o un tipo de comercio que la tabla no conoce) y que nada de lo anterior reconoce va a compras. Un tipo de comercio que la tabla conoce sin categoría (bancos, cambio de divisa, envíos de dinero) no.
6. **Sin regla.** Otros ingresos si es positivo y otros gastos si es negativo: solo lo que no tiene texto, comercio, tipo de comercio ni operación que diga qué es (una transferencia a alguien, un recibo de una empresa que no se conoce).

**Aprender de lo puesto a mano.** Al cambiar a mano la categoría de un movimiento con un comercio reconocible, la app guarda la palabra clave de ese comercio en esa categoría, igual que «Crear una regla con este comercio», y lo dice: «A partir de ahora, <comercio> irá a <categoría>», con cuántos movimientos ya guardados cambian y «Deshacer». Es una regla de `category_rules` como las demás: viaja al otro móvil, se ve y se borra en *Palabras clave*, y lo puesto a mano en un movimiento le sigue ganando. Deshacer la quita y vuelve a poner la palabra que asignaba ese comercio a otra categoría, si la había; el cambio a mano se queda. No se aprende de un Bizum (cada uno es de una cosa distinta), de un movimiento sin comercio, de otros gastos u otros ingresos, de traspaso o inversión (lo es ese movimiento, no todo lo que lleve su texto: «Transferencia Interna» va igual a Trade Republic que a la hipoteca), ni si las palabras ya lo llevaban ahí. Si el banco dice que el dinero va a (o viene de) una cuenta que no está en la app, aprende esa cuenta en vez del comercio (regla por cuenta), en cualquier categoría menos traspaso, también inversión, otros gastos u otros ingresos, y aunque una palabra genérica ya lo llevara ahí; no, si ya lo hace una regla por esa cuenta. El aviso dice «A partir de ahora, lo que vaya a la cuenta ···4444 irá a Vivienda» («lo que llegue de», si entra).

**El comercio** de un texto del banco es lo que queda sin lo que pone el banco delante («COMPRA TARJ.», «PAGO MOVIL EN», «RECIBO», «TRANSF. A FAVOR DE», «BIZUM DE», «PAYPAL *»…), sin la clase de la transferencia («Interna», «enviada», «emitida», «inmediata», «SEPA»…, `NombreComercio.CLASES_DE_OPERACION`: «Transferencia Interna» no nombra ningún comercio, y tampoco el principio de un IBAN), sin números de tarjeta (también tapados con equis), fechas ni referencias, sin la forma de la sociedad y sin el país y la ciudad del final (salvo «… de Zaragoza»), como mucho cuatro palabras: «COMPRA TARJ. 5402XXXX MERCADONA VALENCIA 02/10» es Mercadona, con la palabra clave `mercadona` (`core/.../categorias/NombreComercio.kt`). El concepto que se enseña (`Concepto.de`) es la descripción; si no hay, el IBAN de la otra parte con la operación delante («Transferencia enviada · ES91 …»); si tampoco, lo que dice el banco. «Sin concepto» solo si no hay nada de eso.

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

La tabla de arriba son las palabras de la versión 1. **Las categorías** (versión 3, cuarta tanda), por grupos y en el orden de los selectores:

- *Comida:* Supermercado, Restaurantes (bares, cafeterías, comida a domicilio).
- *Casa:* Vivienda (alquiler, hipoteca, comunidad), Luz, agua y gas (`suministros`), Hogar (muebles, decoración, bricolaje, electrodomésticos, limpieza, jardín, servicio doméstico), Teléfono e internet, Seguros.
- *Moverse:* Transporte (público, tren, bus, taxi, VTC, bicis y patinetes), Coche (gasolina, carga, parking, peajes, taller, ITV, lavado, recambios), Viajes (hoteles, apartamentos, vuelos, agencias, alquiler de coches, cruceros).
- *Tiendas:* Compras (grandes almacenes, online, electrónica y lo general), Ropa y calzado, Cuidado personal (peluquería, estética, perfumería).
- *Tiempo libre:* Ocio (cine, espectáculos, entradas, museos, parques, videojuegos, loterías y apuestas, libros), Deporte, Suscripciones (streaming, software, apps, nube), Regalos y donaciones (ONG, floristerías, regalos).
- *Salud, estudios y mascotas:* Salud, Educación (guardería, colegio, academias, universidad, cursos, idiomas, autoescuela, material escolar), Mascotas.
- *Bancos, impuestos y efectivo:* Impuestos y tasas, Comisiones del banco (comisiones, mantenimiento, intereses pagados), Efectivo, Bizum, Otros gastos.
- *Ingresos:* Nómina, Ayudas y prestaciones (SEPE, Seguridad Social, becas…), Intereses y dividendos, Ventas (Wallapop, Vinted…), Otros ingresos.
- *Ni gasto ni ingreso:* Inversión, Traspaso.

Los ids (`supermercado`, `restaurantes`, `vivienda`, `suministros`, `hogar`, `telefono`, `seguros`, `transporte`, `coche`, `viajes`, `compras`, `ropa`, `cuidado_personal`, `ocio`, `deporte`, `suscripciones`, `regalos`, `salud`, `educacion`, `mascotas`, `impuestos`, `comisiones`, `efectivo`, `bizum`, `otros_gastos`, `nomina`, `ayudas`, `intereses`, `ventas`, `otros_ingresos`, `inversion`, `traspaso`) no cambian nunca. Un id que la app no conoce se lee como sin categoría (cuenta en otros gastos u otros ingresos según el signo). Las categorías de ingresos (nómina, ayudas, intereses, ventas, otros ingresos) son ingreso en *Totales*: sus palabras solo valen para lo que entra, no tienen presupuesto y una entrada suya no es una devolución.

**Palabras de fábrica.** Unas 1.590 (`ReglasIniciales`), en este orden de prioridad: nómina, ayudas, intereses, ventas, viajes, coche, supermercado, restaurantes, transporte, luz, agua y gas, vivienda, teléfono, suscripciones, seguros, mascotas, salud, educación, deporte, cuidado personal, ocio, ropa, hogar, regalos, compras, impuestos, comisiones, efectivo y Bizum. Lo que dice de qué es el gasto va antes que la cadena que lo cobra (una gasolinera de Carrefour es del coche, un viaje de El Corte Inglés es de viajes) y lo general, al final. La más larga sigue ganando: «repsol luz» (luz, agua y gas) a «repsol» (coche), «zara home» (hogar) a «zara» (ropa), «seguro mascota» (mascotas) a «seguro», «playstation plus» (suscripciones) a «playstation» (ocio). Las palabras cortas o que van dentro de otras solo cuentan enteras (`ReglasIniciales.COMPLETAS`: `zara`, `ropa`, `opera`, `curso`, `esqui`, `once`, `ocio`, `agua`, `aguas`, `mueble`, `muebles`, `interes`, `dental`, `aldi`, `ocine`, `nomina`, `nominas`…). Las palabras que añadís van en el bloque de prioridad de su categoría. Desde la segunda tanda de la revisión de octubre: `prestamo` y `prestamos` van a vivienda (Ibercaja llama así a la cuota de la hipoteca) y `prestamo personal`, `credito personal`, `cetelem`, `cofidis`, `financiacion`… a comisiones del banco (la más larga gana); `e.s.` (estación de servicio) va al coche; y `taller`, que también es un taller de cerámica, pasa a ser `taller mecanico`, `talleres`, `taller de coches`…

**Ajuste de las palabras guardadas.** En cada recálculo, además de sembrar las que faltan, la app ajusta las guardadas a la tabla de ahora (`ReglasIniciales.ajustar`) sin cambiar su `actualizado_en` ni su `origen`: una de fábrica que ya no está (cambió de categoría y de id) se retira; si alguien la había vuelto a poner, se queda como vuestra en su misma categoría; cada palabra viva coge la prioridad del bloque de su categoría.

**Tipos de comercio (MCC):**

| Categoría | Tipos de comercio |
| --- | --- |
| Viajes | 3000–3999 (aerolíneas, alquiler de coches, hoteles), 4411, 4511, 4582, 4722, 4723, 5962, 7011, 7012, 7033, 7512, 7513, 7519 |
| Transporte | 4011, 4111, 4112, 4121, 4131, 4789 |
| Coche | 4784, 5013, 5172, 5511–5599 (salvo náutica y motos de nieve), 7511, 7523, 7524, 7531–7549, 8675, 9752 |
| Luz, agua y gas | 4900, 5983 |
| Vivienda | 4225, 6513 |
| Hogar | 0780, 1520–1799, 2842, 4214, 5039, 5072, 5074, 5193, 5198, 5200–5261, 5712–5722, 5950, 5996, 5998, 7210–7217, 7342, 7349, 7393, 7623, 7629, 7641 |
| Ropa y calzado | 5137, 5139, 5611–5699 (salvo 5655 y 5698), 7251, 7296 |
| Cuidado personal | 5698, 5977, 7230, 7297, 7298 |
| Deporte | 5655, 5940, 5941, 7911, 7941, 7992, 7997 |
| Ocio | 4457, 4468, 5192, 5551, 5598, 5733, 5735, 5816, 5942, 7032, 7800–7802, 7832, 7841, 7922–7999 (salvo 7941, 7992, 7997), 9406, 9754 |
| Educación | 5943, 8211, 8220, 8241, 8244, 8249, 8299, 8351 |
| Mascotas | 0742, 5995 |
| Regalos y donaciones | 5947, 5992, 8398, 8651, 8661 |
| Compras | lo demás que se compra: grandes almacenes, electrónica, bazares, segunda mano, mensajería (4215), correos (9402), reparaciones de ordenadores (7379) |
| Sin categoría | bancos, cambio de divisa, brókeres, envíos de dinero, asociaciones, abogados |

El resto (supermercados, restaurantes, telefonía, suscripciones, salud, seguros, impuestos y tasas y efectivo) sigue como estaba.

### Totales

- **Ingresos:** suma de entradas que no son traspasos ni vuelven de la cartera.
- **Gastos:** suma de salidas que no son traspasos ni inversión.
- **Invertido:** suma de las salidas de inversión, mostrada aparte. No es un gasto: es dinero que pasa del efectivo a la cartera y sigue siendo vuestro, igual que un traspaso lo pasa de una cuenta a otra. El saldo de la cuenta baja y el valor de la cartera sube lo mismo (las participaciones de la compra o, si aún no tiene ETF, su importe a coste), así que el patrimonio no cambia.
- **Lo que vuelve de la cartera:** una entrada con la categoría inversión (una venta de valores, por su texto, un ISIN o el banco, o marcada a mano o por una palabra clave) es el camino contrario, de la cartera al efectivo: no es un ingreso y tampoco resta de lo invertido.
- **Devoluciones:** lo que devuelve un gasto (reglas 3 bis y 3 ter: también un Bizum que entra y una entrada puesta a mano en una categoría de gasto) no es un ingreso: resta del gasto del mes en su categoría hasta dejarlo en cero; si sobra (el gasto era de un mes anterior), lo que sobra entra como ingreso de esa categoría. Ninguna cifra queda en negativo y el ahorro es el de verdad. El buscador cuenta igual (una devolución es un gasto que resta), y la cuenta conjunta, que es el extracto en bruto, la cuenta en lo que entra.
- **Bizum recibido** (decidido por el dueño el 13 de octubre de 2026, tras probar las dos formas: «los bizums son devoluciones y se restan de los gastos, déjalo así, con un mínimo de 0 euros de gasto»): lo que entra por Bizum resta primero de lo gastado en Bizum ese mes y lo que sobra **no es ingreso**: resta de los gastos del mes en total, hasta dejarlos en cero, sin salir de ninguna categoría (`TotalesMes.bizumSinGasto`; los gastos son lo que suman las categorías menos eso). Solo si sobra más que todo lo gastado en el mes, ese resto es ingreso de Bizum. El reparto de gastos por categoría acaba su leyenda con la fila «Bizum recibido», en negativo y sin porción en el donut, para que cuadre con el total del centro; el peso de cada categoría es sobre lo que suman las categorías. La pantalla de la categoría Bizum lo dice igual: lo que sobra va como «Bizum recibido que resta del mes», no como una entrada.
- **Ahorro:** ingresos menos gastos. Lo invertido no lo baja.
- **En pantalla:** en las listas de movimientos, en el detalle, en la pantalla de una cuenta y en el buscador, el importe de un traspaso o de una inversión va sin color (ni verde ni coral), y la inversión dice *pasa a la cartera* o *vuelve de la cartera*. En el buscador, el neto de lo filtrado y el de cada día es ingresos menos gastos: ni los traspasos ni la inversión cuentan.
- **Ganancia o pérdida de la cartera:** valor menos invertido, por ETF, por persona y total.
- **Patrimonio:** valor de la cartera más el saldo de todas las cuentas.
- **Día de los precios.** Toda la cartera se valora con cierres del mismo día: el último en que todos los ETF con participaciones tienen cierre, buscando como mucho 7 días naturales hacia atrás desde el cierre más reciente. Es el mismo día para las dos personas y para todas las vistas. Si en esos días no hay ninguno común (un ETF lleva más de una semana sin precio), se valora con el día del cierre más reciente, cada ETF con su último cierre, y la valoración dice qué ETF van atrasados. Un ETF sin participaciones o sin ningún precio no cuenta para elegir el día.
- **Foto diaria.** La fecha de una foto es el día de Madrid del momento en que se hace, esté donde esté el móvil. Se rehace por la noche, al abrir la app y cuando llegan precios; la del mismo día sustituye a la anterior y, si no cambia nada, no se escribe. Si llega el cierre de un día pasado de la última semana que ya tiene foto (EODHD lo publicó tarde y la de las 22:00 se quedó con el de la víspera), esa foto se rehace con él: la cartera se valora otra vez a su fecha y el efectivo de entonces se queda.
- **Primer mes completo.** Las medias de los meses previos (análisis, previsión, presupuestos, destacados, avisos, resumen del año, colchón y gasto del día a día) empiezan en el primer mes que cada cuenta de la vista tiene completo (`Analisis.primerMes`): el de una cuenta es el de su primer movimiento guardado si llega el día 7 o antes, y si no, el siguiente; el de la vista, el más tardío de los de sus cuentas. Un mes cuenta en una vista solo si cada cuenta de la vista lo tiene entero: si una cuenta se conectó después, sus meses de antes no cuentan en la vista que la incluye (en la conjunta, sí, si no es suya). Sale del primer movimiento guardado de cada cuenta, no del primero de los meses que lea cada pantalla (decidido el 23 de octubre de 2026). Si los datos empiezan a mitad del mes en curso, el resumen del año cuenta ese mes, que es el único. El banco da los movimientos desde un día cualquiera (90 días antes de conectar), y un mes del que solo se tienen los últimos días no es un mes en que se gastó menos.
- **Previsión de fin de mes.** El gasto acumulado del análisis es, cada día, la cifra de gastos de *Totales* de lo que va de mes (lo devuelto y el Bizum recibido restan), y de él parte la previsión. Una sola para el análisis y los presupuestos: con meses previos, lo gastado más la media mensual de ese gasto por la parte del mes que falta; sin meses previos, o si su media es cero, lo gastado al ritmo de lo que va de mes. En un mes cerrado es lo gastado.

Cada cuenta tiene titular (persona 1, persona 2 o conjunta) y cada cifra se ve en cuatro vistas:

- **Persona 1** y **Persona 2:** solo sus cuentas y su cartera.
- **Conjunta:** solo la Ibercaja conjunta, entera, sin repartir entre las personas.
- **Total:** todo junto. Los traspasos entre vuestras cuentas no cuentan, aunque sean entre una cuenta personal y la conjunta.

### Patrimonio

El patrimonio de una vista un día es el saldo de sus cuentas al acabar ese día más el valor de su cartera; nada se reparte (la conjunta cuenta entera en la vista conjunta y en la total; cada Trade Republic, en la de su persona). Se abre tocando la tarjeta del patrimonio de Inicio.

- **Hoy** es el de Inicio: el saldo guardado de cada cuenta (sin saldo leído, cero) y la cartera valorada hoy.
- **Un día anterior:** el saldo de cada cuenta se rehace con sus movimientos (ver *Saldo de cada día de una cuenta*) y la cartera se valora ese día con los cierres que había entonces (`Valoracion.valorar` a esa fecha).
- **Evolución:** hoy y, hacia atrás, un día cada siete durante 52 semanas. Un día sale solo si se sabe todo: el saldo de cada cuenta con saldo desde su movimiento más antiguo guardado (sin ninguno, solo hoy), y la cartera desde la fecha de las participaciones de partida de sus personas y desde que todo lo que se tiene ese día tiene cierre. De antes no se dice nada; no se pintan ceros.
- **Partes:** cada cuenta de la vista (primero las conjuntas, luego las de la persona 1 y las de la 2) y la cartera de cada persona de la vista que tiene algo. Por tipo, efectivo (las cuentas) y cartera. Lo que es cada parte del total va en tanto por ciento con un decimal (HALF_UP), y lo que ha cambiado, desde el primer día de la evolución.
- Todo en céntimos; participaciones y precios con `BigDecimal`. La lógica está en `core/.../patrimonio/Patrimonio.kt`.

### De dónde sale cada cifra

Las cifras son las de *Totales* (`Totales.delMes`), y cada movimiento del mes de la vista cuenta en un solo sitio, en el mismo orden de reglas: traspaso, inversión (sale: invertido; entra: vuelve de la cartera), devolución, ingreso (entra) y gasto (sale) (`core/.../analisis/DesgloseDelMes.kt`).

- **Gastos:** sus salidas y las devoluciones que las restan; lo devuelto resta de su categoría hasta dejarla en cero y lo que sobra (el gasto era de otro mes) se dice aparte, porque cuenta como ingreso. Lo que sobra de Bizum resta del total y va al final de la leyenda, como «Bizum recibido». Con lo que suma cada categoría, que abre sus movimientos.
- **Ingresos:** sus entradas, más lo que sobra de las devoluciones, dicho aparte (nunca un Bizum, salvo lo que pase de todo lo gastado en el mes). Con lo que suma cada categoría.
- **Ahorro:** ingresos − gastos, cada uno abre su pantalla; aparte, lo que no cuenta (lo invertido, lo que vuelve de la cartera y los traspasos entre cuentas, con lo que entra y lo que sale), y los movimientos de los ingresos y los gastos.
- **Invertido:** las salidas de inversión, por cuenta y por ETF (sin compra o sin ETF, «Sin ETF asignado»), y aparte lo que vuelve de la cartera, que no resta.
- Cada lista suma exactamente la cifra tocada, al céntimo.

### Posición en un ETF

- **Peso:** lo que vale la posición entre el valor de la cartera de la vista (compras sin ETF incluidas), en tanto por ciento con un decimal. Se redondea por el método del mayor resto, como el reparto de Inicio, para que todas las partes sumen 100,0.
- **Precio medio:** lo pagado por las participaciones conocidas entre esas participaciones, con 4 decimales (HALF_UP): las de partida cuentan a su precio medio y las compradas, por su importe. Una compra que aún cuenta a coste (sin precio y, por tanto, sin participaciones) no entra. Con un cuadre, las participaciones son las de verdad y lo pagado es lo invertido según *Cuadrar con Trade Republic*. En pantalla se enseña con 2 decimales.
- **Aportado y valor de una persona:** la foto diaria solo guarda lo invertido de los dos juntos. En la vista de una persona, el valor de cada día es el de la foto y lo aportado se calcula con los datos de ahora: sus participaciones de partida a su precio medio más el importe de sus compras hasta ese día. En el total se usa lo invertido que guardó la foto.

### Cómo va la bolsa

Lo que ha hecho el mercado con la cartera de una vista en un periodo, en euros y en tanto por ciento, sin que lo aportado se confunda con ganancia. Es una cuenta sobre los cierres guardados y las participaciones de cada día (`Mercado`, en `core`); no compara ni recomienda nada. La vista conjunta no tiene cartera y no tiene esta cuenta.

- **Hasta cuándo:** el día de los cierres con los que se valora la cartera (el último en que todos los ETF con participaciones tienen cierre). No es hoy: un fin de semana, el último día es el viernes.
- **Periodos y de dónde parten:** día (el día anterior), semana (7 días antes), mes (el mismo día del mes anterior), 3 meses, este año (el 31 de diciembre del año pasado), 12 meses (el mismo día del año anterior) y todo (el primer día con precio).
- **El cierre de partida:** el último día con cierre de algún ETF de la cartera hasta ese principio. Si los precios empiezan después, vale el primero que haya siempre que no pase de 7 días después del principio; si pasa, de ese periodo no se dice nada. «Todo» parte del primer cierre que haya.
- **De cierre en cierre:** se recorren los días con cierre de algún ETF de la cartera desde el de partida; hacen falta al menos dos. Entre dos días seguidos, cada ETF de cada persona gana o pierde las participaciones que tenía al cierre del primero (las de *Compras automáticas de ETF*: el último dato real más las compras posteriores con precio) y las compradas los días sin Xetra de en medio, que van a ese cierre, por lo que cambia su precio. Un ETF sin cierre un día va con su último cierre: ese día no se mueve.
- **Lo aportado no es ganancia:** una compra entra al precio de su día y empieza a moverse al día siguiente; un cuadre con Trade Republic cambia las participaciones sin que el mercado haya hecho nada, y tampoco cuenta. Las compras sin ETF o sin precio no tienen participaciones y no se mueven.
- **Ganancia:** la de cada ETF es la suma de sus cambios de todos los días, redondeada a céntimos una sola vez (las mitades, hacia arriba); la del periodo es la suma de las de los ETF ya redondeadas, para que cuadre con las filas.
- **Rentabilidad:** ponderada por tiempo. Cada día la cartera rinde lo ganado ese día entre lo que valían al cierre anterior las participaciones que se tenían; los días se encadenan multiplicando (1 + rendimiento del día) y el resultado se da en tanto por ciento con 2 decimales (HALF_UP). Aportar más o menos no la cambia. Con un solo ETF es lo que ha cambiado su precio.
- **Desde cuándo cuenta de verdad:** el primer cierre en que hay participaciones con precio. Lo que valían ese día es el **valor inicial**. Si es posterior al cierre de partida, el periodo está **recortado** y la pantalla lo dice.
- **Aportado:** el importe de las compras de las personas de la vista con fecha posterior a ese primer día y hasta el último cierre. Se enseña aparte. El valor de hoy es el valor inicial más lo aportado más la ganancia (salvo el redondeo y las compras aún a coste).
- **El precio de cada ETF:** lo que ha cambiado de su último cierre hasta el cierre de partida (o de su primer cierre, con el mismo margen de 7 días) a su último cierre, en tanto por ciento con 2 decimales. Es el mercado, se tenga mucho o poco, y se mide en el periodo entero aunque la cartera empiece después. Si no hay precios tan atrás, no se da.
- **La línea:** un índice que vale 100 el primer día que cuenta y cada día lo que valdrían entonces 100 € que hubieran estado en la cartera desde el principio, con 2 decimales.
- **Orden de los ETF:** del que más ha movido en euros (en valor absoluto) al que menos; a igualdad, por ISIN.
- **Sin `Double`:** participaciones y precios con `BigDecimal` (24 cifras en las divisiones) y los importes en céntimos.

### Coste anual de la cartera

El TER de un ETF no es un cargo aparte: la gestora lo descuenta cada día del precio. La app hace la cuenta de lo que ya va dentro del precio, y lo dice; no compara productos.

- **Un ETF:** lo que vale la posición por su TER entre 100, redondeado a céntimos una sola vez (las mitades, hacia arriba, como `Dinero`).
- **La cartera de una vista:** la suma de los ETF ya redondeados, para que el total cuadre con las filas.
- **TER medio:** Σ (valor × TER) / Σ valor de los ETF con TER, con 2 decimales (HALF_UP).
- **Lo que no cuenta:** un ETF sin TER no entra ni en el coste ni en la media, y la pantalla dice cuál falta. Las compras sin ETF asignado tampoco.

### Proyección

«¿Y si sigo así?» es una cuenta con un supuesto, no una previsión ni una recomendación, y la pantalla lo dice a la vista: nadie sabe lo que rendirá el mercado.

- **De dónde parte:** lo que vale hoy la cartera de la vista y la suma de los importes de sus planes semanales activos hoy que tienen ETF.
- **Lo que se elige:** el plazo (5, 10, 20 o 30 años) y la rentabilidad anual supuesta (0 %, 3 %, 5 % o 7 %). Se abre con 10 años y el 5 %.
- **La cuenta:** el año tiene 52 semanas y cada aportación entra al final de su semana. La rentabilidad es anual efectiva: lo que hay al empezar un año vale al acabarlo × (1 + r), y el factor de una semana es su raíz 52.ª. Las 52 aportaciones de un año valen al acabarlo aportación × r / (factor semanal − 1), o 52 aportaciones justas con un 0 %. De un año al siguiente: valor × (1 + r) más lo de las aportaciones del año.
- **Lo que enseña:** para cada año, lo aportado (lo que vale hoy más las aportaciones hasta entonces) y el valor, redondeados a céntimos (HALF_UP); la diferencia es lo que pondría la rentabilidad supuesta.
- **Sin `Double`:** todo con `BigDecimal`; lo de hoy crece con multiplicaciones exactas y la raíz se calcula con 40 cifras.

### Notas y etiquetas

Cada movimiento puede llevar una nota y etiquetas, en la tabla `movement_notes` (aparte de `movements`, para que una lectura del banco no pise lo escrito). Viaja entre los dos móviles como las demás: cada escritura sella `actualizado_en` y `origen`, borrar es `borrado = 1` y de cada movimiento gana el último cambio (la nota y las etiquetas van juntas). Un movimiento sin nota ni etiquetas deja su fila marcada como borrada. Solo la escribe el módulo de movimientos.

- Nota: hasta 500 caracteres, con saltos de línea; se guarda sola al salir de su página.
- Etiqueta: sin la `#` de delante, espacios juntados, hasta 30 caracteres (un emoji cuenta uno). Dos etiquetas son la misma sin contar mayúsculas ni tildes; al poner una que ya existe se guarda como ya estaba escrita. Si cada móvil la escribió de una forma, las dos enseñan la que llevan más movimientos (a igualdad, la más antigua). En la columna `tags`, una por línea.
- Dónde: en el detalle de un movimiento (nota, etiquetas con autocompletado, «Crear #…» y las tres usadas hace poco para ponerlas con un toque); una línea pequeña en las filas de las listas; la pantalla Etiquetas, con lo que suma cada una en la vista elegida según *Totales* (traspasos fuera, lo invertido aparte), y la de una etiqueta, desde la que se renombra (si el nombre ya existe, se juntan), se borra o se abre el buscador filtrando por ella.
- Buscador: el texto también busca en notas y etiquetas (`#texto` solo en etiquetas), hay filtro por etiquetas, siempre visible cuando hay alguna elegida, y el CSV lleva nota y etiquetas. «Etiquetar estos N movimientos» pone una etiqueta a los resultados que no la llevan o quita a todos una que llevan algunos.
- Deshacer: poner o quitar en lote, borrar y renombrar se pueden deshacer desde el aviso que sale abajo. Se guarda cómo estaban las etiquetas de cada movimiento antes y después; deshacer las devuelve y, si después se cambiaron (aquí o en el otro móvil), solo deshace lo suyo.
- Si el banco cambia el identificador de un movimiento (se da de baja y vuelve con otro), su nota y sus etiquetas pasan al nuevo, como la categoría puesta a mano.

### Presupuestos

Un presupuesto es un límite de gasto al mes para una vista y una categoría de gasto, o para el gasto total del mes. No hay presupuestos de ingresos, traspasos ni inversión.

- **Desde cuándo vale.** Un cambio vale desde el mes en que se hace; los meses anteriores conservan el límite que tenían. Para cada vista, categoría y mes vale el límite con `desde` más reciente que no sea posterior a ese mes. Quitar un presupuesto lo quita de todos los meses.
- **Gastado.** Los gastos del mes de esa vista y categoría según *Totales*: sin traspasos ni inversión.
- **Color.** Verde por debajo del 75 % del límite, ámbar del 75 % al 100 % y rojo por encima, comparando céntimos exactos.
- **Ritmo diario.** Lo que queda entre los días que quedan del mes, hoy incluido.
- **Previsión.** La de *Totales*, con lo gastado y la media de los meses previos del gasto total o de la categoría del presupuesto; es la misma cifra que da el análisis del mes. Si pasa del límite, la app avisa antes de que ocurra.
- **Entre móviles.** El id sale de la vista, la categoría y el mes de inicio, así que el mismo presupuesto creado en los dos móviles es una sola fila.

- **Gasto del día a día.** Además del total y de cada categoría, una vista puede tener un presupuesto del gasto del día a día (`category = dia_a_dia`, id `vista:dia_a_dia:mes`). Mide la cifra de *Gasto del día a día* y no cuenta en el progreso de los presupuestos (destacados, avisos, «Este mes»). Una versión anterior de la app se salta esa fila.
- **De Hogar a luz, agua y gas.** Al actualizar, una sola vez (`Reparaciones`, marca `presupuestos_hogar_a_suministros_v1`), cada presupuesto vivo de `hogar` sellado antes de la hora de `shared_settings` `presupuestos.hogar_desde` pasa a `suministros`. Esa hora la deja el primer móvil que lo hace y viaja al otro. Cada tramo pasa con su mismo mes y límite al id de `suministros` (`vista:suministros:mes`) y el de `hogar` queda borrado; los dos se sellan con la hora y el móvil. Si los dos móviles lo hacen antes de pasarse los cambios, dejan las mismas filas. Si la vista ya tenía un presupuesto de luz, agua y gas, no se suma ni se duplica: el de `hogar` se queda y el editor avisa para revisarlo (`presupuestos.hogar_revisar:<vista>`, «Entendido» lo quita en los dos móviles). Un presupuesto de Hogar creado después de esa hora es de Hogar y no se mueve.

### Por revisar

Los movimientos que la app no ha sabido clasificar: los de otros gastos u otros ingresos puestos por la app (regla 6; no los puestos a mano ni por una palabra clave) que tienen algún texto, de los últimos 90 días (hoy incluido) y de la vista elegida. Los de Trade Republic sin concepto no entran en estos grupos: no hay comercio que reconocer. Van aparte, con las compras supuestas (ver *Versión 3 · Mejoras de octubre: movimientos y reglas*): las salidas sin ningún concepto de otros gastos, de una en una, y los pagos con tarjeta que están en compras solo por no conocerse su comercio, por comercio. La fila de la lista del mes cuenta las tres partes.

- **Comercio.** Se agrupan por el texto del banco (la contraparte si la hay; si no, la descripción) sin mayúsculas, tildes, cifras, signos ni palabras de relleno, quedándose con las dos primeras palabras: es el mismo comercio que en «Dónde más gastáis». Un texto sin letras se agrupa por su texto entero. Los gastos y los ingresos de un mismo comercio van en grupos distintos.
- **Orden.** De mayor a menor importe del grupo; a igualdad, por nombre. El nombre es el texto más repetido y, a igualdad, el más corto.
- **Palabra propuesta.** Un trozo seguido del texto normalizado, para que la regla lo encuentre: las dos primeras palabras del comercio si van seguidas (entre ellas solo puede haber espacios, artículos y preposiciones) o, si no, la primera. Para un grupo, la que está en más de sus movimientos; a igualdad, la más larga. Como mucho 40 caracteres. Las palabras que solo dicen qué operación es («Transferencia Interna», «enviada», «SEPA», «a favor de») no se proponen: un grupo que no tiene otra se queda sin palabra propuesta.
- **Elegir una categoría** crea la regla con esa palabra y sus movimientos salen de la bandeja (los de todas las fechas cambian de categoría, no solo los de los 90 días).
- **Dejarlo como está** se recuerda sin tabla nueva: es una palabra clave de otros gastos u otros ingresos con la prioridad más baja. Los movimientos del comercio, también los que lleguen después, pasan a estar clasificados por una regla y dejan de salir; viaja al otro móvil como cualquier palabra clave y se borra desde *Palabras clave*.

En la lista del mes la fila es discreta, en gris («N movimientos sin saber de qué son»): no es un aviso; todo cuenta ya en otros gastos u otros ingresos.

### Resumen del año

Un año natural en una vista, con las reglas de *Totales*: los traspasos no cuentan y la inversión va aparte de los gastos.

- **Cifras del año.** Ingresos, gastos, ahorro, tasa de ahorro (ahorro entre ingresos, con un decimal) e invertido de todo el año; en el año en curso, hasta hoy. Las categorías, de mayor a menor gasto con su parte del gasto del año.
- **Meses que cuentan.** Las medias y el mes de más y de menos gasto salen de los meses del año desde el primer mes completo de la vista (un mes de antes de usar la app no es un mes sin gastos) y, en el año en curso, hasta el último mes cerrado: el mes en curso está a medias y no cuenta, salvo que sea el único.
- **Media mensual.** Ingresos y gastos de los meses que cuentan entre cuántos son, redondeada al céntimo; el ahorro medio es su diferencia.
- **Mes de más y de menos gasto.** Solo con dos o más meses que cuenten y algún gasto. El de menos gasto se busca entre los demás; a igualdad gana el más antiguo.
- **Años.** Se puede elegir del año del movimiento más antiguo al actual.

### Próximos cargos

Lo que falta por llegar en el mes en curso a las cuentas de una vista, y cómo quedan sus saldos. Nada de esto se guarda: se calcula con los movimientos de los últimos 12 meses.

- **Clases.** Un *cargo* es un gasto de *Totales* (sale dinero y no es traspaso ni inversión); un *ingreso*, una entrada que no es traspaso. Los *traspasos* y la *inversión* no son cargos ni ingresos, pero mueven el saldo de su cuenta.
- **Qué se repite.** Los gastos recurrentes del análisis del mes (mismo comercio y cuenta, importe a menos de un 10 % de su mediana, cada mes, tres meses) y, de lo que esa detección no recoge, los movimientos de la misma cuenta, clase y comercio que llegan cada mes, cada dos o cada tres: la mediana de días entre cobros en 25–35, 55–67 u 85–98, al menos 7 de cada 10 huecos en 20–40, 50–72 u 80–103, el último a no más de 45, 76 o 107 días, y al menos 7 de cada 10 de los seis últimos a 5 días o menos de su día habitual del mes.
- **Cuántos cobros.** Tres si el importe es fijo y mensual. Si el importe varía: cuatro en las categorías de recibos (vivienda, luz, agua y gas, hogar, teléfono e internet, seguros, impuestos y tasas, comisiones del banco, suscripciones, educación, nómina, ayudas, intereses, traspasos e inversión), seis en las demás y nunca en las del gasto de cada día (supermercado, restaurantes, transporte, coche, viajes, compras, ropa, cuidado personal, ocio, regalos, efectivo y Bizum). Cada dos o tres meses: tres en las categorías de recibos y cuatro en las demás. Los cargos de una vez al año no se prevén.
- **Sin concepto.** Los movimientos sin texto (Trade Republic sin CSV) solo forman serie si su importe es exactamente el mismo.
- **Importe esperado.** El último. Si alguno de los tres últimos se aparta más de un 10 % de su mediana, se espera esa mediana y el importe se marca como aproximado (`≈`).
- **Día esperado.** El día del mes en que suele llegar (la mediana de los seis últimos), en el mes más cercano al último cobro más su cadencia: uno que se retrasó al día 2 no mueve el siguiente al mes de después, y uno que se adelantó al 30 no se espera otra vez el día 1.
- **Llegado.** Lo está si el último de la serie ya es el de este ciclo. Un cargo fijo también se da por llegado si, desde 10 días antes de su día, el mismo comercio ha cobrado otro importe en esa cuenta.
- **Retraso.** Pasado su día sigue pendiente 7 días, marcado «con retraso», y cuenta para el saldo desde hoy. Después ese ciclo se da por perdido y se espera el siguiente.
- **Traspasos.** Cada pata se prevé en su cuenta. Si la otra pata está en la vista y no tiene serie propia (llega sin concepto), se pone sola con el mismo día e importe: en la vista total un traspaso entre vuestras cuentas no cambia el saldo.
- **Planes.** Las ejecuciones de los planes que quedan en el mes salen de la cuenta de Trade Republic de su persona, si la vista tiene una y solo una. Una ejecución está hecha si hay una salida de inversión de ese importe ese día o en los 3 siguientes; un plan sin día fijo cuenta una por semana, de lunes a domingo.
- **Saldo previsto.** Cada cuenta parte de su saldo leído y de la fecha de ese saldo (lo esperado desde entonces que no ha llegado cuenta), y suma lo previsto día a día. El de la vista es la suma de sus cuentas con saldo. Una cuenta *se quedaría en negativo* si algún día acaba por debajo de cero; se da el primer día y el saldo más bajo. El saldo se mira al acabar el día: un ingreso y un recibo del mismo día no dan aviso.
- **Tarjeta.** Enseña cuántos cargos quedan y cuánto suman, los cuatro más próximos (el resto, al pedirlo), los ingresos que faltan, los traspasos e inversión si mueven el saldo de la vista, el saldo previsto y el aviso de cada cuenta que se quedaría en negativo. No sale si no quedan cargos ni ingresos, lo demás deja la vista como estaba y ninguna cuenta se queda en negativo.

### Recibos y suscripciones

Pantalla interior de Inicio; se llega con «Ver todos los recibos» desde *Próximos cargos*.

- **Qué es:** cada serie de cargos de *Próximos cargos* de las cuentas de la vista elegida. Su historia son sus cargos, el que llegó con otro importe cuando tocaba y los de una serie del mismo comercio, cuenta y cadencia que acabó justo antes (un cambio de precio grande la parte en dos).
- **Cada año** (también en *Próximos cargos*): al menos dos cargos de la misma cuenta y comercio (sin concepto, del mismo importe exacto) a 365 ± 20 días uno del otro; el mayor no pasa de vez y media el menor; desde el primero ese comercio no ha cobrado en esa cuenta otro importe entre dos tercios del menor y vez y media el mayor; y no son de las categorías del gasto de cada día, salvo que el banco diga que llegaron domiciliados. Se buscan en los 24 meses anteriores al mes en curso; las series de cada mes, cada dos y cada tres, en los 12 del análisis. Se espera el último importe (≈ si cambió respecto al año anterior), sigue pendiente 20 días después de su día y se deja de esperar 395 días después del último.
- **En Próximos cargos:** un cargo que ha cambiado de precio se espera al precio nuevo; un cargo llegado con otro importe solo ocupa el ciclo si está entre la mitad y el doble del suyo y no es de otra serie; lo marcado como «No es un recibo» no se espera ni mueve el saldo previsto.
- **Coste:** lo esperado por los cargos de un año (12, 6, 4 o 1). Si el importe varía, la media de los cargos de los últimos 12 meses por los cargos de un año. Al mes, el del año entre 12, al céntimo. Arriba, la suma de los que se cobran.
- **Cambio de precio:** dos importes son el mismo precio si se apartan menos de 0,50 € o como mucho un 1 %. Los últimos cargos tienen un precio y los de antes otro, sin que ninguno coincida en precio con uno del otro tramo. El de antes se ha repetido: 3 cargos cada mes, 2 cada dos o tres meses, 1 cada año. El nuevo se da por bueno con su primer cargo en las suscripciones y en lo anual, y con el segundo en lo demás. La lista lo marca los 3 meses siguientes al primer cargo con el precio nuevo.
- **Estado:** nuevo, si el primer cargo es de los últimos 3 meses, antes no había nada de ese comercio (sin concepto, de ese importe) en esa cuenta y hay movimientos de esa cuenta de al menos un ciclo antes; parece cancelado, cuando ya no se espera (cada mes, 45 días después del último cargo; cada dos meses, 76; cada tres, 107; cada año, 395), y se enseña hasta 6 meses después de cuando tocaba; activo, el resto, con retraso si su día ya pasó.
- **Según el banco:** el tipo de operación del último cargo y, sin concepto, también su tipo de comercio, que hace de nombre.
- **No es un recibo:** se guarda en `shared_settings` (`recibos.oculto:<cuenta|comercio o =importe|cadencia>`, con el día del mes si en esa cuenta hay dos recibos del mismo comercio y cadencia) y viaja al otro móvil. No se borra ni se oculta ningún movimiento: el recibo deja de esperarse y de destacarse, y sale aparte, en «No cuentan como recibos», con «Volver a contar».
- **Pantalla:** selector de vista; total al mes y al año; secciones (suscripciones, «Casa, luz, agua y gas» —vivienda, luz, agua y gas y hogar—, teléfono e internet, seguros, «Impuestos, tasas y comisiones» y otros), cada una con lo que suma; en cada recibo, icono, nombre, cada cuánto, próxima fecha, importe y marca Sube / Baja / Nuevo; después los que parecen cancelados y los que no cuentan como recibos. Detalle con estado, importes, cambio de precio, cargos con gráfico de barras si son 3 o más, cuenta, lo que dice el banco y «No es un recibo».
- **Destacados:** «Recibo que sube» (aviso), detrás de «Recibo más caro» y en su lugar para ese recibo; «Cargo nuevo» solo si de esa cuenta hay movimientos de al menos un mes antes.

### Calendario

Pantalla interior de Inicio; se llega con «Ver los próximos 60 días» desde *Próximos cargos* o desde *Recibos y suscripciones*. Responde a «¿llega la cuenta hasta la próxima nómina?». Nada se guarda: se calcula con la misma pasada que *Próximos cargos* (`ProximosCargos.conCalendario`).

- **Qué se prevé.** Lo mismo que en *Próximos cargos*, sin cortar a fin de mes: de hoy a hoy + 60 días. Recibos de cada mes, cada dos, cada tres y cada año, ingresos que se repiten, traspasos (cada pata en su cuenta; en una vista con las dos, el total no cambia) y ejecuciones de los planes desde la cuenta de Trade Republic de su persona. Lo marcado como «No es un recibo» no se espera. Importes y días con las reglas de *Próximos cargos*: los que varían, con ≈; un día que cae en fin de semana no se mueve; lo atrasado cuenta hoy. En el mes en curso coincide exactamente con *Próximos cargos*. El gasto del día a día no se prevé, y la pantalla lo dice.
- **Saldo de cada día.** Cada cuenta con saldo leído parte de ese saldo y suma lo previsto día a día; el de la vista es la suma. Se mira al acabar el día y el saldo de hoy también cuenta para lo más bajo.
- **Próxima nómina.** El primer ingreso con categoría nómina previsto en la vista que no va con retraso (si todos van con retraso, el primero). Si la vista no cobra nómina (la conjunta), la de cualquier cuenta, y se dice que llega fuera de la vista.
- **La frase.** Del saldo de hoy al día antes de la nómina: «La conjunta llega a la nómina del 28 con 340 € (lo más bajo, 120 € el 20)». Si algún día acaba en negativo: «La conjunta se quedaría en −85 € el 26, dos días antes de la nómina». Sin nómina en los 60 días, lo más bajo en ellos. Son hechos, no consejos.
- **Pantalla.** Selector de vista; la frase; en la vista total, el aviso de cada cuenta que se quedaría en negativo; el mes en cuadrícula con hoy marcado, lo que cambia el saldo de la vista cada día (lo pasado en gris, un traspaso que no lo cambia con un punto) y en rojo suave los días en negativo; al tocar un día, su saldo previsto, lo previsto con categoría, cuenta e importe y lo que ya llegó; debajo, el saldo previsto de hoy a los 60 días con `GraficoLineas`, con el cero siempre en la escala y lo más bajo marcado (en la vista total, la suma o cada cuenta). Sin nada que se repita: «Con tres meses de movimientos, la app reconoce los recibos, la nómina y los traspasos que se repiten».
- **En Inicio.** La tarjeta *Próximos cargos* añade lo más bajo hasta la nómina con su importe (en rojo y «En negativo desde…» si no llega) y el enlace al calendario.

### Destacados

Los hechos del mes en curso de una vista, cada uno con su gravedad (alerta, aviso, bueno o neutro) y sus cifras. Lo gastado, los ingresos, lo invertido y las medias son los del análisis del mes; los presupuestos, su progreso de *Presupuestos*; los saldos y recibos, los de *Próximos cargos*. La tarjeta enseña los tres primeros.

| Destacado | Cuándo | Gravedad |
| --- | --- | --- |
| Saldo en negativo | Una cuenta se quedaría en negativo antes de fin de mes, o ya lo está | Alerta |
| Presupuesto superado | Lo gastado pasa del límite | Alerta |
| Presupuesto que se va a superar | No se ha pasado, pero la previsión de fin de mes de *Totales* pasa del límite | Aviso |
| Ingreso que no llega | Un ingreso que se repite, o un traspaso que entra desde fuera de la vista, lleva 3 días o más de retraso | Aviso |
| Cierre del mes anterior | Del día 1 al 7: ahorro del mes anterior y su parte de los ingresos. No se da en la vista conjunta, que se llena con traspasos | Bueno si hubo ahorro, aviso si se gastó más de lo que entró |
| Gasto frente a la media | Desde el día 5 y con dos meses previos o más: lo gastado se aparta al menos un 15 % y 50 € de la media de lo que se llevaba gastado el mismo día en los meses previos (hasta 6), contado como los gastos del mes (*Totales*) | Aviso si es más, bueno si es menos |
| Recibo más caro | Un recibo que se repite ha llegado este mes al menos un 25 % y 5 € más caro que la mediana de los tres anteriores (o que su importe fijo) | Aviso |
| Categoría desviada | Como el gasto frente a la media, por categoría, con un 25 % y 30 €: solo la que más se aparta, y no una cuyo presupuesto ya avisa | Aviso si es más, bueno si es menos |
| Cargo nuevo | Un cargo fijo de cada mes cumple este mes su tercer cobro y antes no había nada de ese comercio | Neutro |
| Gasto grande | El mayor gasto del mes que no es de una serie, si llega a 150 € y al 10 % del gasto medio mensual | Neutro |
| Invertido | Hay inversión en el mes | Neutro |

- **Margen.** Para ir por encima de la media hay que superar también lo que se llevaba gastado tres días después, y para ir por debajo, lo de tres días antes: un recibo que llega un par de días antes o después que otros meses no es una desviación. El último día del mes se compara con los meses previos enteros.
- **Orden.** Primero las alertas. Después, lo primero de cada tipo: los avisos y luego lo bueno y lo neutro. Al final, lo repetido (el segundo presupuesto que se va a superar). Dentro de cada grupo, en el orden de la tabla; los del mismo tipo, del mayor al menor (el primer día en negativo, el mayor exceso, el más caro).
- **Frases.** Hechos con sus cifras, sin consejos. Los importes se pueden ocultar como los demás de Inicio.

- **Sin repetirse.** Si la categoría que más se aparta va en el mismo sentido que el gasto total y explica al menos el 80 % de su diferencia (o todo el gasto es de ella), no se destaca aparte: va dentro del gasto frente a la media («Sobre todo en Otros gastos»). Una categoría que se aparta por un gasto grande que explica al menos el 80 % de su diferencia tampoco se destaca: ya lo dice el gasto grande. Y dos destacados nunca dicen el mismo importe frente al mismo importe: se queda el primero en el orden.
- **Frases:** «Este mes se gasta un 157 % más de lo habitual — 451,04 € hasta hoy; lo habitual a estas alturas, 175,79 €».
- **Llevan a sus movimientos:** el gasto frente a la media y el presupuesto del mes llevan a los gastos del mes; una categoría, un presupuesto de una categoría, un recibo o un gasto grande, a los movimientos de su categoría; lo invertido, a lo invertido; el cierre del mes anterior, a cómo salió su ahorro. Un saldo en negativo o un ingreso que no ha llegado no se tocan.

### Avisos inteligentes

La app avisa sola de lo que pasa en las cuentas, sin agobiar (`core/.../avisos/`). Cada aviso tiene su interruptor en *Ajustes* → *Avisos*; se guardan en las preferencias de ese móvil y no viajan. De fábrica están todos encendidos menos el de la nómina.

- **Cuándo se mira.** Tras cada cambio de movimientos (lectura de bancos, sincronización, CSV, copia restaurada: al final de `alCambiarMovimientos`) y una vez al día. Solo lo nuevo: el móvil recuerda el `rowid` del último movimiento que miró. Solo avisan los movimientos de los últimos 3 días, ya categorizados; uno sin categoría espera a la siguiente revisión. La primera revisión (app recién instalada o copia restaurada) no avisa de nada. Lo primero que llega de una cuenta que aún no tenía movimientos (al conectar un banco o al emparejar) es su historial: no avisa, y esa vez se dan por dichos el saldo y los presupuestos. Si Android no deja avisar, no se da nada por visto.
- **De qué cuentas.** De fábrica, de las de la persona del móvil y de la conjunta, y de los presupuestos de su vista, de la conjunta y del total. Con *Todas*, de todas.
- **Gasto fuera de lo normal.** Lo habitual es la mediana de los gastos de ese comercio en esa cuenta en los 6 meses anteriores, si hay al menos 3; si no, la de su categoría en esa cuenta (al menos 5; nunca otros gastos), y nunca menos que el mayor gasto que ya hubiera en ese comercio. Avisa si el gasto es al menos el triple de lo habitual y 50 € más. Lo devuelto (regla 3 bis) se resta del gasto y de los de antes. No cuentan los recibos que se repiten (ver *Próximos cargos*), la inversión ni los traspasos.
- **Cargo repetido.** El mismo importe exacto, del mismo comercio (o del mismo texto si no da para comercio) y en la misma cuenta, el mismo día o el siguiente. Un aviso por tanda. Desde 10 €, sin cajero, Bizum, transporte ni coche. Los movimientos sin concepto no avisan: sin comercio no se distingue de dos compras o dos planes iguales. Tampoco si ese comercio ya había cobrado así otras veces, ni si uno de los cargos ya se ha devuelto.
- **Recibo más caro.** Un recibo que se repite y ha llegado más caro. Si los anteriores costaron todos lo mismo, desde 1 € y un 5 % más; si varían, desde 5 € y un 25 % sobre la mediana de los tres anteriores. El mismo precio nuevo no vuelve a avisar. Ni los recibos sin concepto ni los devueltos.
- **Saldo previsto en negativo.** Una cuenta que, con lo que falta del mes (ver *Próximos cargos*, sin las ejecuciones de los planes, que se pagan al momento con un adeudo, y sin lo marcado como «No es un recibo»), acabaría algún día en negativo, o ya lo está. Si la próxima nómina (ver *Calendario*) llega el mes que viene, a partir del día 2, se mira hasta el día antes de ella, y el aviso lo dice («hasta la nómina del…»). El aviso es del mes de su primer día en negativo: una vez por cuenta y mes, y otra si el saldo más bajo baja al menos 100 € más y queda al menos el doble de negativo; lo avisado a final de mes de un día del mes siguiente no se repite al empezar ese mes. Se leen 24 meses de movimientos, como Inicio.
- **Presupuestos.** Al llegar al 80 % y al pasar del límite, una vez por presupuesto, mes y umbral; pasarse deja dicho el 80 %.
- **Ha llegado la nómina.** Un ingreso con categoría nómina.
- **Sin agobiar.** Como mucho 3 avisos sueltos al día por móvil, primero el saldo, luego un presupuesto superado, un cargo repetido, un gasto fuera de lo normal, un recibo más caro, un presupuesto al 80 % y la nómina. Los demás de ese día van en un solo aviso «Y N avisos más», con una línea cada uno. Ningún aviso se repite (se recuerda 62 días). Siguen el ajuste *Mostrar el detalle con el móvil bloqueado*: apagado, en la pantalla de bloqueo solo se ve «Tienes un aviso». Tocar un aviso abre la app. Las frases dicen el importe, el comercio y la cuenta, nunca quién aporta ni quién debe.

### Objetivos

Un objetivo de ahorro dice para qué se ahorra, cuánto y, si se quiere, para cuándo. Es de una vista (persona 1, persona 2, conjunta o total) y para su progreso cuenta una de cuatro cosas: todo el patrimonio de esa vista, solo sus cuentas, solo su cartera o el saldo de una cuenta concreta. La conjunta no tiene cartera: solo cuentan sus cuentas o una de ellas. La app no aparta ni mueve dinero: mide lo que ya hay.

- **Lo que hay.** Las mismas cifras que Inicio: los saldos de las cuentas de la vista y su cartera valorada (ver *Totales*). Si la cuenta elegida ya no existe, el objetivo lo dice y no se mide.
- **Progreso.** Tanto por ciento redondeado hacia abajo: 100 solo cuando lo que hay llega al importe. Conseguido: lo que hay es igual o mayor que el importe. La barra no pasa de llena.
- **Fecha.** Los meses que quedan cuentan entero el que está en curso, como poco uno. Lo que hay que apartar al mes es lo que falta entre esos meses, redondeado al céntimo hacia arriba. Con la fecha pasada no se pide nada.
- **Ritmo.** Lo que hay hoy menos lo que había hace tres meses, entre tres. El saldo de entonces de una cuenta es el de hoy menos sus movimientos posteriores (hasta la fecha del saldo). La cartera de entonces es la de la foto diaria de ese día o la más cercana, a 7 días como mucho; con otra fecha, las cuentas se rehacen a esa fecha y el ritmo se ajusta a los días pasados. Es una cuenta con lo pasado, no una previsión ni un consejo, y la pantalla lo dice.
- **Cuándo no se da el ritmo.** Si el objetivo está conseguido; si de alguna cuenta con saldo que cuenta no hay ningún movimiento de ese día o anterior, o su saldo es de ese día o anterior; si no hay foto; o si las participaciones de partida de esa vista se cambiaron el día de la foto o después (la foto no sabía lo que hoy se sabe). Nunca se inventa una cifra.
- **A dónde lleva.** Si no ha crecido, se dice solo eso. Con fecha por delante: se llega a tiempo si a ese ritmo lo que falta se cubre antes de ese día; si no, se dice cuánto faltaría ese día. Sin fecha, o con la fecha pasada: el mes en que se llegaría, o «más de 30 años» si pasa de ahí.
- **Orden.** Primero los pendientes (los que tienen fecha, por fecha, y después por antigüedad) y al final los conseguidos. En Inicio salen los de la vista elegida (en el total, todos), dos como mucho, y de los demás se dice cuántos son. La pantalla de objetivos los lista todos.
- **Entre móviles.** El id es aleatorio: dos objetivos creados a la vez en los dos móviles son dos filas. Editar conserva el id y `created_at`; borrar es marcar. Las fotos diarias viajan también (ver *Foto diaria entre móviles*), así que los dos móviles dan el mismo ritmo.


### Colchón

Cuántos meses se podría vivir con lo que hay en las cuentas de una vista (`core/.../colchon/`). Es una cuenta con lo pasado: no aparta ni mueve dinero ni aconseja.

- **Meses que cuentan.** Los 6 meses completos anteriores al de hoy, desde el primer mes completo de la vista (ver *Totales*). Con menos de 3, no se sabe lo que cuesta vivir y se dice cuántos faltan.
- **Lo que cuesta vivir un mes.** Los recibos que se cobran (ver *Recibos y suscripciones*: activos y nuevos, sin lo marcado como «No es un recibo»), cada uno con lo que cuesta al mes (los anuales entre doce), más el gasto variable: la mediana de esos meses del gasto de *Totales* sin los cargos de ningún recibo ni lo que los devuelve.
- **Lo líquido.** La suma de los saldos leídos de las cuentas de la vista; la cartera no cuenta. Una cuenta sin saldo no suma y se dice.
- **Meses cubiertos.** Lo líquido entre lo que cuesta vivir un mes, con un decimal hacia abajo y nunca menos de cero.
- **Meta.** 3, 6 o 12 meses (de fábrica, 6), la misma en los dos móviles (`shared_settings` `objetivos.colchon.meta`). Lo que haría falta es la meta por lo que cuesta vivir un mes; debajo, lo que falta o «Meta de N meses cumplida».
- **Gastos anuales e irregulares.** Los recibos de cada año o cada 2 o 3 meses: lo que suman al año, lo que toca apartar al mes (esa suma entre doce) y el próximo con su fecha.
- **Tarjeta de Inicio** («Vuestro colchón», `colchon`, detrás de Objetivos) y su pantalla, con selector de vista, meta, lo que cuesta vivir un mes con las barras de cada mes, lo que hay en cada cuenta y los gastos anuales.

### Gasto del día a día

El gasto de un mes en una vista sin los recibos (`core/.../presupuestos/DiaADia.kt`). Va como primera tarjeta de los presupuestos del análisis.

- **Qué es.** El gasto de *Totales* sin los cargos de los recibos que se cobran o parecen cancelados ni lo que los devuelve. Lo que suman los recibos del mes se dice aparte.
- **Lo habitual.** La mediana de los 6 meses anteriores (con 2 o más), a estas alturas del mes y en el mes entero.
- **Contra qué se mide.** Su presupuesto si lo hay; si no, lo habitual en un mes. Lo que queda y su ritmo («Quedan 312 €, unos 16 € al día»), el tanto por ciento y el color, como un presupuesto; debajo, cuánto más o menos que lo habitual a estas alturas.
- **De dónde sale.** Tocarla abre la pantalla de la cifra (como *De dónde sale cada cifra*): la cifra, el presupuesto o lo habitual, lo que queda al día, los recibos del mes que no cuentan, el reparto por categoría y los gastos por días.
### Cuenta conjunta

Las cifras de las cuentas de titular conjunta, en bruto, como en el extracto del banco: **entra** es la suma de todas sus entradas y **sale** la de todas sus salidas, también los traspasos (de vuestras cuentas o entre dos conjuntas) y lo que va a invertir; **queda** es entra menos sale, lo que ha cambiado el saldo. Se cuentan por mes, este mes, el año natural (de enero al mes en curso) y los últimos 12 meses (el mes en curso y los once anteriores), y por categoría: lo que entra y lo que sale, cada uno en positivo y de mayor a menor; un movimiento sin categoría cuenta en otros ingresos si entra y en otros gastos si sale. Las partes suman el total al céntimo. El saldo de hoy es la suma de los saldos leídos de las cuentas conjuntas. Ningún movimiento se deja fuera ni se reparte: la app no dice de quién es el dinero ni compara a las dos personas («nadie debe nada a nadie»). Todo en céntimos.

La tabla `pair_settings` (acuerdos de la versión 2: palabras de cada persona, reparto y entradas asignadas a mano) se queda en el esquema sin que nada la lea; sus filas siguen viajando entre los móviles y entrando en las copias como cualquier otra.

### Foto diaria entre móviles

La foto diaria (`snapshots`) la hace cada móvil con sus datos y viaja al otro como las demás tablas, para que los dos enseñen la misma evolución y el mismo ritmo de los objetivos aunque uno se instalara meses después. De cada día se queda la foto que se hizo más tarde. Un móvil solo reescribe la foto de hoy si sus cifras son distintas de las que tiene guardadas, las hiciera él o llegaran del otro: con los mismos datos los dos calculan lo mismo y ninguno pisa al otro. Las fotos de antes de la versión 5 no dicen de qué móvil son; cada móvil las sella como suyas la primera vez que hace una foto con la versión nueva, y desde entonces viajan. El registro de tareas (`sync_runs`) sigue siendo de cada móvil.

### Sincronización entre móviles

Los dos móviles se pasan los cambios solo de móvil a móvil, con la conexión cifrada y autenticada con la clave del emparejamiento: estando juntos (Nearby Connections) o en la misma wifi de casa. Nada pasa por internet ni por ningún servicio.

- **Qué viaja.** Cada móvil manda lo que al otro le falta según la marca de agua de lo que ya ha recibido de él, y se une con la regla de siempre: gana el cambio más reciente. También viajan las claves de los bancos, la de EODHD y las sesiones. Repetir una sincronización o cortarla a medias no duplica ni pierde nada. Tampoco se pierde lo que se guarda mientras se envía (la lectura del banco al abrir la app mientras el otro móvil sincroniza): quien envía dice su corte, la hora de sus cambios al empezar menos 5 minutos, y la marca del otro no pasa de ahí, así que lo de después le vuelve a llegar la vez siguiente. La versión de pruebas (paquete `.prueba`) usa otros servicios de Nearby y otros nombres en la wifi de casa: nunca se empareja ni se sincroniza con la de verdad, que sigue con los de siempre.
- **Tras restaurar una copia.** La marca del móvil que restaura vuelve a cero y en la siguiente sincronización el otro le manda todo lo que tiene.
- **Hora de los cambios.** Cada cambio se sella con la hora del móvil, que nunca se repite ni retrocede aunque el reloj se atrase, y nunca queda por debajo de lo último recibido del otro (`RelojDeCambios`). Si lo recordado se aleja más de un día del reloj, se descarta.
- **Cuándo.** En la wifi de casa, al abrir la app y en turnos de dos horas (ver *Lecturas automáticas*); estando juntos, al tocar *Sincronizar ahora* en los dos.
- **Bancos.** Cada móvil lee las cuentas de las que tiene sesión. Una cuenta de la otra persona sin sesión en este móvil se dice en la lectura, sin contar como fallo, hasta que la sesión llegue del otro; una propia sin sesión sí es un fallo. Solo el móvil de quien conectó una cuenta la da por caducada (la sesión del otro puede ser una copia antigua), y tampoco ese si `consent_until` de la cuenta, que viaja, es posterior al de su sesión: el permiso se renovó en el otro móvil y la sesión nueva llega al sincronizar. Una cuenta caducada se vuelve a leer en cuanto el móvil tiene una sesión vigente más nueva que el permiso con el que se marcó; la lectura deja la cuenta activa, con el permiso de esa sesión y quién la conectó.

Por Nearby y por la wifi de casa, cada móvil dice la versión de su base de datos al empezar (`MensajeSesion.Inicio.esquema`); el que contesta manda la suya antes de comprobar la del otro, así que si no es la misma los dos dicen que hay que instalar la misma versión y no se pasa nada. Desde la versión 10, antes de cortar cada uno dice además el nombre de la versión de su app (`MensajeSesion.Version`), para decirlo en pantalla. Un móvil con una app anterior, que no la manda, tampoco recibe nada.

Lo que llega con horas de más de un día en el futuro no se guarda: es la hora de un móvil mal puesta, y se dice así (no como otra versión). De la última sincronización que falló, cada móvil guarda el motivo y *Ajustes* lo dice en palabras: «El otro móvil tiene la versión 1.0.130: instalad la última en los dos», «La hora de un móvil está mal: poned la hora automática en los dos» o que no llegó a conectar. En la wifi, ver al otro móvil y no poder conectar también cuenta como fallo; no encontrarlo, no.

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
- **Los móviles tienen que coincidir para ponerse al día.** Sin nada en internet, lo que cambia en un móvil llega al otro cuando están en la misma wifi o juntos. Si pasa más de un día sin sincronizar, la app lo dice en Inicio y en Ajustes, y avisa.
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
| Mes | Uno de los dos | Exportar una copia de los datos (*Ajustes* → *Copias de los datos*) |
| 90 días | Cada uno | Renovar el permiso de su Trade Republic cuando la app avise: tocar la cuenta en *Inicio* y pulsar *Reconectar* |
| 180 días | Quien conectó Ibercaja | Renovar el permiso igual cuando la app avise y sincronizar |
| Si se pierde un móvil | El dueño de cada clave | En el panel de Enable Banking, generar una clave nueva para su aplicación, importarla en el móvil que queda y volver a conectar los bancos |
| Año (o al caducar) | Tú | Renovar el token de EODHD y pegarlo en *Ajustes* → *Precios de los ETF* |
| Mes | Claude o tú | Fusionar el PR de Dependabot si CI está en verde |
| Tras renovar un permiso o cambiar una clave | Los dos, si queréis | *Sincronizar* estando juntos para que el otro móvil también tenga la sesión o la clave nueva; no es obligatorio |

### Fuentes consultadas

- Enable Banking: [referencia de la API](https://enablebanking.com/docs/api/reference/), [cuentas vinculadas](https://enablebanking.com/docs/api/linked-accounts/), [condiciones](https://enablebanking.com/terms/), [bancos de España](https://enablebanking.com/docs/markets/es/), [caso de permiso cortado antes de tiempo](https://github.com/securo-finance/securo/issues/1061)
- Precios: [límites de EODHD](https://eodhd.com/financial-apis/api-limits), [condiciones de EODHD](https://eodhd.com/financial-apis/terms-conditions), [condiciones de Yahoo](https://legal.yahoo.com/us/en/yahoo/terms/otos/index.html)
- CSV de Trade Republic: [lector de Portfolio Performance](https://github.com/portfolio-performance/portfolio/blob/master/name.abuchen.portfolio/src/name/abuchen/portfolio/datatransfer/traderepublic/TradeRepublicCSVExtractor.java), [exportación real de ejemplo](https://github.com/portfolio-performance/portfolio/blob/master/name.abuchen.portfolio.tests/src/name/abuchen/portfolio/datatransfer/traderepublic/TransactionExport01.csv)
- Android: [Keystore](https://developer.android.com/privacy-and-security/keystore), [BiometricPrompt](https://developer.android.com/identity/sign-in/biometric-auth), [WorkManager](https://developer.android.com/develop/background-work/background-tasks/persistent), [Nearby Connections](https://developers.google.com/nearby/connections/overview), [firma de apps](https://developer.android.com/studio/publish/app-signing)
