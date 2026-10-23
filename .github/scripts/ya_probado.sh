#!/usr/bin/env bash
# ¿Lo que acaba de llegar a main es justo lo que su PR probó en verde? Escribe `probado=si` o `probado=no` en
# $GITHUB_OUTPUT y deja el porqué como aviso del trabajo. Con `si`, el trabajo `publicar` de ci.yml se salta las pruebas
# y solo compila y publica la APK firmada.
#
# Es `si` solo si se cumple todo:
#   1. El commit de main ($GITHUB_SHA) es el que dejó la fusión de un PR (su merge_commit_sha): no un push directo.
#   2. El árbol de ese commit (los archivos tal cual) es idéntico al del último commit del PR. Si main había avanzado
#      y la fusión mezcló cosas que el PR no tenía, los árboles difieren.
#   3. Ese último commit del PR tiene una ejecución de este workflow (ci.yml, evento pull_request) con el trabajo
#      `check` en verde. El PR prueba su fusión con main (refs/pull/N/merge); si el árbol de main es el del PR, el PR
#      ya contenía main y esa fusión es el mismo árbol.
# Ante cualquier duda (la API no responde, no hay PR, no hay CI en verde) es `no`: se prueba todo. Nunca falla.
#
# Necesita GH_TOKEN (el GITHUB_TOKEN del propio workflow, con contents, actions y pull-requests de lectura),
# GITHUB_REPOSITORY, GITHUB_SHA y GITHUB_OUTPUT. Para probarlo a mano: GITHUB_OUTPUT=/dev/stdout y los demás a mano.
set -uo pipefail

repo="${GITHUB_REPOSITORY:?}"
sha="${GITHUB_SHA:?}"
salida="${GITHUB_OUTPUT:-/dev/stdout}"

decidir() {
  echo "probado=$1" >> "$salida"
  echo "::notice title=¿Probado en el PR?::$2"
  exit 0
}

arbol=$(git rev-parse "${sha}^{tree}" 2>/dev/null) || decidir no "No se pudo leer el árbol de ${sha}: se prueba todo."

# 1. El PR fusionado que dejó este commit.
pr=$(gh api "repos/${repo}/commits/${sha}/pulls" \
  --jq "[.[] | select(.merged_at != null and .merge_commit_sha == \"${sha}\")][0] | select(. != null) | \"\(.number) \(.head.sha)\"" 2>/dev/null)
if [ -z "$pr" ]; then
  decidir no "${sha} no es la fusión de un PR (o la API no respondió): se prueba todo."
fi
numero=${pr%% *}
cabeza=${pr##* }

# 2. El mismo árbol que el último commit del PR.
arbol_pr=$(gh api "repos/${repo}/git/commits/${cabeza}" --jq '.tree.sha' 2>/dev/null)
if [ -z "$arbol_pr" ]; then
  decidir no "No se pudo leer el árbol del PR #${numero} (${cabeza}): se prueba todo."
fi
if [ "$arbol" != "$arbol_pr" ]; then
  decidir no "Lo fusionado (árbol ${arbol}) no es lo que probó el PR #${numero} (árbol ${arbol_pr}): se prueba todo."
fi

# 3. Una ejecución de ci.yml sobre ese commit, del PR, con `check` en verde (no saltado: un PR en borrador no lo pasa).
ejecuciones=$(gh api "repos/${repo}/actions/workflows/ci.yml/runs?head_sha=${cabeza}&event=pull_request&per_page=30" \
  --jq '.workflow_runs[] | select(.conclusion == "success") | .id' 2>/dev/null)
for id in $ejecuciones; do
  check=$(gh api "repos/${repo}/actions/runs/${id}/jobs" --jq '[.jobs[] | select(.name == "check")][0].conclusion // empty' 2>/dev/null)
  if [ "$check" = "success" ]; then
    decidir si "Lo fusionado es lo que probó el PR #${numero} (${cabeza}, ejecución ${id}): solo se compila y se publica."
  fi
done
decidir no "El PR #${numero} (${cabeza}) no tiene CI en verde: se prueba todo."
