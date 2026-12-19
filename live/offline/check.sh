#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
javac -d build/tests LiveRulesTest.java offline/PhoneTest.java offline/ClockTest.java offline/EnglishTest.java apk-project/src/com/pocketharness/{PhoneCommand,ClockCommand,English,LiveRules,LiveContext}.java
for test in PhoneTest ClockTest LiveRulesTest EnglishTest; do java -ea -cp build/tests com.pocketharness.live.$test; done
