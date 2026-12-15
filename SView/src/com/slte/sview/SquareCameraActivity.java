package com.slte.sview;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Camera;
import android.media.MediaActionSound;
import android.media.MediaScannerConnection;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

@SuppressWarnings("deprecation")
public class SquareCameraActivity extends Activity implements TextureView.SurfaceTextureListener {
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private Camera mCamera;
    private TextureView mTextureView;
    private TextView mStatusView;
    private volatile boolean mTaking = false;
    private volatile boolean mPaused = false;
    private MediaActionSound mShutterSound;
    private int mPrevW = 640, mPrevH = 480;

    private final BroadcastReceiver mCloseReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            finish();
        }
    };

    private int dp(int v) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        overridePendingTransition(0, 0);
        setShowWhenLocked(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        mShutterSound = new MediaActionSound();
        mShutterSound.load(MediaActionSound.SHUTTER_CLICK);
        registerReceiver(mCloseReceiver, new IntentFilter(SViewActivity.ACTION_COVER_OPEN));

        FrameLayout outer = new FrameLayout(this);
        outer.setBackgroundColor(Color.BLACK);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        FrameLayout.LayoutParams boxLp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        if (getResources().getDisplayMetrics().heightPixels > 900) boxLp.setMargins(25, 10, 35, 650);
        outer.addView(root, boxLp);

        mTextureView = new TextureView(this);
        mTextureView.setSurfaceTextureListener(this);
        root.addView(mTextureView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        mStatusView = new TextView(this);
        mStatusView.setTextColor(Color.WHITE);
        mStatusView.setTextSize(13);
        mStatusView.setGravity(Gravity.CENTER);
        mStatusView.setVisibility(View.GONE);
        root.addView(mStatusView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        TextView closeBtn = new TextView(this);
        closeBtn.setText(getString(R.string.btn_back));
        closeBtn.setTextColor(Color.WHITE);
        closeBtn.setTextSize(13);
        closeBtn.setGravity(Gravity.CENTER);
        GradientDrawable closeBg = new GradientDrawable();
        closeBg.setColor(0xAA000000);
        closeBg.setCornerRadius(dp(18));
        closeBtn.setBackground(closeBg);
        closeBtn.setPadding(dp(14), dp(8), dp(14), dp(8));
        closeBtn.setOnClickListener(v -> finish());
        FrameLayout.LayoutParams closeLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        closeLp.gravity = Gravity.TOP | Gravity.START;
        closeLp.setMargins(dp(14), dp(12), 0, 0);
        root.addView(closeBtn, closeLp);

        TextView shutter = new TextView(this);
        shutter.setText("●");
        shutter.setTextColor(Color.BLACK);
        shutter.setTextSize(22);
        shutter.setGravity(Gravity.CENTER);
        GradientDrawable shBg = new GradientDrawable();
        shBg.setShape(GradientDrawable.OVAL);
        shBg.setColor(0xEEFFFFFF);
        shBg.setStroke(dp(3), 0xAA000000);
        shutter.setBackground(shBg);
        shutter.setOnClickListener(v -> takePhoto());
        FrameLayout.LayoutParams shLp = new FrameLayout.LayoutParams(dp(58), dp(58));
        shLp.gravity = Gravity.CENTER_VERTICAL | Gravity.END;
        shLp.setMargins(0, 0, dp(18), 0);
        root.addView(shutter, shLp);

        setContentView(outer);
    }

    private void applyAspectTransform(int viewW, int viewH) {
        if (viewW <= 0 || viewH <= 0 || mPrevW <= 0 || mPrevH <= 0) return;
        float camW = mPrevH;
        float camH = mPrevW;
        float scaleX = 1f, scaleY = 1f;
        float viewRatio = (float) viewW / viewH;
        float camRatio = camW / camH;
        if (camRatio > viewRatio) {
            scaleX = camRatio / viewRatio;
        } else {
            scaleY = viewRatio / camRatio;
        }
        Matrix m = new Matrix();
        m.setScale(scaleX, scaleY, viewW / 2f, viewH / 2f);
        mTextureView.setTransform(m);
    }

    private void openCameraAsync(final SurfaceTexture surface, final int width, final int height) {
        new Thread(() -> {
            try {
                Camera cam = Camera.open(0);
                if (mPaused) {
                    cam.release();
                    return;
                }
                cam.setDisplayOrientation(90);
                Camera.Parameters p = cam.getParameters();

                List<Camera.Size> prevSizes = p.getSupportedPreviewSizes();
                if (prevSizes != null && !prevSizes.isEmpty()) {
                    Camera.Size bestPrev = prevSizes.get(0);
                    for (Camera.Size s : prevSizes) {
                        if (s.width <= 1280 && s.height <= 960 &&
                                s.width * s.height > bestPrev.width * bestPrev.height) {
                            bestPrev = s;
                        }
                    }
                    p.setPreviewSize(bestPrev.width, bestPrev.height);
                    mPrevW = bestPrev.width;
                    mPrevH = bestPrev.height;
                }

                List<Camera.Size> picSizes = p.getSupportedPictureSizes();
                if (picSizes != null && !picSizes.isEmpty()) {
                    Camera.Size best = picSizes.get(0);
                    for (Camera.Size s : picSizes) {
                        if (s.width * s.height > best.width * best.height) best = s;
                    }
                    p.setPictureSize(best.width, best.height);
                }

                if (p.getSupportedFocusModes() != null &&
                        p.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                    p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
                }
                cam.setParameters(p);
                cam.setPreviewTexture(surface);
                cam.startPreview();

                mCamera = cam;
                mHandler.post(() -> {
                    mStatusView.setVisibility(View.GONE);
                    applyAspectTransform(width, height);
                });
            } catch (Throwable t) {
                mHandler.post(() -> {
                    mStatusView.setVisibility(View.VISIBLE);
                    mStatusView.setText(getString(R.string.cam_unavailable, t.getMessage()));
                });
            }
        }).start();
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
        mPaused = false;
        openCameraAsync(surface, width, height);
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {
        applyAspectTransform(width, height);
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
        releaseCamera();
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture surface) {}

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            takePhoto();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void takePhoto() {
        if (mCamera == null || mTaking) return;
        mTaking = true;
        Toast.makeText(this, getString(R.string.cam_snap), Toast.LENGTH_SHORT).show();
        mHandler.postDelayed(() -> mTaking = false, 4000);
        try {
            mCamera.takePicture(() -> {
                if (mShutterSound != null) mShutterSound.play(MediaActionSound.SHUTTER_CLICK);
            }, null, (data, camera) -> {
                new Thread(() -> saveSquarePhoto(data)).start();
                try { camera.startPreview(); } catch (Throwable ignored) {}
                mTaking = false;
            });
        } catch (Throwable t) {
            mTaking = false;
            Toast.makeText(this, getString(R.string.cam_err_shot), Toast.LENGTH_SHORT).show();
        }
    }

    private void saveSquarePhoto(byte[] data) {
        try {
            Bitmap src = BitmapFactory.decodeByteArray(data, 0, data.length);
            Matrix m = new Matrix();
            m.postRotate(90);
            Bitmap rot = Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
            if (rot != src) src.recycle();

            int side = Math.min(rot.getWidth(), rot.getHeight());
            int x = (rot.getWidth() - side) / 2;
            int y = (rot.getHeight() - side) / 2;
            Bitmap sq = Bitmap.createBitmap(rot, x, y, side, side);
            if (sq != rot) rot.recycle();

            File dir = new File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DCIM), "Camera");
            if (!dir.exists()) dir.mkdirs();
            String name = "SVIEW_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                    .format(new Date()) + ".jpg";
            File out = new File(dir, name);
            try (FileOutputStream fos = new FileOutputStream(out)) {
                sq.compress(Bitmap.CompressFormat.JPEG, 92, fos);
            }
            sq.recycle();
            MediaScannerConnection.scanFile(this, new String[]{out.getAbsolutePath()}, null, null);
            mHandler.post(() -> Toast.makeText(this, getString(R.string.cam_saved, name), Toast.LENGTH_SHORT).show());
        } catch (Throwable t) {
            mHandler.post(() -> Toast.makeText(this, getString(R.string.cam_err_save, t.getMessage()), Toast.LENGTH_SHORT).show());
        }
    }

    private void releaseCamera() {
        Camera cam = mCamera;
        mCamera = null;
        if (cam != null) {
            try {
                cam.stopPreview();
                cam.release();
            } catch (Throwable ignored) {}
        }
    }

    @Override
    protected void onPause() {
        mPaused = true;
        releaseCamera();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        try { unregisterReceiver(mCloseReceiver); } catch (Throwable ignored) {}
        releaseCamera();
        if (mShutterSound != null) { mShutterSound.release(); mShutterSound = null; }
        super.onDestroy();
    }
}
