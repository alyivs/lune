package app.lune;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Size;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.NotFoundException;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Camera QR reader: every frame goes straight to the decoder (ZXing), without taking a photo or waiting for focus.
 * Reads the instant the code enters the sight, at any angle, and also with inverted colors.
 */
final class QrScanner {
    private static final MainThread MAIN = new MainThread();

    private final Activity act;
    private final Consumer<String> result;
    private final Dialog dialog;
    private final TextureView preview;
    private final Overlay overlay;
    private final HandlerThread thread = new HandlerThread("qr");
    private Handler bg;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader reader;
    private CaptureRequest.Builder request;
    private boolean torch;
    private boolean closed;
    private volatile boolean found;
    private volatile boolean busy;
    private int frame;
    private long lastScan;
    private int sensor;
    private Size size;
    private final QRCodeReader qr = new QRCodeReader();
    private final Map<DecodeHintType, Object> fast = new EnumMap<>(DecodeHintType.class);
    private final Map<DecodeHintType, Object> deep = new EnumMap<>(DecodeHintType.class);

    private static final class MainThread extends Handler {
        MainThread() {
            super(Looper.getMainLooper());
        }
    }

    /** Opens the QR camera in fullscreen. result receives the read text, on the UI thread. */
    static void show(Activity act, Consumer<String> result) {
        new QrScanner(act, result);
    }

    private QrScanner(Activity act, Consumer<String> result) {
        this.act = act;
        this.result = result;
        List<BarcodeFormat> only = Collections.singletonList(BarcodeFormat.QR_CODE);
        fast.put(DecodeHintType.POSSIBLE_FORMATS, only);
        deep.put(DecodeHintType.POSSIBLE_FORMATS, only);
        deep.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);

        dialog = new Dialog(act, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        FrameLayout root = new FrameLayout(act);
        root.setBackgroundColor(0xFF000000);
        preview = new TextureView(act);
        root.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        overlay = new Overlay(act);
        root.addView(overlay, new FrameLayout.LayoutParams(-1, -1));

        int pad = Ui.dp(act, 14);
        BrowserIcon close = new BrowserIcon(act, BrowserIcon.CLOSE, 0xFFFFFFFF);
        close.setThin();
        close.setPadding(pad, pad, pad, pad);
        close.setBackground(Ui.round(0x66000000, Ui.dp(act, 26)));
        close.setContentDescription("close");
        close.setOnClickListener(v -> dialog.dismiss());
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(Ui.dp(act, 52), Ui.dp(act, 52), Gravity.TOP | Gravity.START);
        cl.setMargins(Ui.dp(act, 16), Ui.dp(act, 40), 0, 0);
        root.addView(close, cl);

        BrowserIcon flash = new BrowserIcon(act, BrowserIcon.BOLT, 0xFFFFFFFF);
        flash.setThin();
        flash.setPadding(pad, pad, pad, pad);
        flash.setBackground(Ui.round(0x66000000, Ui.dp(act, 26)));
        flash.setContentDescription("flashlight");
        flash.setOnClickListener(v -> {
            torch = !torch;
            flash.setColor(torch ? Ui.HONEY : 0xFFFFFFFF);
            flash.setBackground(Ui.round(torch ? Ui.a(Ui.HONEY, 0x44) : 0x66000000, Ui.dp(act, 26)));
            applyTorch();
        });
        FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(Ui.dp(act, 52), Ui.dp(act, 52), Gravity.TOP | Gravity.END);
        fl.setMargins(0, Ui.dp(act, 40), Ui.dp(act, 16), 0);
        root.addView(flash, fl);

        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        dialog.setOnDismissListener(d -> release());
        dialog.show();

        thread.start();
        bg = new Handler(thread.getLooper());
        preview.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture s, int width, int height) {
                open();
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture s, int width, int height) {
                transform();
            }

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture s) {
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture s) {
            }
        });
    }

    @android.annotation.SuppressLint("MissingPermission")
    private void open() {
        try {
            CameraManager cm = (CameraManager) act.getSystemService(Context.CAMERA_SERVICE);
            String id = null;
            CameraCharacteristics chosen = null;
            for (String c : cm.getCameraIdList()) {
                CameraCharacteristics ch = cm.getCameraCharacteristics(c);
                Integer facing = ch.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    id = c;
                    chosen = ch;
                    break;
                }
            }
            if (id == null) {
                dialog.dismiss();
                return;
            }
            Integer so = chosen.get(CameraCharacteristics.SENSOR_ORIENTATION);
            sensor = so == null ? 90 : so;
            StreamConfigurationMap map = chosen.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            size = pick(map.getOutputSizes(SurfaceTexture.class), map.getOutputSizes(ImageFormat.YUV_420_888));
            reader = ImageReader.newInstance(size.getWidth(), size.getHeight(), ImageFormat.YUV_420_888, 2);
            reader.setOnImageAvailableListener(this::frame, bg);
            transform();
            cm.openCamera(id, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(CameraDevice device) {
                    camera = device;
                    if (closed) {
                        device.close();
                        return;
                    }
                    start();
                }

                @Override
                public void onDisconnected(CameraDevice device) {
                    device.close();
                    MAIN.post(dialog::dismiss);
                }

                @Override
                public void onError(CameraDevice device, int error) {
                    device.close();
                    MAIN.post(dialog::dismiss);
                }
            }, bg);
        } catch (CameraAccessException | RuntimeException e) {
            dialog.dismiss();
        }
    }

    /** The size that serves both destinations (screen and analysis), with the ratio closest to the screen and around 1280 wide: light and sharp enough. */
    private Size pick(Size[] toScreen, Size[] toReader) {
        android.util.DisplayMetrics dm = act.getResources().getDisplayMetrics();
        float screen = Math.max(dm.widthPixels, dm.heightPixels) / (float) Math.min(dm.widthPixels, dm.heightPixels);
        List<Size> both = new ArrayList<>();
        for (Size s : toScreen) {
            for (Size r : toReader) {
                if (s.equals(r)) {
                    both.add(s);
                    break;
                }
            }
        }
        Size best = null;
        float bestScore = Float.MAX_VALUE;
        for (Size s : both) {
            if (s.getWidth() < 640 || s.getWidth() > 1920) {
                continue;
            }
            float aspect = s.getWidth() / (float) s.getHeight();
            float score = Math.abs(aspect - screen) * 10000 + Math.abs(s.getWidth() - 1280);
            if (score < bestScore) {
                bestScore = score;
                best = s;
            }
        }
        return best != null ? best : both.isEmpty() ? toScreen[0] : both.get(0);
    }

    private void start() {
        try {
            SurfaceTexture st = preview.getSurfaceTexture();
            st.setDefaultBufferSize(size.getWidth(), size.getHeight());
            Surface shown = new Surface(st);
            request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            request.addTarget(shown);
            request.addTarget(reader.getSurface());
            request.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            request.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
            camera.createCaptureSession(java.util.Arrays.asList(shown, reader.getSurface()), new CameraCaptureSession.StateCallback() {
                @Override
                public void onConfigured(CameraCaptureSession s) {
                    session = s;
                    if (closed) {
                        return;
                    }
                    try {
                        s.setRepeatingRequest(request.build(), null, bg);
                    } catch (CameraAccessException | IllegalStateException ignored) {
                    }
                }

                @Override
                public void onConfigureFailed(CameraCaptureSession s) {
                    MAIN.post(dialog::dismiss);
                }
            }, bg);
        } catch (CameraAccessException | RuntimeException e) {
            MAIN.post(dialog::dismiss);
        }
    }

    private void applyTorch() {
        if (request == null || session == null) {
            return;
        }
        bg.post(() -> {
            try {
                request.set(CaptureRequest.FLASH_MODE, torch ? CaptureRequest.FLASH_MODE_TORCH : CaptureRequest.FLASH_MODE_OFF);
                session.setRepeatingRequest(request.build(), null, bg);
            } catch (CameraAccessException | IllegalStateException | NullPointerException ignored) {
            }
        });
    }

    /** Straightens the image on screen and makes it cover everything (like a regular camera). */
    private void transform() {
        if (size == null || preview.getWidth() == 0) {
            return;
        }
        int rotation = act.getWindowManager().getDefaultDisplay().getRotation();
        float vw = preview.getWidth();
        float vh = preview.getHeight();
        Matrix m = new Matrix();
        RectF view = new RectF(0, 0, vw, vh);
        float cx = view.centerX();
        float cy = view.centerY();
        if (rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270) {
            RectF buffer = new RectF(0, 0, size.getHeight(), size.getWidth());
            buffer.offset(cx - buffer.centerX(), cy - buffer.centerY());
            m.setRectToRect(view, buffer, Matrix.ScaleToFit.FILL);
            float scale = Math.max(vh / size.getHeight(), vw / size.getWidth());
            m.postScale(scale, scale, cx, cy);
            m.postRotate(90 * (rotation - 2), cx, cy);
        } else if (rotation == Surface.ROTATION_180) {
            m.postRotate(180, cx, cy);
        }
        // Upright, the chosen ratio is already the screen's: it only needs to cover without stretching.
        if (rotation == Surface.ROTATION_0 || rotation == Surface.ROTATION_180) {
            float pw = Math.min(size.getWidth(), size.getHeight());
            float ph = Math.max(size.getWidth(), size.getHeight());
            Matrix cover = new Matrix();
            // The TextureView already stretched the image to the screen: undoes the ratio difference by cropping the excess.
            float sx = (vw / vh) / (pw / ph);
            if (sx > 1f) {
                cover.postScale(1f, sx, cx, cy);
            } else if (sx < 1f) {
                cover.postScale(1f / sx, 1f, cx, cy);
            }
            m.postConcat(cover);
        }
        preview.setTransform(m);
    }

    private volatile byte[] pixels = new byte[0];

    /** Checks the frames at most ~15 times a second: the camera delivers 30-60 a second and decoding every one of them costs battery for no extra reach. */
    private static final long MIN_FRAME_GAP = 60L;

    /** Each frame: reads only the brightness (Y plane), without converting colors, and ignores frames that arrive while one is still being read. */
    private void frame(ImageReader r) {
        Image image = null;
        try {
            image = r.acquireLatestImage();
            if (image == null || found || closed || busy) {
                return;
            }
            long now = android.os.SystemClock.uptimeMillis();
            if (now - lastScan < MIN_FRAME_GAP) {
                return;
            }
            lastScan = now;
            Image.Plane plane = image.getPlanes()[0];
            ByteBuffer buffer = plane.getBuffer();
            int stride = plane.getRowStride();
            int w = image.getWidth();
            int h = image.getHeight();
            int need = stride * h;
            byte[] data = pixels;
            if (data.length != need) {
                data = new byte[need];
                pixels = data;
            }
            int n = Math.min(need, buffer.remaining());
            buffer.get(data, 0, n);
            if (n < need) {
                java.util.Arrays.fill(data, n, need, (byte) 0);
            }
            busy = true;
            decode(data, stride, w, h);
        } catch (RuntimeException ignored) {
        } finally {
            if (image != null) {
                image.close();
            }
            busy = false;
        }
    }

    private void decode(byte[] data, int stride, int w, int h) {
        frame++;
        PlanarYUVLuminanceSource source = new PlanarYUVLuminanceSource(data, stride, h, 0, 0, w, h, false);
        // Almost every frame goes the fast route; every now and then it tries the careful mode and the inverted colors one.
        boolean careful = frame % 4 == 0;
        String text = read(new BinaryBitmap(new HybridBinarizer(source)), careful ? deep : fast);
        if (text == null && frame % 3 == 0) {
            text = read(new BinaryBitmap(new HybridBinarizer(source.invert())), fast);
        }
        if (text != null && !text.isEmpty()) {
            found = true;
            String value = text;
            MAIN.post(() -> hit(value));
        }
    }

    private String read(BinaryBitmap bitmap, Map<DecodeHintType, Object> hints) {
        try {
            return qr.decode(bitmap, hints).getText();
        } catch (NotFoundException | com.google.zxing.ChecksumException | com.google.zxing.FormatException e) {
            return null;
        } finally {
            qr.reset();
        }
    }

    private void hit(String text) {
        if (closed) {
            return;
        }
        overlay.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
        overlay.found();
        // A moment to see the sight light up, then it hands it over.
        MAIN.postDelayed(() -> {
            dialog.dismiss();
            result.accept(text);
        }, 220L);
    }

    private void release() {
        closed = true;
        try {
            if (session != null) {
                session.close();
            }
            if (camera != null) {
                camera.close();
            }
            if (reader != null) {
                reader.close();
            }
        } catch (RuntimeException ignored) {
        }
        thread.quitSafely();
    }

    /** Darkens around the sight, draws the four corners and lights up when it finds the code. */
    private static final class Overlay extends View {
        private final Paint dim = new Paint();
        private final Paint corner = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path hole = new Path();
        private final Path edge = new Path();
        private final RectF box = new RectF();
        private final float r;
        private float glow;
        /** Sight geometry cached per view size: the hole path was rebuilt on every draw (including the found animation). */
        private int holeW = -1, holeH = -1;
        private float side;

        Overlay(Context c) {
            super(c);
            dim.setColor(0x99000000);
            corner.setStyle(Paint.Style.STROKE);
            corner.setStrokeCap(Paint.Cap.ROUND);
            corner.setStrokeWidth(Ui.dp(c, 4));
            r = Ui.dp(c, 26);
        }

        void found() {
            animate().cancel();
            android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0f, 1f);
            a.setDuration(200L);
            a.addUpdateListener(v -> {
                glow = (float) v.getAnimatedValue();
                invalidate();
            });
            a.start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (holeW != (int) w || holeH != (int) h) {
                holeW = (int) w;
                holeH = (int) h;
                side = Math.min(w, h) * 0.68f;
                box.set((w - side) / 2f, (h - side) / 2f - h * 0.04f, (w + side) / 2f, (h + side) / 2f - h * 0.04f);
                hole.reset();
                hole.addRect(0, 0, w, h, Path.Direction.CW);
                hole.addRoundRect(box, r, r, Path.Direction.CCW);
            }
            canvas.drawPath(hole, dim);
            // Corners: each one is an arc with two straight ends.
            int base = 0xFFFFFFFF;
            corner.setColor(blend(base, Ui.HONEY, glow));
            float len = side * 0.16f;
            for (int i = 0; i < 4; i++) {
                float x = (i & 1) == 0 ? box.left : box.right;
                float y = i < 2 ? box.top : box.bottom;
                float dx = (i & 1) == 0 ? 1f : -1f;
                float dy = i < 2 ? 1f : -1f;
                // Two straight ends and the corner curve between them.
                edge.reset();
                edge.moveTo(x, y + dy * (r + len));
                edge.lineTo(x, y + dy * r);
                edge.quadTo(x, y, x + dx * r, y);
                edge.lineTo(x + dx * (r + len), y);
                canvas.drawPath(edge, corner);
            }
        }

        private static final android.animation.ArgbEvaluator ARGB = new android.animation.ArgbEvaluator();

        private static int blend(int a, int b, float t) {
            return (int) ARGB.evaluate(t, a, b);
        }
    }
}
