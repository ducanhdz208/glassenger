#!/bin/bash
# Collects the licenses of the Go modules that end up in the engine: scripts/licenses.sh
# Run it when a module comes or goes. The long ones that several share stand in files of their own.
set -euo pipefail
cd "$(dirname "$0")/../engine"
out=../app/src/main/assets/licenses
own=$(GOOS=android GOARCH=arm64 CGO_ENABLED=1 go list -m)
modules=$(GOOS=android GOARCH=arm64 CGO_ENABLED=1 go list -deps -f '{{with .Module}}{{.Path}}|{{.Dir}}{{end}}' . | sort -u)
{
  echo "The engine of Glassenger is made with these Go modules. Where a license is named instead of printed, its text stands beside this one."
  while IFS='|' read -r path dir; do
    [ -z "$path" ] || [ "$path" = "$own" ] && continue
    text=$(find "$dir" -maxdepth 1 -type f \( -iname 'licen[cs]e*' -o -iname 'copying*' \) | sort | head -1)
    printf '\n\n%s\n\n' "$path"
    # Some only say it at the top of their files.
    [ -n "$text" ] || { grep -rhm3 --include='*.go' -iE '^// .*(copyright|license)' "$dir" | sort -u | sed 's|^// ||' | grep . || { echo "$path says nothing about its license" >&2; exit 1; }; continue; }
    if grep -qi 'gnu affero general public license' <(head -5 "$text"); then echo "GNU Affero General Public License 3.0 (AGPL-3.0)"
    elif grep -qi 'gnu general public license' <(head -5 "$text"); then install -m 644 "$text" "$out/GPL-3.0.txt"; echo "GNU General Public License 3.0 (GPL-3.0)"
    elif grep -qi 'mozilla public license' <(head -5 "$text"); then install -m 644 "$text" "$out/MPL-2.0.txt"; echo "Mozilla Public License 2.0 (MPL-2.0)"
    elif grep -qi 'apache license' <(head -5 "$text"); then echo "Apache License 2.0 (Apache-2.0)"
    else cat "$text"; fi
    for notice in "$dir"/NOTICE*; do [ -f "$notice" ] && { echo; cat "$notice"; }; done
  done <<< "$modules"
} > "$out/Go-modules.txt"
chmod 644 "$out"/*.txt
