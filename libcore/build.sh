#!/usr/bin/env bash
set -euo pipefail

[[ ! -f ./env_java.sh ]] || source ./env_java.sh
source ../buildScript/init/env_ndk.sh

build_dir="$PWD/.build"
mkdir -p "$build_dir"
gopath=$(go env GOPATH)
gobin="${GOBIN:-${gopath%%:*}/bin}"
export PATH="$gobin:$PATH"
export GOBIND=gobind-matsuri

gomobile-matsuri bind -target "${XENO_GO_TARGET:-android}" -androidapi 23 \
    -cache "$build_dir" -trimpath -ldflags='-s -w' \
    -tags='with_conntrack,with_gvisor,with_quic,with_wireguard,with_utls,with_clash_api,with_naive_outbound' .

mkdir -p ../app/libs
mv -f libcore.aar ../app/libs/libcore.aar
rm -f libcore-sources.jar
echo "Built app/libs/libcore.aar"
