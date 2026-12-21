"""Build the isolated visual-harness APK from a copy of the production source.

Only this temporary copy gets the scripted transport and TestHook receiver. The
production APK stays independent of recorded replies; this build is labelled
-visualtest and is installed only on the disposable test emulator.
"""
from pathlib import Path
import shutil, subprocess, sys, tempfile

ROOT = Path(__file__).resolve().parents[3]  # work/live-v7
EVAL = Path(__file__).resolve().parent
out = ROOT / "build" / "visual-harness-src"
if out.exists():
    shutil.rmtree(out)
out.mkdir(parents=True)
shutil.copytree(ROOT / "apk-project/src", out / "src")
shutil.copytree(ROOT / "apk-project/res", out / "res")
shutil.copy(ROOT / "apk-project/AndroidManifest.xml", out / "AndroidManifest.xml")
# Isolate the voice fixture from the production assets and Android shared storage.
shutil.copytree(ROOT / "apk-project/assets", out / "assets")
shutil.copyfile(EVAL / "fixtures/voice-second.pcm", out / "assets/voice-second.pcm")

# Add the test-only receiver to the manifest of the copy.
manifest = (out / "AndroidManifest.xml").read_text()
receiver = '''        <receiver android:name=".TestHook" android:exported="true">
            <intent-filter><action android:name="com.pocketharness.live.TEST" /></intent-filter>
        </receiver>
'''
assert "</application>" in manifest
(out / "AndroidManifest.xml").write_text(manifest.replace("    </application>", receiver + "    </application>"))

# Copy test-only harness classes into the copy's source tree.
for name in ("TestHook.java", "HarnessTransport.java"):
    shutil.copy(EVAL / name, out / "src/com/pocketharness" / name)

# Only the disposable fixture surfaces its own visible review status. Keep secure windows intact.
if "--video-fixture" in sys.argv:
    review = out / "src/com/pocketharness/ReviewPage.java"
    text = review.read_text()
    marker = "    LiveStyle style;"
    assert text.count(marker) == 1
    review.write_text(text.replace(marker, """    static java.lang.ref.WeakReference<ReviewPage> currentReview;
    protected void onResume(){
        super.onResume();currentReview=new java.lang.ref.WeakReference<>(this);
    }
    protected void onPause(){
        currentReview=null;super.onPause();
    }
    static String visibleStatus(){
        ReviewPage p=currentReview==null?null:currentReview.get();
        if(p==null || !p.hasWindowFocus() || p.status==null || !p.status.isShown())return "";
        return p.status.getText().toString();
    }
""" + marker))
    hook = out / "src/com/pocketharness/TestHook.java"
    text = hook.read_text()
    marker = "JSONObject state = new JSONObject();"
    assert text.count(marker) == 1
    hook.write_text(text.replace(marker, marker+'\n        state.put("review", ReviewPage.visibleStatus());'))

# Route the session's default transport to the scripted harness.
session = out / "src/com/pocketharness/VisualSession.java"
text = session.read_text()
needle = "new VisualGateway.HttpTransport(service, requestFrame, screenBinding)"
assert text.count(needle) == 1, "expected exactly one default transport construction"
text = text.replace(needle, "new HarnessTransport()")
session.write_text(text)

# Exercise the same task runner on a synthetic video app with no real provider.
agent = out / "src/com/pocketharness/AppAgent.java"
needle = "new VisualGateway.HttpTransport(service,snapshot.frame,snapshot.binding)"
assert agent.read_text().count(needle) == 1
agent.write_text(agent.read_text().replace("TurnTiming.Mode.LIVE", "TurnTiming.Mode.SCRIPTED").replace(needle, "new HarnessTransport()").replace(
    'finish("This screen can’t be used for this task.");', 'finish("Fixture capture: "+snapshot.failure);'))
# Log fixed reasons only in the disposable video harness, never in production.
if "--video-fixture" in sys.argv:
    text = agent.read_text()
    for marker, reason in (
        ('if(step==null){retry(expected,', 'invalid_action'),
        ('trace.rejected("Screen changed before execution.', 'stale'),
        ('catch(VisualGateway.SourceChanged changed){', 'source_changed'),
        ('catch(VisualJson.Error malformed){', 'parse'),
        ('if(!trace.reserve(step,screen)){', 'repeat'),
    ):
        if text.count(marker) != 1:
            raise ValueError("Missing QA rejection site " + reason)
        log = 'android.util.Log.i("FixtureReject","' + reason + '");'
        offset = text.index(marker) + marker.find('{') + 1
        text = text[:offset] + log + text[offset:]
    agent.write_text(text)
for name in (("AppGoal.java", "YouTubePlayback.java") if "--video-fixture" in sys.argv else ()):
    java = out / "src/com/pocketharness" / name
    java.write_text(java.read_text().replace("com.google.android.youtube", "com.pocketfixture.video"))

# Harness-only diagnostics: dump rendered overlay views to the state file and
# report swallowed render errors. Production source has none of this.
surface = out / "src/com/pocketharness/VisualSurface.java"
stext = surface.read_text()
dump = '''    // ------------------------------------------------------------------ harness diagnostics
    String dumpUiForHarness() {
        StringBuilder out = new StringBuilder();
        if (cardAttached && card != null) collectUi(card, out, "card");
        for (View pin : pins) collectUi(pin, out, "pin");
        if (marksAttached) out.append("marks|").append(marks.getContentDescription()).append("|").append(marks.annotationRects()).append("\\n");
        return out.toString();
    }
    private void collectUi(View v, StringBuilder out, String tag) {
        if (v == null) return;
        CharSequence d = v.getContentDescription();
        CharSequence t = v instanceof TextView ? ((TextView) v).getText() : null;
        int[] xy = new int[2]; v.getLocationOnScreen(xy);
        if (v.isShown() && ((t != null && t.length() > 0) || (d != null && d.length() > 0))) {
            out.append(tag).append("|").append(v.getClass().getSimpleName()).append("|")
                .append(t == null ? "" : t).append("|").append(d == null ? "" : d).append("|")
                .append(xy[0]).append(",").append(xy[1]).append(",").append(v.getWidth()).append(",").append(v.getHeight()).append("\\n");
        }
        if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) collectUi(g.getChildAt(i), out, tag); }
    }

    // ------------------------------------------------------------------ bounded scroll'''
assert "    // ------------------------------------------------------------------ bounded scroll" in stext
stext = stext.replace("    // ------------------------------------------------------------------ bounded scroll", dump, 1)
stext = stext.replace(
    '        if (marksAttached) out.append("marks|").append(marks.getContentDescription()).append("|").append(marks.annotationRects()).append("\\n");',
    '        if (marksAttached) out.append("marks|").append(marks.getContentDescription()).append("|").append(marks.annotationRects()).append("|label=").append(marks.debugLabelRect()).append("|card=").append(cardRect).append("\\n");', 1)
stext = stext.replace(
    '        void reset() {',
    '        Rect debugLabelRect() { return new Rect(arrowLabelRect); }\n        void reset() {', 1)
old_catch = '''        } catch (RuntimeException unavailable) {
            dismiss();
            return false;
        }
    }

    /** Update an existing surface in place'''
new_catch = '''        } catch (RuntimeException unavailable) {
            try { TestHook.append(service, new org.json.JSONObject().put("type", "show_error").put("detail", unavailable.toString())); } catch (Exception ignored) {}
            dismiss();
            return false;
        }
    }

    /** Update an existing surface in place'''
assert old_catch in stext, "show catch"
stext = stext.replace(old_catch, new_catch, 1)
def surface_log(reason, extra=""):
    return 'try { TestHook.append(service, new org.json.JSONObject().put("type", "show_guard").put("reason", "' + reason + '").put("extra", String.valueOf(' + extra + '))); } catch (Exception ignored) {}'
stext = stext.replace(
    '        if (next == null || next.dismiss || nextFrame == null || nextBinding == null || !nextBinding.matches(nextFrame)) {\n            dismiss();',
    '        if (next == null || next.dismiss || nextFrame == null || nextBinding == null || !nextBinding.matches(nextFrame)) {\n            ' + surface_log("binding", "nextBinding != null && nextFrame != null && nextBinding.matches(nextFrame)") + '\n            dismiss();', 1)
stext = stext.replace(
    '        if (!renderersReady(next)) { dismiss(); return false; }\n        dismiss();',
    '        if (!renderersReady(next)) { ' + surface_log("renderers", "next.parts.size()") + ' dismiss(); return false; }\n        dismiss();', 1)
stext = stext.replace(
    '            if (!layoutCard(true)) { dismiss(); return false; }\n            addMarksWindow();',
    '            if (!layoutCard(true)) { ' + surface_log("layout", "fullW + \"x\" + fullH + \" density=\" + service.getResources().getDisplayMetrics().density + \" dp440=\" + dp(440) + \" dp20=\" + dp(20) + \" dp180=\" + dp(180) + \" parts=\" + next.parts.size()") + ' dismiss(); return false; }\n            addMarksWindow();', 1)
stext = stext.replace(
    '            return cardAttached;\n        } catch (RuntimeException unavailable) {',
    '            ' + surface_log("done", "\"card=\" + cardAttached + \" marks=\" + marksAttached") + '\n            return cardAttached;\n        } catch (RuntimeException unavailable) {', 1)
surface.write_text(stext)
session_path = out / "src/com/pocketharness/VisualSession.java"
sess = session_path.read_text()
old_result = '''        if (!result.ok() || !surface.isShown()) {
            fail("I couldn\u2019t show that safely.");
            return;
        }'''
if old_result not in sess:
    old_result = '''        if (!result.ok() || !surface.isShown()) {
            fail("I couldn't show that safely.");
            return;
        }'''
assert old_result in sess, "result block"
new_result = '''        if (!result.ok() || !surface.isShown()) {
            try { TestHook.append(service, new org.json.JSONObject().put("type", "render_result").put("status", String.valueOf(result.status)).put("failure", String.valueOf(result.failureReason)).put("shown", surface.isShown())); } catch (Exception ignored) {}
            fail("I couldn\u2019t show that safely.");
            return;
        }'''
sess = sess.replace(old_result, new_result, 1)
session_path.write_text(sess)

# Harness copy only: expose the floating card view for state dumps.
livepanel = out / "src/com/pocketharness/LivePanel.java"
ltext = livepanel.read_text()
assert "    private final LinearLayout card;" in ltext
ltext = ltext.replace("    private final LinearLayout card;", "    final LinearLayout card;", 1)
livepanel.write_text(ltext)

# Never let an accidental legacy request leave the harness build.
gateway = out / "src/com/pocketharness/GoGateway.java"
gtext = gateway.read_text()
marker = "    private String complete(String session,String prompt,JSONObject input,Context ctx)throws Exception{"
assert marker in gtext
gtext = gtext.replace(marker, marker + """
        if (ctx != null) {
            if(input.optString("task").equals("translate") && input.length()==2 &&
               input.getJSONArray("evidence").length()==1 &&
               input.getJSONArray("evidence").getString(0).equals("¿Te viene bien a las siete en el café de siempre?")){
                return new JSONObject().put("language","Spanish").put("english","Does seven at our usual café work for you?")
                    .put("replies",new JSONArray()
                        .put(new JSONObject().put("meaning","Yes, see you there!").put("draft","¡Sí, nos vemos allí!"))
                        .put(new JSONObject().put("meaning","Can we do 7:30 instead?").put("draft","¿Podemos quedar a las siete y media mejor?"))
                        .put(new JSONObject().put("meaning","I’ll be ten minutes late.").put("draft","Voy a llegar diez minutos tarde."))).toString();
            }
            String query=input.optString("request");
            if(query.equals("Name a fixture planet") || query.equals("Tell me more") || query.equals("Make it shorter") || query.equals("No, I meant Mars")){
                TestHook.append(ctx,new JSONObject().put("type","chat_fixture").put("input",input));
                return new JSONObject().put("tool","answer").put("text",query.equals("Name a fixture planet")?"Saturn":"Fixture answer").toString();
            }
            throw new IOException("Harness build: legacy gateway disabled");
        }""")
gateway.write_text(gtext)

# Build with the same disposable debug key used for local device testing.
build = ROOT / "build"
script = (ROOT / "build.sh").read_text()
script = script.replace('SRC="$ROOT/apk-project"', f'SRC="{out}"')
script = script.replace('OUT="$ROOT/build"', f'OUT="{build}/visual-harness-build"')
script = script.replace('-version-name "0.80.0-live"', '-version-name "0.80.0-visualtest"')
script = script.replace('$ROOT/PocketHarness.apk', f'{build}/VisualHarness.apk')
harness_script = ROOT / "build-visual-harness.sh"
harness_script.write_text(script)
result = subprocess.run(["bash", str(harness_script)], cwd=str(ROOT))
try:
    harness_script.unlink()
except OSError:
    pass
if result.returncode != 0:
    sys.exit(result.returncode)
print("Visual harness APK:", build / "VisualHarness.apk")
