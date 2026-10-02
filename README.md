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
| Buzón cifrado para sincronizar por internet | Servicio hecho (`buzon/`); falta desplegarlo en Cloudflare y que la app lo use |

## Instalación y actualizaciones

Cada fusión a `main` publica una APK firmada en *Releases* (`cartera-conjunta-1.0.N.apk`). Se instala encima de la anterior sin perder nada: desde el móvil (con acceso al repo), pasándola por Quick Share o con `adb install -r` desde un PC.

### Seguir solo desde el móvil

1. Abre Claude (app o claude.ai) → pestaña **Code** → repositorio `jorgemuniesa-sketch/conjunta`, y pide la mejora. Claude trabaja en una rama, abre el PR y lo fusiona cuando el CI está en verde: no hace falta ningún PC, GitHub compila y prueba.
2. Al fusionar, GitHub publica la APK nueva en *Releases* en unos 12 minutos.
3. En el móvil, sin PC: abre en Chrome (con tu cuenta de GitHub iniciada, porque el repo es privado) `https://github.com/jorgemuniesa-sketch/conjunta/releases/latest` → *Assets* → `cartera-conjunta-1.0.N.apk` → *Descargar* → abre la descarga → *Actualizar*. Se instala encima y no se pierde nada.
   - La primera vez Android pide permiso para instalar apps desde Chrome: *Ajustes* → *Permitir desde esta fuente*. Solo una vez.
   - Si dice que la app no se ha instalado por un conflicto de firma, esa APK no salió de *Releases* (por ejemplo, una compilada en un PC): no la instales encima.
4. A tu pareja se la pasas por Quick Share.

Prompt para empezar una sesión desde el móvil:

```text
Lee CLAUDE.md, docs/PLAN.md y la sección "Siguiente sesión" del README. Quiero: DESCRIBE_LA_MEJORA.
Trabaja en una rama, abre el PR y fusiónalo cuando el CI esté en verde. No me pidas claves. Si tienes una duda, pregúntame.
```

## Siguiente sesión (pendiente a 2 de octubre de 2026)

- **Buzón cifrado**: jorge lo despliega en su Cloudflare (paso 11 de `docs/PLAN.md`, un par de minutos) y le dice a Claude la dirección `https://cartera-conjunta-buzon.….workers.dev`; Claude termina la parte de la app.
- **Meter en Cartera los ETF y las participaciones de partida de jorge** (él tiene los datos; no van en el repo) y elegir el ETF de sus dos planes semanales de Trade Republic, que ahora se detectan como planes de cualquier día.
- **nerea**: instalar la APK, crear su aplicación de Enable Banking, importar su `.pem`, emparejar los móviles y conectar su Trade Republic.
- **Comprobar con datos reales** que tras la v1.0.5x desaparecen los duplicados de Trade Republic (la app los repara sola al arrancar).

## Mantenimiento

| Cuándo | Quién | Qué hacer |
| --- | --- | --- |
| Cada 90 días | Cada uno | Renovar el permiso de su Trade Republic: *Cuentas* → *Reconectar* cuando la app avise |
| Cada 180 días | jorge | Renovar el permiso de la Ibercaja conjunta igual, y sincronizar con el otro móvil |
| Cada mes | Uno de los dos | *Ajustes* → *Exportar datos* y guardar el archivo fuera del móvil |
| Cada año (o al caducar) | jorge | Renovar el token de EODHD y pegarlo en *Ajustes* → *Precios* |
| Cada mes | Claude o jorge | Revisar y fusionar el PR de Dependabot si CI está en verde |

### Si se pierde o se cambia un móvil

1. En el panel de Enable Banking, el dueño de cada clave genera una clave nueva para su aplicación y descarga el `.pem`.
2. En el móvil nuevo: instalar la APK, primer arranque, importar la clave nueva y emparejar con el otro móvil (o restaurar la última exportación).
3. Volver a conectar los bancos de esa persona desde *Cuentas*.

### Claves y direcciones

- **Firma de la APK:** copia en `Documents\conjunta-firma` del PC de jorge y como secretos `ANDROID_KEYSTORE_*` de GitHub Actions. Sin ella no se puede publicar una actualización que se instale encima: guardarla en un gestor de contraseñas o un USB.
- **Enable Banking:** una aplicación por persona en modo *Production* restringido, con las *Redirect URLs* `https://localhost/vuelta` y `https://jorgemuniesa-sketch.github.io/conjunta-legal/vuelta.html`.
- **Buzón cifrado:** Cloudflare Worker `cartera-conjunta-buzon` en la cuenta de Cloudflare de jorge, desplegado desde la carpeta `buzon/` de este repo. Solo guarda bloques cifrados; su dirección no es secreta.
- **Páginas públicas** (privacidad, condiciones y vuelta del banco): repositorio público [`conjunta-legal`](https://github.com/jorgemuniesa-sketch/conjunta-legal), servido con GitHub Pages. No contiene datos.
- **Ninguna clave va nunca en el código, en GitHub ni por chat**: el `.pem` y el token se importan en *Ajustes* y viajan al otro móvil solo por el emparejamiento cifrado.
