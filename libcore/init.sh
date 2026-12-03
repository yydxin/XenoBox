#!/usr/bin/env bash
set -euo pipefail

# This upstream revision requires the MatsuriDayo binding generator.
readonly binding_ref=17d6af34f6bd6d7e1e428e0c652c8b54a46bda4f
gopath=$(go env GOPATH)
gobin="${GOBIN:-${gopath%%:*}/bin}"
mkdir -p "$gobin"
binding_source=$(mktemp -d)
trap 'rm -rf "$binding_source"' EXIT

git -C "$binding_source" init -q
git -C "$binding_source" fetch --depth=1 https://github.com/MatsuriDayo/gomobile.git "$binding_ref"
git -C "$binding_source" checkout --quiet --detach FETCH_HEAD
(
    cd "$binding_source"
    go build -trimpath -o "$gobin/gomobile-matsuri" ./cmd/gomobile
    go build -trimpath -o "$gobin/gobind-matsuri" ./cmd/gobind
)
