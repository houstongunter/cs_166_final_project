#!/usr/bin/env bash
# Compile and start the AISC Club Manager.
#   ./run.sh              start the GUI home screen
#   ./run.sh --cli        start the text menu
#   ./run.sh --selftest   run the automated JDBC checks (rolls back)
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p bin
javac -encoding UTF-8 -d bin -cp "lib/*" src/aisc/*.java src/ManagementScreens/*.java
exec java -cp "bin:lib/*" aisc.Main "$@"
