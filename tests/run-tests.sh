#!/bin/bash
# Testy jednostkowe logiki ZyskFlip na JVM (kotlinc + java).
set -e
cd "$(dirname "$0")/.."
export JAVA_HOME="${JAVA_HOME:-$HOME/workspace/jdk17}"
export PATH="$JAVA_HOME/bin:$PATH"
KOTLINC="${KOTLINC:-$HOME/workspace/kotlinc/bin/kotlinc}"
mkdir -p tests/build
"$KOTLINC" -J-Xmx1g \
  app/src/main/java/pl/antoni/zyskflip/Logic.kt app/src/main/java/pl/antoni/zyskflip/LogicV12.kt app/src/main/java/pl/antoni/zyskflip/LogicV14.kt \
  tests/TestMain.kt \
  -include-runtime -d tests/build/tests.jar
java -jar tests/build/tests.jar
