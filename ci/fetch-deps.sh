#!/usr/bin/env bash
# Fetches the compileOnly dependency jars a fresh clone lacks (Dependencies/ is
# gitignored), verifies published SHA-256 checksums (RR-028), and extracts Apoli,
# Calio, and AdditionalEntityAttributes from the Origins -all jar.
#
# Iron's Spellbooks: the locally-pinned 3.15.4 is not published on Modrinth;
# CI compiles against the explicitly named published 3.15.5.1 API.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p Dependencies

fetch() {
  local slug="$1" version="$2" out="$3" expected_sha256="${4:-}"
  if [[ -f "Dependencies/$out" && -n "$expected_sha256" ]]; then
    if echo "${expected_sha256}  Dependencies/${out}" | sha256sum -c --status; then
      echo "Cached and verified: Dependencies/$out"
      return 0
    fi
    echo "Checksum mismatch on cached Dependencies/$out — re-fetching"
  fi
  echo "Fetching $slug $version -> $out"
  local meta url modrinth_sha512
  meta=$(curl -sf "https://api.modrinth.com/v2/project/$slug/version/$version")
  url=$(printf '%s' "$meta" | python3 -c "import json,sys; fs=json.load(sys.stdin)['files']; f=next((x for x in fs if x.get('primary')), fs[0]); print(f['url'])")
  modrinth_sha512=$(printf '%s' "$meta" | python3 -c "import json,sys; fs=json.load(sys.stdin)['files']; f=next((x for x in fs if x.get('primary')), fs[0]); print(f.get('hashes',{}).get('sha512',''))")
  curl -sfL -o "Dependencies/$out" "$url"
  if [[ -n "$modrinth_sha512" ]]; then
    echo "${modrinth_sha512}  Dependencies/${out}" | sha512sum -c --status
  fi
  if [[ -n "$expected_sha256" ]]; then
    echo "${expected_sha256}  Dependencies/${out}" | sha256sum -c --status
  fi
}

fetch origins-forge 1.20.1-1.10.0.9 origins-forge-1.20.1-1.10.0.9-all.jar \
  5244b8b4434cd1bb6f4ebb71a36008218e700ed3245c14f867b8dc5487137c64
fetch curios 5.14.1+1.20.1 curios-forge-5.14.1+1.20.1.jar \
  1e817919a35b37cf30524aaec73f0ca5130452f23f168f844854df282eb8e51f
fetch ars-nouveau 4.12.7 ars_nouveau-1.20.1-4.12.7-all.jar \
  1f1debc282a0c379c1141f2840ea294eede6f6b544c589663f40bbe17b59a1af
# 3.15.4 is not on Modrinth (see header note); verify via Modrinth's published SHA-512.
fetch irons-spells-n-spellbooks 1.20.1-3.15.5.1 irons_spellbooks-1.20.1-3.15.5.1.jar

# Apoli + Calio + AdditionalEntityAttributes ride inside the Origins all-jar.
unzip -o -j "Dependencies/origins-forge-1.20.1-1.10.0.9-all.jar" 'META-INF/jarjar/*.jar' -d Dependencies/
echo "95f41fb0f685789f21f56afc8e69062f05925965f957d8005c6de9252a1329f1  Dependencies/apoli-forge-1.20.1-2.9.0.8.jar" | sha256sum -c --status
echo "684609a02154ee987f3faae719adf2d196b815b178d77c827214c39b90717aa7  Dependencies/calio-forge-1.20.1-1.11.0.5.jar" | sha256sum -c --status
echo "d3c9cd3d4691bd0dd2bc9bc895407e8569269b3b76bd3388492f5c59b6f8c03e  Dependencies/additionalentityattributes-forge-1.4.0.5+1.20.1.jar" | sha256sum -c --status
ls -la Dependencies/*.jar
