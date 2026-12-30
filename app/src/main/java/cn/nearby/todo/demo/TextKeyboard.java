package cn.nearby.todo.demo;

import android.content.Context;
import android.os.Build;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.view.View;

final class TextKeyboard {
    private TextKeyboard() {}

    static void show(View field) {
        field.requestFocus();
        InputMethodManager ime=(InputMethodManager)field.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        field.post(() -> {
            if(!field.isAttachedToWindow() || !field.hasFocus())return;
            ime.showSoftInput(field,0);
        });
        // Some IMEs report visible with only a one-pixel inset. Retry once after the animation.
        if(Build.VERSION.SDK_INT>=30)field.postDelayed(() -> {
            if(!field.isAttachedToWindow() || !field.hasWindowFocus() || !field.hasFocus())return;
            WindowInsets insets=field.getRootWindowInsets();
            if(insets==null || !insets.isVisible(WindowInsets.Type.ime()))return;
            if(insets.getInsets(WindowInsets.Type.ime()).bottom<=1){
                ime.restartInput(field);
                ime.showSoftInput(field,0);
            }
        },500);
    }
}
