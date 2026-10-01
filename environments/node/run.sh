#!/bin/sh
# Runs main.js with the packages installed in the image.
cd /home/coder/workspace
if [ ! -f main.js ]; then
	echo "No main.js found."
	exit 2
fi
exec node main.js
