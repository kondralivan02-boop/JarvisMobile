#!/usr/bin/env bash
set -euo pipefail

if (( $# != 2 )); then
    echo "Usage: bash scripts/verify_lab_update.sh OLD_LAB.apk NEW_LAB.apk" >&2
    exit 2
fi
exec python3 "$(dirname "$0")/verify_lab_release.py" --previous "$1" --apk "$2" --update-only
