package com.pocketharness.live;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Provider transport for the visual session. A request is bound to one
 * immutable {@link GoCredential.Binding}; keys and screen contents are never
 * logged. Tests inject their own {@link Transport} without touching production
 * state: there is no recorded-reply switch in this class.
 */
final class VisualGateway {
    static final int MAX_RESPONSE = 65536;
    static final int CONNECT_TIMEOUT = 6000;
    static final int READ_TIMEOUT = 14000;
    static final int MAX_INPUT_CHARS = 9000;
    private static final ExecutorService CLEANUP = Executors.newSingleThreadExecutor();

    interface Transport {
        String complete(Context ctx, String sessionId, GoCredential.Binding binding,
                        String systemPrompt, JSONObject input) throws Exception;
        void cancel();
    }

    private VisualGateway() {}

    static String systemPrompt(Context ctx) throws IOException {
        return GoGateway.read(ctx.getAssets().open("visual.txt"), 32768);
    }

    /** Redacted provider input: request, visible items only, optional conversation context. */
    static JSONObject input(String request, ScreenFrame frame, JSONObject context,
                            String correction, String toolNamesJson) throws JSONException {
        JSONObject input = new JSONObject();
        input.put("request", request);
        input.put("items", frame == null ? new JSONArray() : new JSONArray(frame.providerItemsJson()));
        if (context != null && context.length() > 0) input.put("context", context);
        if (correction != null && !correction.isEmpty()) input.put("correction", correction);
        input.put("tools", new JSONArray(toolNamesJson));
        return input;
    }

    static String unpack(String response) throws JSONException {
        JSONObject root = new JSONObject(response);
        JSONArray choices = root.getJSONArray("choices");
        if (choices.length() < 1) throw new JSONException("choices");
        JSONObject choice = choices.getJSONObject(0);
        if (!"stop".equals(choice.optString("finish_reason"))) throw new JSONException("incomplete");
        JSONObject message = choice.getJSONObject("message");
        if (!(message.get("content") instanceof String) || !message.isNull("tool_calls")
            || !message.isNull("function_call")) throw new JSONException("message");
        String content = message.getString("content");
        if (content.length() > 16384) throw new JSONException("size");
        return content;
    }

    static final class SourceChanged extends IOException {}

    static final class HttpTransport implements Transport {
        private final HarnessService service;
        private final ScreenFrame source;
        private final ScreenBinding anchors;

        HttpTransport(HarnessService service, ScreenFrame source, ScreenBinding anchors) {
            this.service = service;
            this.source = source;
            this.anchors = anchors;
        }

        private TurnTiming timing = TurnTiming.OFF;
        HttpTransport timed(TurnTiming value) { timing = value; return this; }
        private boolean includeImage;
        void allowFirstImage() { includeImage = true; }

        private volatile HttpsURLConnection active;
        private volatile boolean cancelled;

        private void check() throws InterruptedException, IOException {
            if (cancelled || Thread.currentThread().isInterrupted()) throw new InterruptedException("cancelled");
        }

        public void cancel() {
            cancelled = true;
            HttpsURLConnection pending = active;
            if (pending != null) CLEANUP.execute(pending::disconnect);
        }

        public String complete(Context ctx, String sessionId, GoCredential.Binding binding,
                               String system, JSONObject input) throws Exception {
            check();
            if (binding == null) throw new SecurityException("No provider");
            SharedPreferences prefs = Hybrid.prefs(ctx);
            if (!GoCredential.current(prefs, binding) || !Hybrid.visualAllowed(ctx))
                throw new SecurityException("Provider changed");
            String image = !includeImage || input.has("correction") ? null : WindowImage.capture(service, anchors);
            check();
            Object content = input.toString();
            if (image != null) content = new JSONArray()
                .put(new JSONObject().put("type","text").put("text",input.toString()))
                .put(new JSONObject().put("type","image_url").put("image_url",new JSONObject().put("url",image)));
            JSONArray messages = new JSONArray()
                .put(new JSONObject().put("role", "system").put("content", system))
                .put(new JSONObject().put("role", "user").put("content", content));
            byte[] data = new JSONObject().put("stream",true).put("model", binding.model).put("max_tokens", input.has("history")?128:600)
                .put("thinking", new JSONObject().put("type", "disabled"))
                .put("messages", messages).toString().getBytes(StandardCharsets.UTF_8);
            HttpsURLConnection conn = (HttpsURLConnection) new URL(binding.endpoint).openConnection();
            try {
                active = conn;
                check();
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(CONNECT_TIMEOUT);
                conn.setReadTimeout(READ_TIMEOUT);
                conn.setUseCaches(false);
                conn.setInstanceFollowRedirects(false);
                conn.setDoOutput(true);
                conn.setFixedLengthStreamingMode(data.length);
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setRequestProperty("User-Agent", "PocketLive/0.80 (Android)");
                if (!binding.direct) conn.setRequestProperty("x-opencode-session", sessionId);
                GoCredential.authorize(conn, prefs, binding);
                check();
                try (OutputStream out = conn.getOutputStream()) {
                    check();
                    // TLS setup can outlive both the originating window and the user's consent.
                    ScreenCapture.Recheck fresh = ScreenCapture.recheck(service, source, anchors,
                        android.os.SystemClock.elapsedRealtime());
                    if (image != null && (fresh.status != ScreenCapture.Status.SAME
                            || !fresh.binding.imageSafe || !Hybrid.imagesAllowed(ctx))) throw new SourceChanged();
                    if (fresh.status != ScreenCapture.Status.SAME && fresh.status != ScreenCapture.Status.LAYOUT_CHANGED)
                        throw new SourceChanged();
                    if (!GoCredential.current(prefs, binding) || !Hybrid.visualAllowed(ctx))
                        throw new SecurityException("Provider changed");
                    check();
                    timing.request(binding.model);
                    out.write(data);
                }
                check();
                int code = conn.getResponseCode();
                ProviderErrors.check(code,binding.direct);
                return ProviderStream.read(conn.getInputStream(),524288,()->{
                    check();
                    if(!GoCredential.current(prefs,binding) || !Hybrid.visualAllowed(ctx))
                        throw new SecurityException();
                },timing);
            } finally {
                active = null;
                conn.disconnect();
            }
        }
    }
    /** One photo, one provider call. No screen data, tools, history or redirects. */
    static final class PhotoTransport {
        private final Context ctx; private final GoCredential.Binding binding;
        private final byte[] jpeg; private final PhotoField.Check check;
        private volatile HttpsURLConnection active; private volatile boolean cancelled;
        PhotoTransport(Context c,GoCredential.Binding b,byte[] j,PhotoField.Check k){ctx=c;binding=b;jpeg=j;check=k;}
        void cancel(){cancelled=true;HttpsURLConnection c=active;if(c!=null)CLEANUP.execute(c::disconnect);}
        private void verify()throws Exception{
            if(cancelled||Thread.currentThread().isInterrupted())throw new InterruptedException("cancelled");
            SharedPreferences p=Hybrid.prefs(ctx);
            if(binding==null||!GoCredential.current(p,binding)||!Hybrid.imagesAllowed(ctx)||!check.ok())
                throw new SecurityException("photo");
        }
        PhotoField.Reading complete(String field)throws Exception{
            if(jpeg==null||jpeg.length==0||jpeg.length>PhotoField.MAX_JPEG)throw new SecurityException("photo");
            verify();
            String url="data:image/jpeg;base64,"+android.util.Base64.encodeToString(jpeg,android.util.Base64.NO_WRAP);
            JSONArray content=new JSONArray()
                .put(new JSONObject().put("type","text").put("text","Read only this printed field: "+field))
                .put(new JSONObject().put("type","image_url").put("image_url",new JSONObject().put("url",url)));
            JSONArray messages=new JSONArray()
                .put(new JSONObject().put("role","system").put("content",PhotoField.prompt()))
                .put(new JSONObject().put("role","user").put("content",content));
            byte[] data=new JSONObject().put("stream",true).put("model",binding.model).put("max_tokens",160)
                .put("thinking",new JSONObject().put("type","disabled")).put("messages",messages)
                .toString().getBytes(StandardCharsets.UTF_8);
            HttpsURLConnection conn=(HttpsURLConnection)new URL(binding.endpoint).openConnection();
            try{
                active=conn;verify();
                conn.setRequestMethod("POST");conn.setConnectTimeout(CONNECT_TIMEOUT);conn.setReadTimeout(READ_TIMEOUT);
                conn.setUseCaches(false);conn.setInstanceFollowRedirects(false);conn.setDoOutput(true);
                conn.setFixedLengthStreamingMode(data.length);conn.setRequestProperty("Content-Type","application/json");
                conn.setRequestProperty("User-Agent","PocketLive/0.80 (Android)");
                if(!binding.direct)conn.setRequestProperty("x-opencode-session","photo-"+System.nanoTime());
                GoCredential.authorize(conn,Hybrid.prefs(ctx),binding);
                verify();
                try(OutputStream out=conn.getOutputStream()){verify();out.write(data);}
                verify();int code=conn.getResponseCode();ProviderErrors.check(code,binding.direct);
                String raw=ProviderStream.read(conn.getInputStream(),262144,()->verify());
                verify();
                return PhotoField.parse(raw);
            }finally{active=null;conn.disconnect();}
        }
    }
}
