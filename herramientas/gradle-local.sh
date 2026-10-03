#!/bin/bash
# Gradle sin conexión para «Cartera conjunta», con lo que hay en /opt/android-dev (ver LEEME.md).
# Uso, desde cualquier carpeta del repo o de un worktree:
#   /opt/android-dev/gradle-local.sh <tareas y opciones de Gradle>
# Solo una ejecución a la vez (poca memoria): si otro la está usando, espera su turno.
# Devuelve el código de salida de Gradle.
BASE=/opt/android-dev
export GRADLE_USER_HOME="$BASE/gradle-home"
export ANDROID_HOME="$BASE/sdk"
export ANDROID_SDK_ROOT="$BASE/sdk"
export JAVA_HOME="$BASE/jdk"
export PATH="$JAVA_HOME/bin:$PATH"
# El entorno mete un proxy en todas las JVM: Gradle sin conexión no lo quiere.
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS JDK_JAVA_OPTIONS

RAIZ=$(git rev-parse --show-toplevel 2>/dev/null) || { echo "gradle-local: aquí no hay un repo de git" >&2; exit 2; }
cd "$RAIZ" || exit 2

# La distribución ya descomprimida que pide el wrapper del repo (sin su .zip: no se puede descargar).
VERSION=$(sed -n 's|.*/gradle-\([0-9.]*\)-bin\.zip.*|\1|p' gradle/wrapper/gradle-wrapper.properties 2>/dev/null)
GRADLE=$(ls -d "$GRADLE_USER_HOME"/wrapper/dists/gradle-"${VERSION:-*}"-bin/*/gradle-*/bin/gradle 2>/dev/null | head -n 1)
if [ -z "$GRADLE" ]; then
  echo "gradle-local: no está Gradle ${VERSION:-} en $GRADLE_USER_HOME/wrapper/dists (ver $BASE/LEEME.md)" >&2
  exit 2
fi

exec 9>"$BASE/.lock"
if ! flock -n 9; then
  echo "gradle-local: hay otro Gradle en marcha; esperando turno…" >&2
  flock 9
fi
"$GRADLE" --offline "$@"
