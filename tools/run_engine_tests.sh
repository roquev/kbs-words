#!/usr/bin/env bash
# Compile et teste le module « engine » avec le compilateur Kotlin livré dans Gradle
# (utile sans SDK Android). L'équivalent standard est : ./gradlew :engine:test
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
L="${GRADLE_HOME:-/opt/gradle}/lib"
OUT="${KBS_BUILD:-/tmp/kbs-engine}"
STD=$(ls "$L"/kotlin-stdlib-[0-9]*.jar | head -1)
CP="$(ls "$L"/kotlin-compiler-embeddable-*.jar):$STD:$(ls "$L"/kotlin-script-runtime-*.jar):$(ls "$L"/kotlin-daemon-embeddable-*.jar):$(ls "$L"/trove4j-*.jar):$(ls "$L"/annotations-24*.jar):$(ls "$L"/kotlinx-coroutines-core-jvm-*.jar)"
JUNIT="$(ls "$L"/junit-4*.jar):$(ls "$L"/hamcrest-core-*.jar)"
kotlinc() { java -cp "$CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 "$@"; }

rm -rf "$OUT" && mkdir -p "$OUT/main" "$OUT/test"
kotlinc -classpath "$STD" -d "$OUT/main" "$ROOT/engine/src/main/kotlin"
kotlinc -classpath "$STD:$OUT/main:$JUNIT" -d "$OUT/test" "$ROOT/engine/src/test/kotlin"

CLASSES=$(cd "$OUT/test" && find . -name '*Test.class' | sed 's|^\./||; s|\.class$||; s|/|.|g' | sort)
java -Xmx1g -Dkbs.assets="$ROOT/app/src/main/assets" -cp "$STD:$OUT/main:$OUT/test:$JUNIT" org.junit.runner.JUnitCore $CLASSES
