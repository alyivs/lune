package app.lune;

import android.content.Context;
import android.graphics.Rect;
import android.view.ActionMode;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.webkit.WebView;

/** WebView that can hold the "window vanished" notice, so the sound doesn't stop when leaving the app. */
final class MediaWebView extends WebView {
    private boolean keepVisible;
    private boolean held;

    MediaWebView(Context context) {
        super(context);
    }

    /** Where the finger last touched, in view pixels (to find the video underneath it). */
    float lastX, lastY;

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
            lastX = e.getX();
            lastY = e.getY();
        }
        return super.dispatchTouchEvent(e);
    }

    /** Receives the marked text when the magnifier in the selection menu is tapped. */
    java.util.function.Consumer<String> search;

    private static final int SEARCH_ID = 0x62320001;
    private static final String SELECTION_JS = "(function(){var s=String(window.getSelection()),e=document.activeElement;"
            + "if(!s&&e&&e.selectionStart!=null)s=e.value.substring(e.selectionStart,e.selectionEnd);"
            + "return s.trim().slice(0,500);})()";

    /** The marked text, read as soon as the selection appears: on tap it's already at hand, without waiting for the page. */
    private String picked = "";
    private boolean reading;

    private void readSelection(java.util.function.Consumer<String> then) {
        evaluateJavascript(SELECTION_JS, json -> {
            try {
                // The result is already a JSON value: tokenizing it directly gives the same text the old
                // "[" + json + "]" wrapping produced, without copying the string or parsing an array.
                Object v = new org.json.JSONTokener(json == null ? "\"\"" : json).nextValue();
                then.accept(v instanceof String ? (String) v
                        : v == null || v == org.json.JSONObject.NULL ? "" : String.valueOf(v));
            } catch (Exception ignored) {
                then.accept("");
            }
        });
    }

    private long lastReadAt;

    /** Keeps the saved text up to date while the handles change the selection. */
    private void remember() {
        if (reading) {
            return;
        }
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastReadAt < 200) {
            // The framework asks for the content rect on nearly every frame of a handle drag:
            // re-reading the selection that often is wasteful JS, so at most once per 200 ms.
            // The selection may have moved meanwhile, so the saved text is dropped: a tap
            // right after a drag re-reads it fresh (searchFor fallback) instead of using a stale term.
            picked = "";
            return;
        }
        lastReadAt = now;
        reading = true;
        readSelection(text -> {
            reading = false;
            picked = text;
        });
    }

    private void searchFor(String text) {
        if (!text.isEmpty() && search != null) {
            search.accept(text);
        }
    }

    /** The WebView's selection menu doesn't bring search: we add the item here. */
    @Override
    public ActionMode startActionMode(ActionMode.Callback inner, int type) {
        return super.startActionMode(new ActionMode.Callback2() {
            private void offer(Menu menu) {
                if (search != null && menu.findItem(SEARCH_ID) == null) {
                    // as an emoji: the floating menu on many devices doesn't draw icons
                    MenuItem item = menu.add(Menu.NONE, SEARCH_ID, 0, "🔍");
                    item.setContentDescription("search");
                    item.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
                }
            }

            @Override
            public boolean onCreateActionMode(ActionMode mode, Menu menu) {
                boolean ok = inner.onCreateActionMode(mode, menu);
                offer(menu);
                picked = "";
                remember();
                return ok;
            }

            @Override
            public boolean onPrepareActionMode(ActionMode mode, Menu menu) {
                boolean changed = inner.onPrepareActionMode(mode, menu);
                offer(menu);
                return changed;
            }

            @Override
            public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
                if (item.getItemId() != SEARCH_ID) {
                    return inner.onActionItemClicked(mode, item);
                }
                if (picked.isEmpty()) {
                    readSelection(text -> {
                        searchFor(text);
                        mode.finish();
                    });
                } else {
                    String text = picked;
                    mode.finish();
                    searchFor(text);
                }
                return true;
            }

            @Override
            public void onDestroyActionMode(ActionMode mode) {
                inner.onDestroyActionMode(mode);
            }

            @Override
            public void onGetContentRect(ActionMode mode, View view, Rect out) {
                remember();
                if (inner instanceof ActionMode.Callback2) {
                    ((ActionMode.Callback2) inner).onGetContentRect(mode, view, out);
                } else {
                    super.onGetContentRect(mode, view, out);
                }
            }
        }, type);
    }

    void keepVisible() {
        keepVisible = true;
    }

    /** The app came back to the front: the system goes back to notifying normally. */
    void resumeVisibility() {
        keepVisible = false;
        held = false;
    }

    /** Sound ended with the app off screen: delivers the notice that was being held. */
    void releaseHidden() {
        keepVisible = false;
        if (held) {
            held = false;
            super.onWindowVisibilityChanged(View.GONE);
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        if (keepVisible && visibility != View.VISIBLE) {
            held = true;
            return;
        }
        held = false;
        super.onWindowVisibilityChanged(visibility);
    }

    /**
     * Hidden tabs keep their WebView detached (paused). Telling the engine the renderer is waived lets the system
     * reclaim it first under memory pressure instead of keeping every background tab as important; onResume restores it.
     */
    @Override
    public void onPause() {
        super.onPause();
        setRendererPriority(android.webkit.WebView.RENDERER_PRIORITY_WAIVED);
    }

    @Override
    public void onResume() {
        super.onResume();
        setRendererPriority(android.webkit.WebView.RENDERER_PRIORITY_IMPORTANT);
    }

    private void setRendererPriority(int priority) {
        try {
            setRendererPriorityPolicy(priority, false);
        } catch (RuntimeException ignored) {
            // Older or unusual WebView builds without the policy: keeps the default behavior.
        }
    }
}
