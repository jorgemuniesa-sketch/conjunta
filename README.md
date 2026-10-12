# Cartera conjunta

App de Android para seguir nuestro dinero conjunto: cartera de ETF, cuentas de Ibercaja y Trade Republic, ingresos, gastos, inversiones, ganancias y pérdidas. Cada móvil guarda sus datos y lee los bancos directamente. Los dos móviles se pasan los cambios por un buzón cifrado en internet que no puede leer nada.

- Plan completo, pasos pendientes y reglas de cálculo: [`docs/PLAN.md`](docs/PLAN.md)
- Reglas para quien programa (personas o Claude): [`CLAUDE.md`](CLAUDE.md)

## Estado

| Fase | Estado |
| --- | --- |
| 1 a 3 · Base, bloqueo, claves, datos locales y cartera | Hechas |
| 4 · Precios diarios | Hecha |
| 5 y 6 · Conexión y lectura automática de los bancos | Hechas; Ibercaja probada con el banco real |
| 7 · Emparejar y sincronizar los dos móviles | Hecha; falta probarla con los dos móviles reales |
| 8 a 10 · Categorías, inversiones automáticas, panel y resumen | Hechas |
| 11 · Avisos, copias y seguridad | Hecha |
| Diseño visual y gráficos | Hecho (v1.0.5x) |
| Análisis mensual, presupuestos, buscador y planes de día variable | Hechos: buscador, análisis y presupuestos en Movimientos; presupuestos también en Ajustes |
| Buzón cifrado para sincronizar por internet | Servicio (`buzon/`) y app hechos; falta desplegar el servicio en Cloudflare y poner su dirección en la app (`URL_BUZON`) |
| Revisión de la app (seguridad, buzón, fiabilidad, cálculos, diseño y presentación) | Hecha. Arreglado lo urgente: las compras de las dos personas ya no se pisan (base de datos versión 3), el buzón endurecido y varios cierres de la app. Queda la lista de abajo |
| Versión 2 · La app, a fondo | Hecha (base de datos versión 5). Probada con Robolectric y con capturas de cada pantalla; falta verla en los dos móviles |
| Inversiones al céntimo | Hecha (base de datos versión 6): las ejecuciones de los planes de Trade Republic suman participaciones solas, *Cuadrar con Trade Republic* y *Cómo va la bolsa*. Falta verla con los datos reales |
| Emparejar solo por Bluetooth | Hecho (v1.0.115 y v1.0.117): sin estar en la misma wifi, sin pedir otra vez permisos ya concedidos y, si falla, la pantalla dice por qué y con qué código. Falta probarlo con los dos móviles |
| Versión 3 · Cada pantalla a tu gusto y las cifras del banco al céntimo | Hecha (base de datos versión 7). Falta verla con los datos reales de Ibercaja y Trade Republic |
| Versión 3 · Segunda tanda | Hecha (base de datos versión 7): sin estimaciones y las mismas cifras en los dos móviles, cuenta conjunta en bruto (nada de quién aporta), vuestro patrimonio, notas y etiquetas, recibos y suscripciones, avisos inteligentes, widgets y emparejar por Bluetooth que se reintenta solo. Emparejar por Bluetooth ya funciona en los móviles de verdad (v1.0.121) |
| Versión 3 · Tercera tanda | Hecha (base de datos versión 7): cada gasto en su categoría por su concepto (todo el texto del banco, unas 670 palabras clave y lo que se corrige a mano se aprende), Bizum que entra como devolución, cada inversión a su ETF sola por el concepto o el plan, y las cifras de «Este mes» llevan a sus movimientos. Falta verla con los textos reales de Ibercaja y Trade Republic |
| Versión 3 · Cuarta tanda | Hecha (base de datos versión 8, mismas tablas): 32 categorías (ocio, viajes, coche, vivienda, luz, agua y gas, ropa, cuidado personal, deporte, educación, mascotas, regalos, comisiones, ayudas y ventas), unas 1.590 palabras clave y todo se clasifica solo; revisión completa de la app con tres fallos arreglados |
| Versión 3 · Quinta tanda | Hecha (base de datos versión 8): el comercio de Trade Republic por sus notificaciones en el móvil, calendario a 60 días, vuestro colchón, gasto del día a día y presupuestos de Hogar a luz, agua y gas. Falta ver los textos reales de las notificaciones de Trade Republic |
| Versión 3 · Estabilidad y rediseño | Hecho: el cierre al abrir un movimiento arreglado, registro local de cierres, recorrido de humo por toda la app y el rediseño «Pino y salvia» de todas las pantallas (guía en `docs/DISENO.md`). Falta verlo en los móviles |

## Instalación y actualizaciones

Cada fusión a `main` publica una APK firmada en *Releases*. Se descarga directamente desde GitHub en cada móvil:

1. Abre en Chrome, con tu cuenta de GitHub iniciada (el repositorio es privado): `https://github.com/jorgemuniesa-sketch/conjunta/releases/latest`
2. En *Assets*, toca `cartera-conjunta-1.0.N.apk` para descargarla.
3. Abre la descarga y toca *Instalar* o *Actualizar*. Se instala encima de la anterior y no se pierde nada.

- La primera vez Android pide permiso para instalar apps desde Chrome: *Ajustes* → *Permitir desde esta fuente*. Solo una vez.
- Play Protect puede avisar de que es una app desconocida: es normal en una app propia que no está en la tienda.
- Si dice que la app no se ha instalado por un conflicto de firma, esa APK no salió de *Releases* (por ejemplo, una compilada en un PC): no la instales encima.
- Para descargarla hay que tener acceso al repositorio. A quien no lo tenga se le invita en GitHub, en *Settings* → *Collaborators*.

## Siguiente sesión (pendiente a 11 de octubre de 2026, noche)

- **Instalar la versión nueva en los dos móviles:** la base de datos pasa a la versión 8 (mismas tablas; categorías nuevas) y, hasta que los dos la tengan, no se pasan cambios por ninguna vía.
- **Trade Republic no da texto por PSD2** (ni concepto, ni comercio, ni MCC): no es un fallo de la app. Ahora el comercio sale de las notificaciones de Trade Republic en el móvil de cada uno. Activarlo en cada móvil: *Ajustes* → *Notificaciones de Trade Republic* → activar «Cartera conjunta» (si Android dice «Ajuste restringido»: información de la app → ⋮ → «Permitir ajustes restringidos»). A los pocos días, pasar los textos de «Notificaciones que la app no ha entendido».

**La tercera tanda de la versión 3, que es lo último** (el detalle, en *Versión 3 · Tercera tanda* de [`docs/PLAN.md`](docs/PLAN.md)):

- **Cada gasto en su categoría:** la app lee todo el texto que manda el banco y lo reparte por el comercio. Si corriges una categoría a mano, los siguientes de ese comercio irán solos ahí (con «Deshacer»).
- **Bizum que entra:** resta del gasto que devuelve, no cuenta como ingreso.
- **Cada inversión a su ETF:** por el ISIN o el nombre del concepto, por el plan o, si no se puede saber, con un toque en *Cartera* con el ETF más probable ya propuesto.
- **«Este mes» se toca:** Ingresos, Gastos, Ahorro e Invertido llevan a lo que los compone.
- **Pendiente de decidir:** la app no tiene categorías de ocio, viajes, educación ni mascotas; hoy van a la más cercana.

**La segunda tanda de la versión 3, que es lo último** (el detalle, en *Versión 3 · Segunda tanda* de [`docs/PLAN.md`](docs/PLAN.md)):

- **Cifras reales e iguales en los dos móviles.** Fuera «Con estimaciones» y las marcas «≈»: la cartera cuenta siempre todo. Cada compra de un plan cuenta con el cierre de Xetra del día en que Trade Republic la ejecutó; *Cartera* → *Cuadrar* deja las participaciones exactas. Para que los dos móviles den lo mismo tienen que haberse pasado los cambios (Bluetooth, la wifi de casa o el buzón): los precios que baja uno llegan al otro así.
- **Cuenta conjunta en bruto:** lo que entra, sale y queda, por categoría y con todos sus movimientos. Nada de quién ha aportado ni de quién debe.
- **Vuestro patrimonio:** tocando la tarjeta del patrimonio en Inicio, su evolución del último año y en qué está, por tipo o por cuenta.
- **Notas y etiquetas** en cada movimiento, con la pantalla Etiquetas y etiquetar en lote desde el buscador.
- **Recibos y suscripciones:** desde *Próximos cargos* → *Ver todos los recibos*; lo que sube de precio, lo nuevo y lo que parece cancelado.
- **Avisos inteligentes** (*Ajustes* → *Avisos*): gasto fuera de lo normal, cargo repetido, recibo más caro, saldo previsto en negativo, presupuestos y nómina, como mucho 3 al día.
- **Widgets** «Este mes», «Cuentas» y «Cartera» para la pantalla de inicio del móvil.
- **Buzón cifrado:** para sincronizar sin estar juntos, desplegarlo en Cloudflare (*Workers & Pages* → *Import a repository* → `conjunta`, carpeta `buzon`) y pegar la dirección en *Ajustes* → *Sincronizar* → *Por internet*.

**La versión 3, que es lo último** (el detalle, en *Versión 3* de [`docs/PLAN.md`](docs/PLAN.md)):

- **Cada pantalla a tu gusto.** *Ajustes* → *Apariencia* → *Qué se ve en cada pantalla*: en Inicio, Movimientos, Cartera y la pantalla de una cuenta se elige qué tarjetas salen y en qué orden, y con qué pestaña abre la app. Cada móvil guarda lo suyo; al final de cada pantalla, *Personalizar* lleva directo.
- **Las cifras del banco, las de verdad.** Solo cuentan los movimientos ya apuntados (los pendientes no). Si el banco da el código del comercio o el de la operación, la categoría sale de ahí; una compra de valores es inversión aunque no tenga concepto. Una devolución resta del gasto en vez de contar como ingreso. Y la pantalla de una cuenta avisa si el saldo del banco no cuadra con la suma de sus movimientos.
- **Leer ahora** en la pantalla de una cuenta lee solo esa cuenta.

**Inversiones al céntimo, que es lo último** (el detalle, en *Después de la versión 2 · Inversiones al céntimo* de [`docs/PLAN.md`](docs/PLAN.md)):

- **Lo que Trade Republic invierte es inversión, no gasto.** Una salida de Trade Republic que encaja con un plan suma participaciones a su ETF sin tocar nada. Con Trade Republic también se paga, así que las demás salidas son un gasto hasta que se marcan como inversión en el detalle del movimiento (y entonces se les elige el ETF en Cartera). Quien no pague nunca con ella puede decirlo en la pantalla de la cuenta, *Para qué se usa* → *Solo para invertir*: todas sus salidas pasan a ser inversión.
- **La inversión no es un gasto.** Es dinero que pasa del efectivo a la cartera: no cuenta en los gastos ni baja el ahorro, y en las listas va sin color y dice *pasa a la cartera*. Una venta marcada como inversión es el camino contrario y no cuenta como ingreso.
- **Las transferencias entre vuestras cuentas no cuentan.** Una salida en una cuenta y una entrada del mismo importe en otra, a tres días o menos sin contar el fin de semana, son un traspaso: ni gasto ni ingreso en ninguna vista.
- **Cuadrar con Trade Republic.** Las participaciones que la app deduce de un importe y un precio de cierre son una estimación. En *Cartera* → *Cuadrar* se copian las que enseña Trade Republic (y, si se quiere, el precio medio de compra): desde ese día son las de verdad y la posición deja de ir marcada como estimada hasta la siguiente compra.
- **Cada ETF, desde su fecha.** Las compras de un ETF cuentan desde el día de sus participaciones de partida, no desde la fecha más reciente de toda la cartera.
- **Cómo va la bolsa.** Tarjeta en Cartera y en Inicio con lo que la bolsa ha hecho ganar o perder hoy, en la semana, el mes, tres meses, el año y desde el principio: en euros, en porcentaje y ETF a ETF. Lo que se aporta no cuenta como ganancia.

**La versión 2** (el detalle, en *Versión 2* de [`docs/PLAN.md`](docs/PLAN.md)):

- **Inicio**: dos tarjetas que cuentan lo importante del mes (*Destacado* y *Próximos cargos*, con el saldo previsto y el aviso de una cuenta que se quedaría en negativo), la *Cuenta conjunta* (quién pone qué), los *Objetivos* de ahorro, tirar para actualizar, lo frescos que están los datos, los primeros pasos y el ojo que oculta los importes.
- **Cuentas**: cada cuenta tiene su pantalla (se abre tocándola en Inicio) con el saldo de los últimos 90 días, lo que entra y sale en el mes, sus movimientos, el permiso y *Reconectar*.
- **Movimientos**: el detalle de cada movimiento con el porqué de su categoría, reglas con el comercio viendo antes qué cambia, la bandeja *Por revisar*, del análisis a los movimientos y el resumen del año.
- **Cartera**: la pestaña reordenada, la pantalla de cada ETF, lo que cuesta al año y la cuenta de «¿Y si sigo así?».
- **Ajustes**: un menú con el estado de cada cosa, tema claro u oscuro y *Apariencia*.

**Lo primero**

- **Instalar la versión nueva en los dos móviles**: la base de datos pasa a la versión 7 (notas y ajustes compartidos preparados, y lo que dice el banco de cada movimiento; la 6 trajo los cuadres con Trade Republic y para qué se usa cada cuenta; la 5 trajo los objetivos de ahorro, los acuerdos de la pareja y las fotos diarias que viajan) y, hasta que los dos la tengan, no se pasan cambios. No se pierde nada: cada uno sigue dejando su bloque en el buzón.
- **Buzón cifrado**: jorge lo despliega en su Cloudflare (paso 11 de `docs/PLAN.md`, unos minutos) y dice la dirección `https://cartera-conjunta-buzon.….workers.dev`. Esa dirección va en `URL_BUZON` (`app/.../sincronizacion/BuzonApp.kt`); hasta entonces la app sincroniza solo estando juntos. Después, probarlo con los dos móviles reales.
- **Meter en Cartera los ETF y las participaciones de partida de jorge** (él tiene los datos; no van en el repo): *Cartera* → *Gestión* → *Participaciones de partida* → *Importar los datos de partida*, con el archivo que Claude le dio en el chat. Después, elegir el ETF de sus dos planes semanales de Trade Republic, que se detectan como planes de cualquier día y salen arriba de la pestaña. Y, una vez, *Cartera* → *Cuadrar* con las participaciones que enseña Trade Republic: a partir de ahí cada compra suma sola y basta con cuadrar de vez en cuando.
- **Marcar como inversión las compras sueltas de ETF** (las que no son de un plan): llegan sin concepto y la app no las distingue de un pago con tarjeta. Se cambia la categoría a *Inversión* en el detalle del movimiento y se le elige el ETF en Cartera.
- **nerea**: instalar la APK, crear su aplicación de Enable Banking, importar su `.pem`, emparejar los móviles y conectar su Trade Republic. Los *Primeros pasos* de Inicio la llevan por orden.

**Sin probar en un móvil real** (todo lo de la versión 2 y lo de las inversiones está probado con Robolectric y mirado en capturas, no en un móvil):

- Emparejar por Bluetooth con los dos móviles reales. Si falla, la pantalla enseña un código: con él se sabe qué pasa.
- Qué mandan de verdad Ibercaja y Trade Republic en el código de comercio y el de operación (puede que Trade Republic no mande ninguno; entonces todo sigue como antes) y si el aviso de saldo que no cuadra salta sin motivo.
- La migración a las versiones 7 y 8 sobre los datos de verdad.
- La migración a la versión 6 sobre los datos de verdad, y que los cuadres y el uso de cada cuenta viajan entre los dos móviles.
- Las inversiones con movimientos reales de Trade Republic: que la fecha con la que el banco apunta una compra no caiga después del día en que se cuadró (se contaría dos veces hasta el siguiente cuadre) y cuánto se separan las participaciones estimadas de las de verdad.
- *Cómo va la bolsa* con un año de precios reales: las capturas solo tienen unos ocho meses inventados.
- La migración de la base de datos a la versión 5 sobre los datos de verdad, y que los objetivos, los acuerdos de la cuenta conjunta (palabras, reparto y lo asignado a mano) y las fotos diarias viajan entre los dos móviles.
- El tema elegido en *Apariencia*: el arranque en frío y las pantallas del sistema (huella, selector de archivos) siguen el tema del móvil.
- Tirar para actualizar con bancos reales (las esperas de 45 s y 20 s) y la línea de frescura.
- La hoja del detalle de un movimiento y los diálogos con campos de texto (alias, pegar la dirección de vuelta, añadir ETF, plan, precio a mano, palabra nueva): en las pruebas no llegan a abrirse o solo se fotografían.
- *Próximos cargos* y *Destacado* con movimientos reales: si reconocen bien los recibos y no dan falsos avisos de saldo en negativo. Con Trade Republic sin CSV los movimientos llegan sin concepto.
- *Cuenta conjunta* con los textos reales de las transferencias: puede hacer falta añadir palabras propias en *Cómo se reconocen*.
- El rendimiento de Inicio con un año de movimientos reales, y las tarjetas con textos largos de banco.
- Sigue pendiente de la tanda anterior: la wifi de casa, los avisos con el móvil bloqueado y que tras la v1.0.5x desaparecen los duplicados de Trade Republic.

**Por decidir, de jorge**

- Cómo se reparte el dinero de la cuenta conjunta entre las vistas personales (ahora la conjunta va entera en su vista y en la total).
- Si las palabras propias y el reparto acordado de la *Cuenta conjunta* deben viajar al otro móvil (hoy cada uno los pone en el suyo).
- En la vista conjunta, «Este mes» cuenta como ingreso la transferencia de quien la manda desde una cuenta que no está en la app (no se empareja como traspaso), y no la del otro.

**Conocido y sin arreglar**: la tarjeta *Cómo va la bolsa* de Inicio no lleva la marca de «estimado» (la de Cartera sí); cuando un periodo empieza después de su principio porque aún no había cartera, el porcentaje de cada ETF es el de su precio en el periodo entero y los euros, desde que se tenía (la pantalla lo dice); una compra con el ETF puesto a mano pierde esa asignación si el banco corrige la fecha de su movimiento (pasa a otro identificador); si una ventana de lectura no cabe nunca en 30 páginas, esa cuenta reintenta en cada pasada; `tr_trades` no guarda la hora de cada operación; los cargos de una vez al año no se prevén en *Próximos cargos*; *Leer ahora* en una cuenta lee todas.

## Mantenimiento

| Cuándo | Quién | Qué hacer |
| --- | --- | --- |
| Cada 90 días | Cada uno | Renovar el permiso de su Trade Republic cuando la app avise: tocar la cuenta en *Inicio* → *Reconectar* |
| Cada 180 días | jorge | Renovar el permiso de la Ibercaja conjunta igual. Los movimientos llegan al otro móvil por el buzón; la sesión nueva, solo si sincronizáis estando juntos (no es obligatorio) |
| Cada mes | Uno de los dos | *Ajustes* → *Copias de los datos* → *Exportar datos* y guardar el archivo fuera del móvil |
| Cada año (o al caducar) | jorge | Renovar el token de EODHD y pegarlo en *Ajustes* → *Precios de los ETF* |
| Cada mes | Claude o jorge | Revisar y fusionar el PR de Dependabot si CI está en verde |

### Si se pierde o se cambia un móvil

1. En el panel de Enable Banking, el dueño de cada clave genera una clave nueva para su aplicación y descarga el `.pem`.
2. En el móvil nuevo: instalar la APK, primer arranque, importar la clave nueva y emparejar con el otro móvil (o restaurar la última exportación).
3. Volver a conectar los bancos de esa persona desde *Inicio* → *Cuentas* → *Gestionar*.

### Claves y direcciones

- **Firma de la APK:** copia en `Documents\conjunta-firma` del PC de jorge y como secretos `ANDROID_KEYSTORE_*` de GitHub Actions. Sin ella no se puede publicar una actualización que se instale encima: guardarla en un gestor de contraseñas o un USB.
- **Enable Banking:** una aplicación por persona en modo *Production* restringido, con las *Redirect URLs* `https://localhost/vuelta` y `https://jorgemuniesa-sketch.github.io/conjunta-legal/vuelta.html`.
- **Buzón cifrado:** Cloudflare Worker `cartera-conjunta-buzon` en la cuenta de Cloudflare de jorge, desplegado desde la carpeta `buzon/` de este repo. Solo guarda bloques cifrados; su dirección no es secreta.
- **Páginas públicas** (privacidad, condiciones y vuelta del banco): repositorio público [`conjunta-legal`](https://github.com/jorgemuniesa-sketch/conjunta-legal), servido con GitHub Pages. No contiene datos.
- **Ninguna clave va nunca en el código, en GitHub ni por chat**: el `.pem` y el token se importan en *Ajustes* (*Claves de los bancos* y *Precios de los ETF*) y viajan al otro móvil solo por el emparejamiento cifrado.
