#!/bin/sh
# Runs offline: the starter project compiles and its tests run from the local Maven repository.
set -e
cd /home/coder/workspace
mvn -B -q -o verify -Dmaven.test.failure.ignore=true
mvn -B -q -o clean
