#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p vendor
if [ ! -d vendor/termux/terminal-emulator ]; then
  git init vendor/termux
  git -C vendor/termux remote add origin https://github.com/termux/termux-app.git
  git -C vendor/termux fetch --depth 1 origin e61a5bec9cb0a4b69476c35d08381a3ab94c6c4d
  git -C vendor/termux checkout --detach FETCH_HEAD
fi
python3 scripts/runtime.py
