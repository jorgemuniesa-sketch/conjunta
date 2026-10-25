#!/bin/bash
# Gradle sin conexión para «Tester visual», con el paquete de /opt/android-dev (el mismo que usa Cartera conjunta).
# Uso, desde cualquier carpeta:  tester-visual/herramientas/gradle-local.sh <tareas y opciones de Gradle>
# Comparte el cerrojo con el gradle-local.sh de Cartera conjunta: si otro Gradle está en marcha, espera su turno.
BASE=/opt/android-dev
export GRADLE_USER_HOME="$BASE/gradle-home"
export ANDROID_HOME="$BASE/sdk"
export ANDROID_SDK_ROOT="$BASE/sdk"
export JAVA_HOME="$BASE/jdk"
export PATH="$JAVA_HOME/bin:$PATH"
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS JDK_JAVA_OPTIONS

RAIZ="$(cd "$(dirname "$0")/.." && pwd)"
cd "$RAIZ" || exit 2

VERSION=$(sed -n 's|.*/gradle-\([0-9.]*\)-bin\.zip.*|\1|p' gradle/wrapper/gradle-wrapper.properties 2>/dev/null)
GRADLE=$(ls -d "$GRADLE_USER_HOME"/wrapper/dists/gradle-"${VERSION:-*}"-bin/*/gradle-*/bin/gradle 2>/dev/null | head -n 1)
if [ -z "$GRADLE" ]; then
  echo "gradle-local: no está Gradle ${VERSION:-} en $GRADLE_USER_HOME/wrapper/dists" >&2
  exit 2
fi

exec 9>"$BASE/.lock"
if ! flock -n 9; then
  echo "gradle-local: hay otro Gradle en marcha; esperando turno…" >&2
  flock 9
fi
"$GRADLE" --offline "$@"
