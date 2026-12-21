#!/usr/bin/env bash
APP=lune
DNAME="CN=Lune"
VERSION_CODE=17
VERSION_NAME=2.6
D8_MODE=--release
SHRINK=1
ROOT="$(cd "$(dirname "$0")" && pwd)"
source "$ROOT/android-build.sh"
