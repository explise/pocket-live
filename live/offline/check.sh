#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
javac -d build/tests offline/mail/{MailTest,ContactTest}.java offline/screen/{TourTest,QueryTest,EditTest,SketchTest,NoteRequestTest,BarTest,DecisionTest,BoardTest,AnswerTest,PolicyTest,EventTest}.java LiveRulesTest.java offline/PhoneTest.java offline/ClockTest.java offline/EnglishTest.java apk-project/src/com/pocketharness/{DiagramTour,SketchQuery,SketchEdit,Sketch,NoteRequest,BarClearance,Decision,BoardNotes,BoardLookup,Ordinal,ScreenAnswer,PermissionWait,ContactDraft,MailDraft,EventPlan,StepModel,ScreenGoal,SwitchGoal,RowQuery,AudioEvidence,PhoneCommand,ClockCommand,English,LiveRules,LiveContext}.java
javac -d build/tests offline/visual/tools/VisualCoreTest.java apk-project/src/com/pocketharness/{VisualJson,ScreenFrame,ScreenBinding,VisualPlan,VisualPlanner,ToolCatalog,ToolResult}.java
java -ea -cp build/tests com.pocketharness.live.VisualCoreTest
for test in TourTest QueryTest EditTest SketchTest NoteRequestTest BarTest DecisionTest BoardTest AnswerTest ContactTest MailTest PolicyTest EventTest PhoneTest ClockTest LiveRulesTest EnglishTest; do
    if [[ "$test" == PolicyTest && ! -f apk-project/assets/steps.bin ]]; then
        echo "SKIP PolicyTest (local steps.bin absent)"
        continue
    fi
    java -ea -cp build/tests com.pocketharness.live.$test; done
