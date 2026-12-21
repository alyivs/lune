#!/usr/bin/env bash
APP=lune
DNAME="CN=Lune"
VERSION_CODE=6
VERSION_NAME=1.5
D8_MODE=--release
SHRINK=1
ROOT="$(cd "$(dirname "$0")" && pwd)"
source "$ROOT/android-build.sh"
