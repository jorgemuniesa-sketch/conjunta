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

## Instalación y actualizaciones

Cada fusión a `main` publica una APK firmada en *Releases*. Se descarga directamente desde GitHub en cada móvil:

1. Abre en Chrome, con tu cuenta de GitHub iniciada (el repositorio es privado): `https://github.com/jorgemuniesa-sketch/conjunta/releases/latest`
2. En *Assets*, toca `cartera-conjunta-1.0.N.apk` para descargarla.
3. Abre la descarga y toca *Instalar* o *Actualizar*. Se instala encima de la anterior y no se pierde nada.

- La primera vez Android pide permiso para instalar apps desde Chrome: *Ajustes* → *Permitir desde esta fuente*. Solo una vez.
- Play Protect puede avisar de que es una app desconocida: es normal en una app propia que no está en la tienda.
- Si dice que la app no se ha instalado por un conflicto de firma, esa APK no salió de *Releases* (por ejemplo, una compilada en un PC): no la instales encima.
- Para descargarla hay que tener acceso al repositorio. A quien no lo tenga se le invita en GitHub, en *Settings* → *Collaborators*.

## Siguiente sesión (pendiente a 2 de octubre de 2026)

- **Buzón cifrado**: jorge lo despliega en su Cloudflare (paso 11 de `docs/PLAN.md`, unos minutos) y dice la dirección `https://cartera-conjunta-buzon.….workers.dev`. Esa dirección va en `URL_BUZON` (`app/.../sincronizacion/BuzonApp.kt`); hasta entonces la app sincroniza solo estando juntos. Después, probarlo con los dos móviles reales.
- **Meter en Cartera los ETF y las participaciones de partida de jorge** (él tiene los datos; no van en el repo): *Cartera* → *Participaciones de partida* → *Importar los datos de partida*, con el archivo que Claude le dio en el chat. Después, elegir el ETF de sus dos planes semanales de Trade Republic, que ahora se detectan como planes de cualquier día.
- **nerea**: instalar la APK, crear su aplicación de Enable Banking, importar su `.pem`, emparejar los móviles y conectar su Trade Republic.
- **Comprobar con datos reales** que tras la v1.0.5x desaparecen los duplicados de Trade Republic (la app los repara sola al arrancar) y si Trade Republic repite páginas con identificadores nuevos.
- **Instalar la versión nueva en los dos móviles**: la base de datos pasa a la versión 3 y, hasta que los dos la tengan, no se pasan cambios por el buzón.
- **De la revisión, por arreglar** (por orden): el emparejado de traspasos puede quedarse con la ejecución de un plan cuando coinciden importes; categorías y compras no coinciden en cuándo un plan está activo (primera y última ejecución); el alias o el titular de una cuenta puede volver atrás si el otro móvil lee el banco antes de recibir el cambio; el valor de la cartera mezcla cierres de días distintos; duplicados si el banco corrige una fecha; una lectura que se queda sin páginas cuenta como leída; la sincronización sola por wifi casi nunca se ejecuta; falta un botón para desemparejar; cálculos en el hilo de la pantalla.
- **Decisiones de jorge** (cambian lo que se ve): qué enseñan las notificaciones con el móvil bloqueado, qué responde Inicio, qué rentabilidad se enseña, la lista de Movimientos arriba, una sola vista recordada en toda la app, cuatro pestañas en vez de cinco.

## Mantenimiento

| Cuándo | Quién | Qué hacer |
| --- | --- | --- |
| Cada 90 días | Cada uno | Renovar el permiso de su Trade Republic: *Inicio* → *Cuentas* → *Gestionar* → *Reconectar* cuando la app avise |
| Cada 180 días | jorge | Renovar el permiso de la Ibercaja conjunta igual. Los movimientos llegan al otro móvil por el buzón; la sesión nueva, solo si sincronizáis estando juntos (no es obligatorio) |
| Cada mes | Uno de los dos | *Ajustes* → *Exportar datos* y guardar el archivo fuera del móvil |
| Cada año (o al caducar) | jorge | Renovar el token de EODHD y pegarlo en *Ajustes* → *Precios* |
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
- **Ninguna clave va nunca en el código, en GitHub ni por chat**: el `.pem` y el token se importan en *Ajustes* y viajan al otro móvil solo por el emparejamiento cifrado.
