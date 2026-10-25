#!/usr/bin/env bash
# La clave de la caché de Robolectric (las versiones de Android que descarga en ~/.m2/repository/org/robolectric): su
# versión en gradle/libs.versions.toml y los SDK que piden las pruebas con @Config(sdk = [...]). Si cambia cualquiera de
# las dos, la clave es otra y se guarda de nuevo. Escribe `clave=...` para $GITHUB_OUTPUT.
set -uo pipefail
version=$(sed -n 's/^robolectric *= *"\([^"]*\)".*/\1/p' gradle/libs.versions.toml | head -n 1)
sdks=$(grep -rhoE 'sdk *= *\[[0-9, ]+\]' app/src/test 2>/dev/null | grep -oE '[0-9]+' | sort -un | paste -sd- -)
echo "clave=robolectric-${version:-sin-version}-sdk-${sdks:-ninguno}"
