#!/usr/bin/env bash
# Prueba de humo con el enrutado real de Cloudflare: archivos estáticos, _headers,
# run_worker_first y una D1 local recién migrada. Las pruebas de Vitest llaman al Worker
# directamente y no pasan por ese enrutado, así que esto lo cubre.
set -euo pipefail

PORT="${PORT:-8788}"
BASE="http://127.0.0.1:${PORT}"
DIR="$(mktemp -d)"
LOG="${DIR}/dev.log"
WRANGLER=./node_modules/.bin/wrangler
PID=""

cleanup() {
  if [[ -n "${PID}" ]]; then kill "${PID}" 2>/dev/null || true; wait "${PID}" 2>/dev/null || true; fi
  rm -rf "${DIR}"
}
trap cleanup EXIT

fallo() {
  echo "✘ $1" >&2
  echo "--- registro de wrangler dev ---" >&2
  cat "${LOG}" >&2 || true
  exit 1
}

pedir() { curl -s --noproxy '*' "$@"; }

"${WRANGLER}" d1 migrations apply DB --local --persist-to "${DIR}/estado" > "${DIR}/migraciones.log" 2>&1 \
  || { cat "${DIR}/migraciones.log" >&2; exit 1; }
"${WRANGLER}" dev --ip 127.0.0.1 --port "${PORT}" --persist-to "${DIR}/estado" > "${LOG}" 2>&1 &
PID=$!

for _ in $(seq 1 60); do
  pedir -o /dev/null "${BASE}/" && break
  sleep 1
done
pedir -o /dev/null "${BASE}/" || fallo "wrangler dev no arrancó"

# Un móvil que abre /api/health navega con Sec-Fetch-Mode: navigate y debe recibir JSON, no la app.
NAVEGAR=(-H "Sec-Fetch-Mode: navigate" -H "Accept: text/html")

salud="$(pedir "${NAVEGAR[@]}" "${BASE}/api/health")"
[[ "${salud}" == '{"ok":true,"db":true,"schema":"'*'.sql"}' ]] || fallo "/api/health devolvió: ${salud}"

estado="$(pedir "${NAVEGAR[@]}" -o /dev/null -w '%{http_code} %{content_type}' "${BASE}/api/no-existe")"
[[ "${estado}" == "404 application/json"* ]] || fallo "/api/no-existe devolvió: ${estado}"

for ruta in / /cuentas/123; do
  cabeceras="$(pedir "${NAVEGAR[@]}" -D - -o "${DIR}/pagina.html" "${BASE}${ruta}")"
  grep -q "<title>Cartera conjunta</title>" "${DIR}/pagina.html" || fallo "${ruta} no sirve la app"
  grep -qi "^content-security-policy: default-src 'self'" <<< "${cabeceras}" || fallo "${ruta} no lleva la CSP"
done

estado="$(pedir -o /dev/null -w '%{http_code} %{content_type}' "${BASE}/app.js")"
[[ "${estado}" == "200 "*javascript* ]] || fallo "/app.js devolvió: ${estado}"

echo "✓ Prueba de humo superada"
