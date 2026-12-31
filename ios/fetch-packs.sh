#!/usr/bin/env bash
# Puts a few of Miga's own recipe packs (calamares00/miga-packs, CC BY 4.0) in the app bundle, so
# the proof has recipes with photos without the pack catalogue, which is not ported yet.
set -euo pipefail
commit=023d68753da20e84b5912b0e0dadfbadb4f6e906
out="$(cd "$(dirname "$0")" && pwd)/shared/build/bundle/content/packs"
zips="$(mktemp -d)"
for pack in cocina-mexicana-v6 cocina-italiana-v4 cocina-espanola-v4 cocina-japonesa-v5; do
  mkdir -p "$out/$pack"
  curl -fsSL --retry 3 -o "$zips/$pack.zip" "https://raw.githubusercontent.com/calamares00/miga-packs/$commit/dist/$pack.zip"
  unzip -qo "$zips/$pack.zip" -d "$out/$pack"
  printf '{"id": "%s", "version": %s, "series": "Cocina del mundo"}' "${pack%-v*}" "${pack##*-v}" > "$out/$pack/pack.json"
done
