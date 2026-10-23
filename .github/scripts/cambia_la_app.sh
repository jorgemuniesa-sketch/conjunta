#!/usr/bin/env bash
# ¿Hay que pasar la prueba de estabilidad (EstabilidadTest, todas las pantallas)? Escribe `app=si` o `app=no` para
# $GITHUB_OUTPUT. Es `si` si, desde el commit [base] ($1), cambia algo de lo que pintan las pantallas: el código de la
# app y de core, las versiones y la configuración de Gradle (una versión nueva de Compose, por ejemplo) o la propia
# prueba. Si no se puede saber (sin base, o git falla), también `si`: lo seguro.
#
# Uso: cambia_la_app.sh <base>              compara la base con HEAD (CI).
#      cambia_la_app.sh <base> --trabajo    compara la base con la carpeta, también lo que aún no está en un commit
#                                           (herramientas/ci-local.sh).
# Lo usan los dos trabajos de .github/workflows/ci.yml y herramientas/ci-local.sh: si cambias las rutas, cambian en los tres.
set -uo pipefail

RUTAS=(
  app/src/main app/src/debug core/src/main
  gradle app/build.gradle.kts core/build.gradle.kts build.gradle.kts settings.gradle.kts gradle.properties
  app/src/test/java/es/carteraconjunta/app/estabilidad
)

base="${1:-}"
if [ -z "$base" ] || ! git rev-parse --verify -q "${base}^{commit}" >/dev/null 2>&1; then
  echo "app=si"
  exit 0
fi

if [ "${2:-}" = "--trabajo" ]; then
  git diff --quiet "$base" -- "${RUTAS[@]}" 2>/dev/null
  codigo=$?
  if [ "$codigo" -eq 0 ] && [ -n "$(git ls-files --others --exclude-standard -- "${RUTAS[@]}")" ]; then codigo=1; fi
else
  git diff --quiet "$base" HEAD -- "${RUTAS[@]}" 2>/dev/null
  codigo=$?
fi

# 0: nada cambia. 1: algo cambia. Cualquier otro: git falló, y entonces se pasa.
if [ "$codigo" -eq 0 ]; then echo "app=no"; else echo "app=si"; fi
