#!/bin/bash
# Baja el paquete de la caché (borrador de release «herramientas-cache») y lo deja montado en /opt/android-dev.
# Uso: /opt/android-dev/descargar-paquete.sh   (necesita `gh` con acceso al repo)
# Las partes se bajan a /opt/android-dev/descarga y se borran al terminar.
set -euo pipefail
BASE=/opt/android-dev
REPO=jorgemuniesa-sketch/conjunta
DESCARGA="$BASE/descarga"
mkdir -p "$DESCARGA"

echo "Buscando el borrador herramientas-cache…"
gh api "repos/$REPO/releases" --jq '.[] | select(.draft and .tag_name == "herramientas-cache") | .assets[] | "\(.id) \(.name) \(.size)"' > "$DESCARGA/lista.txt"
[ -s "$DESCARGA/lista.txt" ] || { echo "No hay borrador herramientas-cache con archivos" >&2; exit 1; }
cat "$DESCARGA/lista.txt"

while read -r id nombre tamano; do
  destino="$DESCARGA/$nombre"
  if [ -f "$destino" ] && [ "$(stat -c %s "$destino")" = "$tamano" ]; then
    echo "$nombre ya está"
    continue
  fi
  echo "Bajando $nombre ($tamano bytes)…"
  gh api -H "Accept: application/octet-stream" "repos/$REPO/releases/assets/$id" > "$destino"
  [ "$(stat -c %s "$destino")" = "$tamano" ] || { echo "$nombre ha llegado incompleto" >&2; exit 1; }
done < "$DESCARGA/lista.txt"

echo "Descomprimiendo…"
rm -rf "$BASE/paquete" && mkdir -p "$BASE/paquete"
cat "$DESCARGA"/cache-dev.tar.gz.parte-* | tar -xzf - -C "$BASE/paquete"

echo "Colocando…"
mkdir -p "$BASE/gradle-home/caches" "$HOME/.m2"
rm -rf "$BASE/gradle-home/caches/modules-2" "$BASE/gradle-home/wrapper" "$BASE/sdk" "$BASE/jdk"
mv "$BASE/paquete/gradle-home/modules-2" "$BASE/gradle-home/caches/modules-2"
mv "$BASE/paquete/gradle-home/wrapper" "$BASE/gradle-home/wrapper"
mv "$BASE/paquete/sdk" "$BASE/sdk"
mv "$BASE/paquete/jdk" "$BASE/jdk"
if [ -d "$BASE/paquete/m2/repository" ]; then
  mkdir -p "$HOME/.m2/repository"
  cp -a "$BASE/paquete/m2/repository/." "$HOME/.m2/repository/"
fi
rm -rf "$BASE/paquete" "$DESCARGA"/cache-dev.tar.gz.parte-*
du -sh "$BASE/gradle-home/caches/modules-2" "$BASE/gradle-home/wrapper" "$BASE/sdk" "$BASE/jdk" "$HOME/.m2/repository"
echo "Hecho."
