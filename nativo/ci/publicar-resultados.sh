#!/usr/bin/env bash
# Guarda os resultados dos testes num ramo à parte (ci/resultados-nativo).
set -e
cd "$1"
git init -q
git config user.name "github-actions"
git config user.email "github-actions@users.noreply.github.com"
git add -A
git commit -qm "Resultados da compilação ${GITHUB_RUN_NUMBER}"
git push -qf "https://x-access-token:${GH_TOKEN}@github.com/${GITHUB_REPOSITORY}.git" HEAD:refs/heads/ci/resultados-nativo
