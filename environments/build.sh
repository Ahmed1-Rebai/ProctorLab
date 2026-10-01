#!/bin/sh
# Builds a template's image by hand: ./build.sh <template> [tag]
# (The Runner Node assembles the same build context: the template's directory and _common/.)
set -e
cd "$(dirname "$0")"
template=${1:?usage: build.sh <java-maven|python|node|cpp> [tag]}
context=$(mktemp -d)
trap 'rm -rf "$context"' EXIT
cp -r "$template"/. "$context"/
cp -r _common/. "$context"/
docker build -q -t "${2:-plt-test/$template:dev}" "$context"
