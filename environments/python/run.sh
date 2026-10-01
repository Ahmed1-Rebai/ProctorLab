#!/bin/sh
# Runs main.py with the packages installed in the image.
cd /home/coder/workspace
if [ ! -f main.py ]; then
	echo "No main.py found."
	exit 2
fi
exec python main.py
