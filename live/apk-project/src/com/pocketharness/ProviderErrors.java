package com.pocketharness.live;

import java.io.IOException;
import java.net.SocketTimeoutException;

/** Never echo HTTP bodies, URLs or exception text in the overlay. */
final class ProviderErrors {
    private ProviderErrors() {}
    static final class Status extends IOException {
        final int code;
        final boolean direct;
        Status(int code, boolean direct) { this.code=code; this.direct=direct; }
    }
    static void check(int code, boolean direct) throws IOException {
        if(code!=200) throw new Status(code,direct);
    }
    static String message(Throwable error) {
        if(error instanceof Status) {
            Status status=(Status)error;
            String name=Hybrid.providerName(status.direct);
            switch(status.code) {
                case 401: return name+" rejected the key. Replace it in Pocket Live.";
                case 402: return "Check your "+name+" balance or allowance.";
                case 403: return "Check model access in your "+name+" account.";
                case 404: return "The selected model is unavailable on "+name+".";
                case 429: return name+" is rate limited. Try again later.";
                default: return name+" request failed ("+status.code+").";
            }
        }
        if(error instanceof SecurityException) return "Check your saved key and sharing settings in Pocket Live.";
        if(error instanceof SocketTimeoutException) return "The provider timed out. Try again.";
        if(error instanceof org.json.JSONException) return "I couldn’t verify that plan.";
        return "Can’t reach the provider. Check your connection.";
    }
}
