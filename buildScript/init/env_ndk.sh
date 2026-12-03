#!/usr/bin/env bash

if [[ -z "${ANDROID_HOME:-}" && -n "${ANDROID_SDK_ROOT:-}" ]]; then
  export ANDROID_HOME="$ANDROID_SDK_ROOT"
fi

if [[ -z "${ANDROID_HOME:-}" && -d "$HOME/Android/Sdk" ]]; then
  export ANDROID_HOME="$HOME/Android/Sdk"
fi

_NDK="${ANDROID_NDK_HOME:-${NDK:-${ANDROID_HOME:-}/ndk/28.2.13676358}}"
if [[ ! -f "$_NDK/source.properties" ]]; then
  echo "Error: install Android NDK 28.2.13676358 or set ANDROID_NDK_HOME." >&2
  exit 1
fi

export ANDROID_NDK_HOME="$_NDK" NDK="$_NDK"
