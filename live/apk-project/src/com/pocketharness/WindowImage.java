package com.pocketharness.live;

import android.accessibilityservice.AccessibilityService;
import android.graphics.*;
import android.hardware.HardwareBuffer;
import android.os.*;
import android.util.Base64;
import android.view.accessibility.AccessibilityWindowInfo;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.*;

/** One app window, in memory only. Never fall back to capturing the display. */
final class WindowImage {
    private WindowImage() {}

    static String capture(HarnessService service, ScreenBinding binding) throws InterruptedException {
        if (Build.VERSION.SDK_INT < 34 || binding == null || !binding.imageSafe
                || !Hybrid.imagesAllowed(service) || Looper.myLooper() == Looper.getMainLooper()
                || ScreenCapture.unsafeWindow(service, binding.window) != null) return null;
        try {
            for (AccessibilityWindowInfo w : service.getWindows()) {
                if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION
                        || !binding.window.endsWith(" / " + w.getId())) continue;
                Rect bounds = new Rect();
                w.getBoundsInScreen(bounds);
                if (bounds.isEmpty() || (long)bounds.width()*bounds.height() > 10000000L) return null;
                CompletableFuture<AccessibilityService.ScreenshotResult> pending = new CompletableFuture<>();
                service.takeScreenshotOfWindow(w.getId(), service.getMainExecutor(),
                    new AccessibilityService.TakeScreenshotCallback() {
                        public void onFailure(int error) { pending.complete(null); }
                        public void onSuccess(AccessibilityService.ScreenshotResult result) {
                            if (!pending.complete(result)) result.getHardwareBuffer().close();
                        }
                    });
                AccessibilityService.ScreenshotResult result;
                try {
                    result = pending.get(1600, TimeUnit.MILLISECONDS);
                } catch (InterruptedException | TimeoutException error) {
                    pending.thenAccept(late -> { if (late != null) late.getHardwareBuffer().close(); });
                    throw error;
                }
                if (result == null) return null;
                try (HardwareBuffer buffer = result.getHardwareBuffer()) {
                    if (buffer.getWidth() != bounds.width() || buffer.getHeight() != bounds.height()) return null;
                    Bitmap hardware = Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace());
                    if (hardware == null) return null;
                    try {
                        Bitmap pixels = hardware.copy(Bitmap.Config.ARGB_8888, false);
                        if (pixels == null) return null;
                        try { return render(pixels, bounds, binding); }
                        finally { pixels.recycle(); }
                    } finally { hardware.recycle(); }
                }
            }
        } catch (RuntimeException | TimeoutException | ExecutionException unavailable) {
            // Secure window, unsupported surface or unavailable service. Use redacted labels only.
        }
        return null;
    }

    static String render(Bitmap original, Rect window, ScreenBinding binding) {
        if (!binding.imageSafe || binding.anchors.isEmpty() || window.width() != original.getWidth()
                || window.height() != original.getHeight()) return null;
        float scale = Math.min(1f, 1120f / Math.max(window.width(), window.height()));
        int width = Math.round(window.width()*scale), height = Math.round(window.height()*scale);
        if (width < 80 || height < 80) return null;
        Bitmap marked = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(marked);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            canvas.drawBitmap(original, null, new Rect(0, 0, width, height), paint);
            paint.setTextSize(15);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            for (ScreenBinding.Anchor a : binding.anchors) {
                Rect box = new Rect(a.x1,a.y1,a.x2,a.y2);
                if (!box.intersect(window)) return null;
                box.offset(-window.left, -window.top);
                float left = box.left*scale, top = box.top*scale;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.6f);
                paint.setColor(0xff14b8a6);
                canvas.drawRect(left,top,box.right*scale,box.bottom*scale,paint);
                float tag = paint.measureText(a.id)+10;
                float x = Math.min(width-tag, left), y = top >= 22 ? top-22 : top;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xff073946);
                canvas.drawRoundRect(x,y,x+tag,y+21,5,5,paint);
                paint.setColor(Color.WHITE);
                canvas.drawText(a.id,x+5,y+16,paint);
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            if (!marked.compress(Bitmap.CompressFormat.JPEG, 78, bytes) || bytes.size()>350*1024) return null;
            return "data:image/jpeg;base64," + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP);
        } finally { marked.recycle(); }
    }
}
