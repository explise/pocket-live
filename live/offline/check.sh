#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
javac -d build/tests offline/mail/{AssistantRequestTest,MailTest,ContactTest}.java offline/screen/{MemoryEnvelopeTest,MemoryBookTest,RecallTest,TourTest,QueryTest,EditTest,SketchTest,NoteRequestTest,BarTest,DecisionTest,BoardTest,AnswerTest,PolicyTest,EventTest}.java LiveRulesTest.java offline/PhoneTest.java offline/ClockTest.java offline/AlarmQuestionTest.java offline/EnglishTest.java apk-project/src/com/pocketharness/{AssistantRequest,MemoryEnvelope,MemoryBook,RecallSlot,DiagramTour,SketchQuery,SketchEdit,Sketch,NoteRequest,BarClearance,Decision,BoardNotes,BoardLookup,Ordinal,ScreenAnswer,PermissionWait,ContactDraft,MailDraft,EventPlan,StepModel,ScreenGoal,FlowProgress,SwitchGoal,RowQuery,AudioEvidence,PhoneCommand,ClockCommand,AlarmQuestion,English,LiveRules,LiveContext}.java
javac -cp build/tests -d build/tests offline/visual/tools/{TranslationTest,SearchCheckpointTest,LookupRouterTest,BoardHandoffTest,PlaybackIntentTest,QuestionChoicesTest,LookupApprovalTest,PlannerRouteTest,PostconditionTest,TargetEncodingTest,PlannerContextTest,StopIntentTest,TaskHistoryTest,ActionGateTest,PickedPhotosTest,RenameBatchTest,ListEditTest,DeadlinePairTest,ArrivalTest,RoutePairTest,McpLookupTest,FileLabelTest,FreeSlotTest,RowScanTest,RowTotalTest,CalendarDraftTest,PhotoFieldTest,StatementAmountsTest,TimeConditionTest,DetailTextTest,VisibleValueTest,AppGoalTest,VisualCoreTest,ExecutionProofTest,VisualNarrationTest,TaskRunTest,TraceRecoveryTest,PictureChoiceTest,FollowUpTest,AgentSessionTest,VoiceTurnTest}.java apk-project/src/com/pocketharness/{Translation,SearchCheckpoint,LookupRouter,BoardHandoff,PlaybackIntent,ReplyEcho,QuestionChoices,LookupApproval,PlannerRoute,Postcondition,PlannerContext,StopIntent,ModelTurn,TaskHistory,ActionGate,PickedPhotos,RenameBatch,ListEdit,DeadlinePair,Arrival,RoutePair,McpLookup,FileLabel,FreeSlot,RowScan,RowTotal,CalendarDraft,PhotoField,StatementAmounts,TimeCondition,DetailText,VisibleValue,NavigationMemory,RecentTurns,ImageRequest,Clarifications,AgentTrace,AgentStep,SpokenPair,GoalPlan,ActionMenu,AppGoal,ExecutionProof,LaunchState,VisualNarration,VisualJson,ScreenFrame,ScreenBinding,VisualPlan,VisualPlanner,ToolCatalog,ToolResult,TaskRun,AgentSession,VoiceTurn}.java
java -ea -cp build/tests com.pocketharness.live.ActionGateTest
java -ea -cp build/tests com.pocketharness.live.TaskHistoryTest
java -ea -cp build/tests com.pocketharness.live.StopIntentTest
java -ea -cp build/tests com.pocketharness.live.PlannerContextTest
java -ea -cp build/tests com.pocketharness.live.TargetEncodingTest
java -ea -cp build/tests com.pocketharness.live.PostconditionTest
java -ea -cp build/tests com.pocketharness.live.PlannerRouteTest
java -ea -cp build/tests com.pocketharness.live.LookupApprovalTest
java -ea -cp build/tests com.pocketharness.live.QuestionChoicesTest
java -ea -cp build/tests com.pocketharness.live.PlaybackIntentTest
java -ea -cp build/tests com.pocketharness.live.BoardHandoffTest
java -ea -cp build/tests com.pocketharness.live.LookupRouterTest
java -ea -cp build/tests com.pocketharness.live.SearchCheckpointTest
java -ea -cp build/tests com.pocketharness.live.VisibleValueTest
java -ea -cp build/tests com.pocketharness.live.DetailTextTest
java -ea -cp build/tests com.pocketharness.live.TimeConditionTest
java -ea -cp build/tests com.pocketharness.live.StatementAmountsTest
java -ea -cp build/tests com.pocketharness.live.PhotoFieldTest
java -ea -cp build/tests com.pocketharness.live.CalendarDraftTest
java -ea -cp build/tests com.pocketharness.live.RowTotalTest
java -ea -cp build/tests com.pocketharness.live.RowScanTest
java -ea -cp build/tests com.pocketharness.live.FreeSlotTest
java -ea -cp build/tests com.pocketharness.live.FileLabelTest
java -ea -cp build/tests com.pocketharness.live.McpLookupTest
java -ea -cp build/tests com.pocketharness.live.RoutePairTest
java -ea -cp build/tests com.pocketharness.live.ArrivalTest
java -ea -cp build/tests com.pocketharness.live.DeadlinePairTest
java -ea -cp build/tests com.pocketharness.live.ListEditTest
java -ea -cp build/tests com.pocketharness.live.RenameBatchTest
java -ea -cp build/tests com.pocketharness.live.PickedPhotosTest
java -ea -cp build/tests com.pocketharness.live.AlarmQuestionTest
java -ea -cp build/tests com.pocketharness.live.TaskRunTest
java -ea -cp build/tests com.pocketharness.live.AgentSessionTest
java -ea -cp build/tests com.pocketharness.live.TraceRecoveryTest
java -ea -cp build/tests com.pocketharness.live.PictureChoiceTest
java -ea -cp build/tests com.pocketharness.live.FollowUpTest
java -ea -cp build/tests com.pocketharness.live.VoiceTurnTest
java -ea -cp build/tests com.pocketharness.live.AppGoalTest
java -ea -cp build/tests com.pocketharness.live.TranslationTest
java -ea -cp build/tests com.pocketharness.live.VisualCoreTest
java -ea -cp build/tests com.pocketharness.live.ExecutionProofTest
java -ea -cp build/tests com.pocketharness.live.VisualNarrationTest
for test in AssistantRequestTest MemoryEnvelopeTest MemoryBookTest RecallTest TourTest QueryTest EditTest SketchTest NoteRequestTest BarTest DecisionTest BoardTest AnswerTest ContactTest MailTest PolicyTest EventTest PhoneTest ClockTest LiveRulesTest EnglishTest; do
    java -ea -cp build/tests com.pocketharness.live.$test; done
javac -cp build/tests -d build/tests apk-project/src/com/pocketharness/{VisualJson,ProviderStream,TurnTiming}.java offline/visual/tools/ModelTurnTest.java offline/device/ProviderStreamTest.java offline/visual/tools/TurnTimingTest.java
java -ea -cp build/tests com.pocketharness.live.TurnTimingTest
java -ea -cp build/tests com.pocketharness.live.ProviderStreamTest
java -ea -cp build/tests com.pocketharness.live.ModelTurnTest
bash offline/speech/check-streaming.sh
javac --release 8 -d build/tests apk-project/src/com/pocketharness/EnglishLocale.java offline/speech/EnglishLocaleTest.java
java -ea -cp build/tests com.pocketharness.live.EnglishLocaleTest
if [[ "${POCKET_MCP_LOOPBACK:-0}" = 1 ]]; then
    bash offline/visual/check-mcp-loopback.sh
fi
python3 -B offline/agent_eval/test_oracle.py
