package app.lune;

import android.content.Context;
import android.widget.Toast;

/** Short notice, like on neon. */
final class Notice {
    private Notice() {
    }

    static void show(Context context, String text) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show();
    }
}
