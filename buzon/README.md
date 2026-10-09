# Buzón cifrado

El servicio por el que los dos móviles de Cartera conjunta se pasan los cambios sin tener que coincidir. Es un Cloudflare Worker con un Durable Object; cabe de sobra en el plan gratuito.

No puede leer nada: cada móvil sube un único bloque cifrado con una clave que no sale de los móviles, y el servicio lo guarda hasta que el otro lo baja o el mismo móvil sube otro encima. Las reglas completas están en `docs/PLAN.md`, apartado *Buzón cifrado*.

## Qué hace

| Petición | Qué hace |
| --- | --- |
| `PUT /v1/buzones/{id}/{a\|b}` | Guarda el bloque de ese hueco, sustituyendo el anterior. La primera subida crea el buzón |
| `GET /v1/buzones/{id}/{a\|b}` | Devuelve el bloque. Con `If-None-Match` y la etiqueta de la última vez, responde 304 si no ha cambiado |
| `DELETE /v1/buzones/{id}` | Borra el buzón entero |
| `GET /` | Dice que el servicio está en marcha y dónde va su dirección en la app |

Todas menos la última piden `Authorization: Bearer {token}`. Todas las respuestas llevan `X-Buzon-Servicio: cartera-conjunta` y `X-Buzon-Version: 1`: con eso la app reconoce el buzón al probar una dirección, antes de guardarla, sin enseñarle nada. El identificador y el token son 32 bytes en Base64 para URL que los móviles derivan de su clave de emparejamiento. El servicio guarda un resumen SHA-256 del token, no el token.

| Respuesta | Significa |
| --- | --- |
| 401 | Falta el token o no es el del buzón |
| 404 | El hueco está vacío o el buzón no existe |
| 413 | El bloque pasa del tamaño máximo |
| 507 | No caben más buzones |

Límites (se cambian en `wrangler.jsonc`): bloques de 8 MB, 8 buzones a la vez y borrado de los buzones sin uso en 90 días. No escribe logs.

## Archivos

- `src/servicio.mjs`: todo lo que decide el servicio, sin nada de Cloudflare.
- `src/almacen.mjs`: lo que se guarda, sobre SQLite.
- `src/index.mjs`: el enganche con Cloudflare (Worker y Durable Object).
- `test/`: las pruebas. No hay dependencias que instalar.

## Probar

```sh
node --test test/servicio.test.mjs
```

Con Node 22.5 o posterior corre contra el servicio en memoria. Para probarlo en el motor de Cloudflare, como hace CI:

```sh
npx wrangler@4 dev
BUZON_URL=http://127.0.0.1:8787 node --test test/servicio.test.mjs
```

## Desplegar

Una vez, en el panel de Cloudflare: *Workers & Pages* → *Create application* → *Import a repository* → este repositorio, con el nombre `cartera-conjunta-buzon` y el directorio raíz (*Root directory*) `buzon`, y *Save and Deploy*. Desde entonces Cloudflare lo despliega solo en cada fusión a `main`. No hay que crear bases de datos ni copiar claves.

La dirección que da Cloudflare (`https://cartera-conjunta-buzon.<subdominio>.workers.dev`) se pone en la app, en *Ajustes* → *Sincronizar* → *Por internet* → *Añadir la dirección*, en uno de los dos móviles: viaja sola al otro la siguiente vez que se sincronizan estando juntos o en la wifi de casa. No es secreta: sin el token, que sale de la clave de emparejamiento, el servicio no deja leer ni escribir nada. Abierta en el navegador, dice que el buzón está en marcha.
