package com.pocketharness.live;

import android.content.Context;
import android.graphics.Color;
import android.os.Build;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.EditText;

/** One field for typing, partial dictation and correcting pending commands. */
final class CommandField extends EditText {
    Runnable dismiss;
    CommandField(Context context, LiveStyle style) {
        super(context);
        setBackground(null);
        setTextColor(Color.WHITE);
        setHintTextColor(0xffb7b8bc);
        setHint("Ask Pocket Live");
        setTypeface(style.font(false));
        setTextSize(17);
        setMaxLines(4);
        setMinHeight(style.dp(48));
        setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        setPadding(style.dp(8),style.dp(10),style.dp(6),style.dp(10));
        setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES |
            InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        if (Build.VERSION.SDK_INT>=26) setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO);
        setFilters(new InputFilter[]{new InputFilter.LengthFilter(1000)});
    }
    @Override public boolean onKeyPreIme(int code,KeyEvent event) {
        if (code==KeyEvent.KEYCODE_BACK && dismiss!=null) {
            if (event.getAction()==KeyEvent.ACTION_UP) dismiss.run();
            return true;
        }
        return super.onKeyPreIme(code,event);
    }
    String command() { return getText().toString().trim(); }
    void replace(String text) {
        setText(text);
        setSelection(length());
    }
}
