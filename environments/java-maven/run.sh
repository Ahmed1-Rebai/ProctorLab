#!/bin/sh
# Builds the project and runs the class that has a main method (offline, from the local Maven repository).
set -e
cd /home/coder/workspace
mvn -B -q -o compile
main=$(grep -rl --include='*.java' 'void main' src/main/java 2>/dev/null | head -n 1 || true)
if [ -z "$main" ]; then
	echo "No class with a main method found in src/main/java."
	exit 2
fi
class=$(printf '%s' "${main#src/main/java/}" | sed 's/\.java$//; s#/#.#g')
exec java -cp target/classes "$class"
