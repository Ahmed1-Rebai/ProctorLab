#!/bin/sh
# Runs offline: the starter tests run with the packages installed at build time.
set -e
cd /home/coder/workspace
/home/coder/.venv/bin/python -m pytest -q
