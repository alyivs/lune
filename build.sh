#!/usr/bin/env bash
APP=lune
DNAME="CN=Lune"
VERSION_CODE=13
VERSION_NAME=2.2
D8_MODE=--release
SHRINK=1
ROOT="$(cd "$(dirname "$0")" && pwd)"
source "$ROOT/android-build.sh"
