package dev.local.essentials;

import android.content.Context;
import android.view.Gravity;
import android.widget.Toast;

/** Small transient messages, lifted above the bottom controls. */
final class Notify {

    private Notify() {}

    static void show(Context c, String text) {
        try {
            Toast t = Toast.makeText(c, text, Toast.LENGTH_SHORT);
            // Clear the thumb zone and any pill button at the bottom edge.
            t.setGravity(Gravity.BOTTOM, 0, Theme.dp(c, 112));
            t.show();
        } catch (Throwable t) {
            Toast.makeText(c, text, Toast.LENGTH_SHORT).show();
        }
    }

    static void longShow(Context c, String text) {
        try {
            Toast t = Toast.makeText(c, text, Toast.LENGTH_LONG);
            t.setGravity(Gravity.BOTTOM, 0, Theme.dp(c, 112));
            t.show();
        } catch (Throwable t) {
            Toast.makeText(c, text, Toast.LENGTH_LONG).show();
        }
    }
}
