# Cartera conjunta

App web privada (PWA) para dos personas: cartera de ETF, cuentas de Ibercaja y Trade Republic, ingresos, gastos y avisos. Un solo Worker de Cloudflare sirve la interfaz y la API, con D1 como base de datos.

La especificación es `docs/PLAN.md`. Léelo antes de cambiar nada: las fases, el modelo de datos y las reglas de cálculo de dinero de ese archivo mandan sobre cualquier otra idea.

## Reglas fijas

- La interfaz está en español. El código es TypeScript estricto, con pocas dependencias y ninguna que necesite el `crypto` de Node.
- Una fase por PR, siempre con pruebas. Nada se fusiona con CI en rojo.
- Nunca pedir, mostrar, registrar en logs ni guardar en el repo claves, tokens, contraseñas ni el PIN de Trade Republic. Los secretos solo se leen de `env` dentro del Worker, y el JWT de Enable Banking nunca llega al navegador.
- Nunca usar pytr ni APIs privadas de Trade Republic, ni Yahoo Finance.
- Datos de prueba siempre inventados. Ningún dato real de los usuarios entra en el repo.
- Todo cálculo de dinero sigue el apartado *Modelo de datos y reglas* de `docs/PLAN.md`.
- Cada tarea programada se puede repetir sin duplicar nada, recupera los días perdidos, gasta poca CPU y no pasa de 50 consultas a D1 ni de 50 peticiones externas por ejecución.
- Si algo del plan no encaja con lo que se encuentre, se elige lo más simple que cumpla los criterios de la fase y se explica en el PR.

## Cómo se trabaja

- Rama por fase (`fase-N-tema`) y un PR por fase contra `main`. El dueño del repo autorizó a Claude a abrir y fusionar sus propios PR cuando CI está en verde.
- Cloudflare despliega solo cada fusión a `main` con `npm run deploy` (Workers Builds).
- Antes de subir: `npm run check` (tipos, lint y pruebas).

## Comandos

| Comando | Qué hace |
| --- | --- |
| `npm run dev` | Worker y web en local con D1 local (compila la interfaz antes) |
| `npm run check` | Tipos, lint y pruebas |
| `npm test` | Pruebas con Vitest dentro del runtime de Workers |
| `npm run types` | Regenera `worker-configuration.d.ts`; obligatorio tras tocar `wrangler.jsonc` (CI lo comprueba) |
| `npx wrangler d1 migrations create DB nombre` | Nueva migración en `migrations/` |
| `npx wrangler d1 migrations apply DB --local` | Aplica migraciones a la D1 local |
| `npm run deploy` | Lo que ejecuta Cloudflare: crea la D1 si falta, aplica migraciones y despliega |

## Estructura

- `src/`: el Worker. `index.ts` reparte entre la API (`/api/*`) y los archivos estáticos; `http.ts` tiene las respuestas JSON.
- `web/`: la interfaz en TypeScript. esbuild la compila a `public/app.js` (no se sube a git; `wrangler dev` y `wrangler deploy` la compilan solos).
- `public/`: archivos estáticos. `_headers` pone CSP y cabeceras de seguridad.
- `migrations/`: SQL de D1, numerado. Nunca se edita una migración ya fusionada; se añade otra.
- `test/`: pruebas. Cada archivo arranca con las migraciones aplicadas a una D1 vacía.

## Notas técnicas

- Nombre del Worker: `cartera-conjunta`. Base D1: `cartera`, sin `database_id` en `wrangler.jsonc`; Wrangler la busca por nombre.
- Las respuestas de `/api` llevan `cache-control: no-store`. La interfaz envía `X-Requested-With` para que Access conteste 401 y no una redirección.
- Horarios de los crons en UTC (ver `wrangler.jsonc` y el plan). Fechas de negocio en `YYYY-MM-DD` hora de Madrid.
- Versiones fijadas a propósito: `vitest` 4.1.x por `@cloudflare/vitest-plugin`, y `typescript` < 6.1 por `typescript-eslint`.
- npm 10 (el de Node 22) falla al añadir dependencias en este proyecto (`Cannot read properties of null (reading 'edgesOut')`). Para añadir o actualizar paquetes usa `npx npm@11 install ...`; `npm ci` funciona con cualquiera.
