#!/bin/bash
# Compiles the engine and runs the self-test with plain Java (JDK 17+). No Android needed.
set -e
cd "$(dirname "$0")/.."
OUT=$(mktemp -d)
if command -v javac >/dev/null 2>&1; then JAVAC="javac"; else JAVAC="java -m jdk.compiler/com.sun.tools.javac.Main"; fi
$JAVAC -d "$OUT" app/src/main/java/com/tradebrain/autonomous/engine/*.java tools/Selftest.java
java -cp "$OUT" Selftest
