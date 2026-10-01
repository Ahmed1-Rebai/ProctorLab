#!/bin/sh
# Runs offline: the starter project builds and its tests run.
set -e
cd /tmp
cmake -S /home/coder/workspace -B build -DCMAKE_BUILD_TYPE=Debug > /dev/null
cmake --build build > /dev/null
ctest --test-dir build --output-on-failure
