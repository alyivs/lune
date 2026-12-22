package app.lune;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

/** Miniature of a download notice, stopped past the middle. */
final class NoticeCard extends View {
    private final SceneNotice scene;
    private final float density;

    NoticeCard(Context c, int look) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        scene = SceneNotice.of(c, look);
        scene.calm();
        scene.layout(0, 0, Math.round(scene.wide() * density), Math.round(scene.tall() * density));
        scene.set(DownloadNotice.demoPic(c), "photo.jpg", "5.0 MB / 8.0 MB", "62%", 0.62f, false, true);
    }

    @Override
    protected void onDraw(Canvas c) {
        float k = Math.min(1f, Math.min(getWidth() / (scene.wide() * density), getHeight() / (scene.tall() * density)));
        c.translate((getWidth() - scene.wide() * density * k) / 2f, (getHeight() - scene.tall() * density * k) / 2f);
        c.scale(k, k);
        scene.draw(c);
    }
}
