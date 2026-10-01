#!/bin/sh
# Runs the project's tests (offline).
cd /home/coder/workspace
exec mvn -B -o test
