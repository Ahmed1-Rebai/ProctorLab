#!/bin/sh
# Builds the project (in the RAM disk) and runs the "main" program.
cd /home/coder/workspace
cmake -S . -B /tmp/build -DCMAKE_BUILD_TYPE=Debug > /tmp/cmake.log 2>&1 || { cat /tmp/cmake.log; exit 1; }
out=$(cmake --build /tmp/build --target main 2>&1) || { echo "$out"; exit 1; }
exec /tmp/build/main
