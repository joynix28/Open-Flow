#!/usr/bin/env bash
# Ajoute des fichiers à la version du même nom, en la créant au besoin.
# Android et ordinateurs publient chacun de leur côté : un fichier déjà en ligne n'est jamais remplacé.
# Usage : tools/publish.sh <version> <fichiers…>
set -euo pipefail
V="$1"; shift
# Rien ne part en ligne sans « [publier] » dans le message du commit (ou un lancement à la main).
if [[ "${GITHUB_EVENT_NAME:-}" == push && "${MSG-[publier]}" != *"[publier]"* ]]; then echo "essai : rien n'est publié"; exit 0; fi
if ! gh release view "v$V" > /dev/null 2>&1; then
  awk -v v="$V" '$0 ~ "^## " { on = ($2 == v); next } on' CHANGELOG.md > /tmp/notes.md
  gh release create "v$V" --target "$GITHUB_SHA" --title "Open Flow $V" --notes-file /tmp/notes.md $([[ "$V" == *-* ]] && echo --prerelease) || sleep 5
fi
there="$(gh release view "v$V" --json assets --jq '.assets[].name')"
for f in "$@"; do
  if grep -qxF "$(basename "$f")" <<< "$there"; then echo "déjà en ligne : $f"; else gh release upload "v$V" "$f"; fi
done
