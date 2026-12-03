#!/usr/bin/env bash
set -e

bash buildScript/lib/core/get_source.sh
cd libcore
./init.sh
