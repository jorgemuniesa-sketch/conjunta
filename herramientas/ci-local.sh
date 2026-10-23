#!/bin/bash
# Lo mismo que el trabajo `check` de .github/workflows/ci.yml, sin conexión y con gradle-local.sh: pásalo antes de
# abrir un PR. Si cambias los pasos de uno, cambia los del otro.
#
# Uso, desde el repo o un worktree:
#   herramientas/ci-local.sh
# La prueba de estabilidad (todas las pantallas; ESTABILIDAD=1) se pasa, como en CI, si la rama cambia lo que pintan
# las pantallas respecto a main (.github/scripts/cambia_la_app.sh; también lo que aún no está en un commit).
# ESTABILIDAD=1 la pasa siempre y ESTABILIDAD=0 nunca.
# Devuelve el código de salida del primer paso que falle.
set -u

AQUI=$(cd "$(dirname "$0")" && pwd)
GRADLE_LOCAL="$AQUI/gradle-local.sh"
export LC_ALL=C.utf8 LANG=C.utf8

RAIZ=$(git rev-parse --show-toplevel 2>/dev/null) || { echo "ci-local: aquí no hay un repo de git" >&2; exit 2; }
cd "$RAIZ" || exit 2

paso() {
  local nombre=$1
  shift
  echo "== ci-local: $nombre"
  "$@" || { local codigo=$?; echo "== ci-local: falló «$nombre» (código $codigo)" >&2; exit "$codigo"; }
}

# ¿Cambia lo que pintan las pantallas? Como en CI, comparado con main; si no se puede saber, sí (lo seguro).
estabilidad="${ESTABILIDAD:-}"
if [ -z "$estabilidad" ]; then
  base=$(git merge-base HEAD origin/main 2>/dev/null || git merge-base HEAD main 2>/dev/null)
  if [ "$(bash .github/scripts/cambia_la_app.sh "$base" --trabajo)" = "app=no" ]; then
    estabilidad=0
  else
    estabilidad=1
  fi
fi

# Pasos de `check`, en el mismo orden. En una sola llamada a Gradle (con el candado de gradle-local.sh, otra llamada
# esperaría su turno entre paso y paso): Gradle para en el primero que falla, como CI.
paso "pruebas, lint y compilaciones" env -u ESTABILIDAD bash "$GRADLE_LOCAL" \
  :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease --console=plain

if [ "$estabilidad" = "1" ]; then
  paso "prueba de estabilidad" env ESTABILIDAD=1 bash "$GRADLE_LOCAL" \
    :app:testDebugUnitTest --tests 'es.carteraconjunta.app.estabilidad.EstabilidadTest' --console=plain
else
  echo "== ci-local: la rama no cambia lo que pintan las pantallas: sin prueba de estabilidad (como en CI)"
fi
echo "== ci-local: todo en verde"
