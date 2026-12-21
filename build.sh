#!/usr/bin/env bash
APP=lune
DNAME="CN=Lune"
VERSION_CODE=1
VERSION_NAME=1.0
D8_MODE=--release
SHRINK=1
ROOT="$(cd "$(dirname "$0")" && pwd)"
source "$ROOT/android-build.sh"
