package com.slte.sview;

import android.app.Activity;
import android.app.KeyguardManager;
import android.app.StatusBarManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.WallpaperManager;
import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class SViewActivity extends Activity {
    public static final String ACTION_COVER_OPEN = "com.slte.sview.ACTION_COVER_OPEN";
    private static final String PREFS = "sview_prefs";
    private static final String KEY_THEME = "theme_idx";

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private FrameLayout mOuterFrame;
    private FrameLayout mRootBg;
    private ImageView mBgImage;
    private View mWallpaperScrim;
    private MediaController mActiveController;
    private String mLastArtKey = "";
    private Bitmap mCurrentArt = null;
    private final MediaController.Callback mMediaCallback = new MediaController.Callback() {
        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            mHandler.post(() -> updateMediaUi());
        }
        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            mHandler.post(() -> updateMediaUi());
        }
    };
    private final MediaSessionManager.OnActiveSessionsChangedListener mSessionsListener =
            controllers -> mHandler.post(() -> updateMediaUi());
    private SnapPager mPager;
    private final TextView[] mDots = new TextView[4];
    private TextView mBatteryView, mLockBatteryView, mLockNotifView;
    private LinearLayout mShellView, mLockOverlay, mVolOverlay;
    private SeekBar mVolBar;
    private TextView mVolText;
    private int mVolStream = AudioManager.STREAM_MUSIC;
    private final Runnable mHideVolRunnable = () -> {
        if (mVolOverlay != null) mVolOverlay.setVisibility(View.GONE);
    };
    private boolean mLocked = false;
    private volatile boolean mOverscanRequested = false;

    private TextView mBtnWifi, mBtnBt, mBtnSound, mBtnTorchMain, mBtnTorchQuick;
    private SeekBar mBrightnessBar;
    private TextView mMediaTitle, mMediaArtist;
    private VectorIconView mMediaPlayIcon;
    private boolean mTorchOn = false;
    private String mTorchCamId;
    private int mThemeIdx = 0;

    private LinearLayout mNotifList;
    private LinearLayout mAppsContainer;

    private final BroadcastReceiver mCloseReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            finishAndRemoveTask();
            overridePendingTransition(0, 0);
        }
    };

    private final BroadcastReceiver mStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                setLocked(true);
                return;
            }
            if (Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
                int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                        || status == BatteryManager.BATTERY_STATUS_FULL;
                int pct = (level >= 0 && scale > 0) ? (level * 100 / scale) : 0;
                String bat = (charging ? "+ " : "") + pct + "%";
                if (mBatteryView != null) mBatteryView.setText(bat);
                if (mLockBatteryView != null) mLockBatteryView.setText(bat);
            }
            setStatusBarExpandDisabled(true);
        updateTogglesUi();
        }
    };

    private int dp(int v) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private GradientDrawable pill(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private int mInsetL = 0, mInsetT = 0, mInsetR = 0, mInsetB = 0;

    private void setStatusBarExpandDisabled(boolean disable) {
        try {
            StatusBarManager sbm = (StatusBarManager) getSystemService(Context.STATUS_BAR_SERVICE);
            if (sbm != null) {
                sbm.disable(disable ? StatusBarManager.DISABLE_EXPAND : StatusBarManager.DISABLE_NONE);
            }
        } catch (Throwable ignored) {}
    }

    private void updateWindowBox() {
        if (mRootBg == null) return;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        lp.setMargins(
                Math.max(25, mInsetL),
                Math.max(10, mInsetT),
                Math.max(35, mInsetR),
                Math.max(650, mInsetB));
        mRootBg.setLayoutParams(lp);
        mRootBg.requestLayout();
    }

    private void sendDaemonCmd(final String cmd, final Runnable after) {
        new Thread(() -> {
            try (LocalSocket sock = new LocalSocket()) {
                sock.connect(new LocalSocketAddress("/dev/socket/sviewd",
                        LocalSocketAddress.Namespace.FILESYSTEM));
                sock.getOutputStream().write((cmd + "\n").getBytes());
                sock.getOutputStream().flush();
                byte[] buf = new byte[16];
                sock.getInputStream().read(buf);
            } catch (Throwable ignored) {}
            if (after != null) mHandler.post(after);
        }).start();
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        updateWindowBox();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        overridePendingTransition(0, 0);
        setShowWhenLocked(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_FULLSCREEN);

        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        mThemeIdx = sp.getInt(KEY_THEME, 0);
        initTorch();

        mOuterFrame = new FrameLayout(this);
        mOuterFrame.setBackgroundColor(Color.BLACK);

        mRootBg = new FrameLayout(this);
        mBgImage = new ImageView(this);
        mBgImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mBgImage.setVisibility(View.GONE);
        mRootBg.addView(mBgImage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mWallpaperScrim = new View(this);
        mRootBg.addView(mWallpaperScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mShellView = new LinearLayout(this);
        mShellView.setOrientation(LinearLayout.VERTICAL);

        LinearLayout dotBar = new LinearLayout(this);
        dotBar.setOrientation(LinearLayout.HORIZONTAL);
        dotBar.setGravity(Gravity.CENTER);
        dotBar.setPadding(0, dp(4), 0, dp(2));
        for (int i = 0; i < 4; i++) {
            final int page = i;
            TextView dot = new TextView(this);
            dot.setText("●");
            dot.setTextSize(8);
            dot.setPadding(dp(5), 0, dp(5), 0);
            dot.setTextColor(i == 0 ? Color.WHITE : 0x55FFFFFF);
            dot.setOnClickListener(v -> mPager.scrollToPage(page));
            mDots[i] = dot;
            dotBar.addView(dot);
        }
        mShellView.addView(dotBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mPager = new SnapPager(this);
        mPager.setHorizontalScrollBarEnabled(false);
        mPager.setOnPageChangedListener(page -> {
            for (int i = 0; i < mDots.length; i++) {
                mDots[i].setTextColor(i == page ? Color.WHITE : 0x55FFFFFF);
            }
            if (page == 1) {
                setStatusBarExpandDisabled(true);
        updateTogglesUi();
                updateMediaUi();
            } else if (page == 2) {
                refreshNotifications();
            }
        });

        LinearLayout pages = new LinearLayout(this);
        pages.setOrientation(LinearLayout.HORIZONTAL);
        pages.addView(buildClockPage());
        pages.addView(buildControlsPage());
        pages.addView(buildNotificationsPage());
        pages.addView(buildAppsPage());
        mPager.addView(pages);

        mShellView.addView(mPager, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        mRootBg.addView(mShellView);

        mLockOverlay = buildLockOverlay();
        mRootBg.addView(mLockOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mVolOverlay = buildVolumeOverlay();
        FrameLayout.LayoutParams volLp = new FrameLayout.LayoutParams(
                dp(230), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        volLp.setMargins(0, dp(10), 0, 0);
        mRootBg.addView(mVolOverlay, volLp);

        mOuterFrame.addView(mRootBg);
        mOuterFrame.setOnApplyWindowInsetsListener((v, insets) -> {
            mInsetL = insets.getSystemWindowInsetLeft();
            mInsetT = insets.getSystemWindowInsetTop();
            mInsetR = insets.getSystemWindowInsetRight();
            mInsetB = insets.getSystemWindowInsetBottom();
            updateWindowBox();
            return insets.consumeSystemWindowInsets();
        });
        updateWindowBox();
        setContentView(mOuterFrame);

        applyBackgroundTheme();
        KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        setLocked(km != null && km.isKeyguardLocked());

        registerReceiver(mCloseReceiver, new IntentFilter(ACTION_COVER_OPEN));
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
        f.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        f.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        registerReceiver(mStateReceiver, f);

        try {
            MediaSessionManager msm = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
            if (msm != null) {
                msm.addOnActiveSessionsChangedListener(mSessionsListener,
                        new ComponentName(this, SViewNotificationService.class));
            }
        } catch (Throwable ignored) {}
        SViewNotificationService.setUpdateListener(() -> mHandler.post(() -> {
            refreshNotifications();
            updateMediaUi();
            updateLockNotifCount();
        }));
    }

    private View buildClockPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(14), dp(4), dp(14), dp(10));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        mBatteryView = new TextView(this);
        mBatteryView.setText("--%");
        mBatteryView.setTextColor(Color.WHITE);
        mBatteryView.setTextSize(13);
        mBatteryView.setTypeface(Typeface.DEFAULT_BOLD);
        mBatteryView.setBackground(pill(0x44000000, 12));
        mBatteryView.setPadding(dp(10), dp(3), dp(10), dp(3));
        top.addView(mBatteryView);

        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        FrameLayout lockBtn = new FrameLayout(this);
        lockBtn.setBackground(pill(0x44000000, 12));
        lockBtn.setPadding(dp(8), dp(4), dp(8), dp(4));
        VectorIconView lockIcon = new VectorIconView(this, VectorIconView.ICON_LOCK);
        lockBtn.addView(lockIcon, new FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER));
        lockBtn.setOnClickListener(v -> setLocked(true));
        LinearLayout.LayoutParams lbp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lbp.setMargins(0, 0, dp(6), 0);
        top.addView(lockBtn, lbp);

        TextView themeBtn = new TextView(this);
        themeBtn.setText(R.string.theme_btn);
        themeBtn.setTextColor(Color.WHITE);
        themeBtn.setTextSize(12);
        themeBtn.setBackground(pill(0x44000000, 12));
        themeBtn.setPadding(dp(10), dp(3), dp(10), dp(3));
        themeBtn.setOnClickListener(v -> {
            mThemeIdx = (mThemeIdx + 1) % 4;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt(KEY_THEME, mThemeIdx).apply();
            applyBackgroundTheme();
        });
        top.addView(themeBtn);
        page.addView(top);

        LinearLayout center = new LinearLayout(this);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER);

        TextClock clock = new TextClock(this);
        clock.setFormat24Hour("HH:mm");
        clock.setFormat12Hour("hh:mm");
        clock.setTextColor(Color.WHITE);
        clock.setTextSize(62);
        clock.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        clock.setGravity(Gravity.CENTER);
        center.addView(clock);

        TextClock date = new TextClock(this);
        date.setFormat24Hour("EEEE, d MMMM");
        date.setFormat12Hour("EEEE, d MMMM");
        date.setTextColor(0xDDFFFFFF);
        date.setTextSize(15);
        date.setGravity(Gravity.CENTER);
        center.addView(date);

        page.addView(center, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER);

        mBtnTorchMain = makeActionButton(getString(R.string.btn_torch), v -> toggleTorch());
        TextView camBtn = makeActionButton(getString(R.string.btn_camera), v ->
                startActivity(new Intent(this, SquareCameraActivity.class)));
        TextView appsBtn = makeActionButton(getString(R.string.btn_apps), v -> mPager.scrollToPage(3));

        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        bp.setMargins(dp(4), 0, dp(4), 0);
        bottom.addView(mBtnTorchMain, bp);
        bottom.addView(camBtn, bp);
        bottom.addView(appsBtn, bp);
        page.addView(bottom);

        return page;
    }

    private TextView makeActionButton(String text, View.OnClickListener l) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(13);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setBackground(pill(0x55000000, 18));
        tv.setOnClickListener(l);
        return tv;
    }

    private FrameLayout makeIconButton(VectorIconView iconView, View.OnClickListener l) {
        FrameLayout box = new FrameLayout(this);
        box.setBackground(pill(0x55000000, 16));
        box.addView(iconView, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        box.setOnClickListener(l);
        return box;
    }

    private View buildControlsPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(12), dp(6), dp(12), dp(8));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        mBtnWifi = makeActionButton(getString(R.string.btn_wifi), v -> toggleWifi());
        mBtnBt = makeActionButton(getString(R.string.btn_bt), v -> toggleBt());
        mBtnSound = makeActionButton(getString(R.string.sound_normal), v -> cycleRinger());
        mBtnTorchQuick = makeActionButton(getString(R.string.btn_torch), v -> toggleTorch());

        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        tp.setMargins(dp(3), 0, dp(3), 0);
        row.addView(mBtnWifi, tp);
        row.addView(mBtnBt, tp);
        row.addView(mBtnSound, tp);
        row.addView(mBtnTorchQuick, tp);
        page.addView(row);

        LinearLayout brBox = new LinearLayout(this);
        brBox.setOrientation(LinearLayout.HORIZONTAL);
        brBox.setGravity(Gravity.CENTER_VERTICAL);
        brBox.setBackground(pill(0x44000000, 14));
        brBox.setPadding(dp(10), dp(6), dp(10), dp(6));
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.setMargins(0, dp(8), 0, dp(8));

        VectorIconView sunIcon = new VectorIconView(this, VectorIconView.ICON_SUN);
        LinearLayout.LayoutParams sunLp = new LinearLayout.LayoutParams(dp(20), dp(20));
        sunLp.setMargins(0, 0, dp(6), 0);
        brBox.addView(sunIcon, sunLp);

        mBrightnessBar = new SeekBar(this);
        mBrightnessBar.setMax(255);
        try {
            mBrightnessBar.setProgress(Settings.System.getInt(
                    getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128));
        } catch (Throwable ignored) {}
        mBrightnessBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                if (Settings.System.canWrite(SViewActivity.this)) {
                    Settings.System.putInt(getContentResolver(),
                            Settings.System.SCREEN_BRIGHTNESS_MODE,
                            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                    Settings.System.putInt(getContentResolver(),
                            Settings.System.SCREEN_BRIGHTNESS, Math.max(10, progress));
                    applyWindowBrightness();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                if (!Settings.System.canWrite(SViewActivity.this)) {
                    Toast.makeText(SViewActivity.this,
                            R.string.err_write_settings, Toast.LENGTH_SHORT).show();
                }
            }
        });
        brBox.addView(mBrightnessBar, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        page.addView(brBox, brLp);

        LinearLayout media = new LinearLayout(this);
        media.setOrientation(LinearLayout.VERTICAL);
        media.setBackground(pill(0x55000000, 16));
        media.setPadding(dp(12), dp(10), dp(12), dp(10));

        mMediaTitle = new TextView(this);
        mMediaTitle.setText(R.string.media_default_title);
        mMediaTitle.setTextColor(Color.WHITE);
        mMediaTitle.setTextSize(14);
        mMediaTitle.setTypeface(Typeface.DEFAULT_BOLD);
        mMediaTitle.setSingleLine(true);
        mMediaTitle.setEllipsize(TextUtils.TruncateAt.END);
        media.addView(mMediaTitle);

        mMediaArtist = new TextView(this);
        mMediaArtist.setText(R.string.media_default_artist);
        mMediaArtist.setTextColor(0xBBFFFFFF);
        mMediaArtist.setTextSize(12);
        mMediaArtist.setSingleLine(true);
        media.addView(mMediaArtist);

        LinearLayout mBtns = new LinearLayout(this);
        mBtns.setOrientation(LinearLayout.HORIZONTAL);
        mBtns.setGravity(Gravity.CENTER);
        mBtns.setPadding(0, dp(8), 0, 0);

        FrameLayout prev = makeIconButton(new VectorIconView(this, VectorIconView.ICON_PREV),
                v -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        mMediaPlayIcon = new VectorIconView(this, VectorIconView.ICON_PLAY);
        FrameLayout play = makeIconButton(mMediaPlayIcon,
                v -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        FrameLayout next = makeIconButton(new VectorIconView(this, VectorIconView.ICON_NEXT),
                v -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT));

        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(0, dp(38), 1f);
        mp.setMargins(dp(4), 0, dp(4), 0);
        mBtns.addView(prev, mp);
        mBtns.addView(play, mp);
        mBtns.addView(next, mp);
        media.addView(mBtns);

        page.addView(media, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return page;
    }

    private View buildNotificationsPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(10), dp(4), dp(10), dp(6));

        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText(R.string.notif_title);
        title.setTextColor(Color.WHITE);
        title.setTextSize(14);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        hdr.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView clr = new TextView(this);
        clr.setText(R.string.notif_clear);
        clr.setTextColor(Color.WHITE);
        clr.setTextSize(12);
        clr.setBackground(pill(0x55000000, 12));
        clr.setPadding(dp(10), dp(4), dp(10), dp(4));
        clr.setOnClickListener(v -> {
            SViewNotificationService svc = SViewNotificationService.getInstance();
            if (svc != null) {
                try { svc.cancelAllNotifications(); } catch (Throwable ignored) {}
                refreshNotifications();
            }
        });
        hdr.addView(clr);
        page.addView(hdr);

        ScrollView sv = new ScrollView(this);
        mNotifList = new LinearLayout(this);
        mNotifList.setOrientation(LinearLayout.VERTICAL);
        mNotifList.setPadding(0, dp(6), 0, 0);
        sv.addView(mNotifList);
        page.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return page;
    }

    private View buildAppsPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(8), dp(4), dp(8), dp(4));

        ScrollView sv = new ScrollView(this);
        mAppsContainer = new LinearLayout(this);
        mAppsContainer.setOrientation(LinearLayout.VERTICAL);
        sv.addView(mAppsContainer);
        page.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        populateApps();
        return page;
    }

    private void populateApps() {
        new Thread(() -> {
            PackageManager pm = getPackageManager();
            Intent main = new Intent(Intent.ACTION_MAIN);
            main.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> apps = pm.queryIntentActivities(main, 0);
            Collections.sort(apps, new ResolveInfo.DisplayNameComparator(pm));

            final List<Object[]> items = new ArrayList<>();
            for (ResolveInfo ri : apps) {
                if (getPackageName().equals(ri.activityInfo.packageName)) continue;
                items.add(new Object[]{
                        ri.loadLabel(pm),
                        ri.loadIcon(pm),
                        ri.activityInfo.packageName,
                        ri.activityInfo.name
                });
            }

            mHandler.post(() -> {
                if (mAppsContainer == null || isDestroyed()) return;
                mAppsContainer.removeAllViews();
                LinearLayout row = null;
                int col = 0;
                for (Object[] it : items) {
                    if (col % 4 == 0) {
                        row = new LinearLayout(this);
                        row.setOrientation(LinearLayout.HORIZONTAL);
                        mAppsContainer.addView(row);
                    }
                    LinearLayout cell = new LinearLayout(this);
                    cell.setOrientation(LinearLayout.VERTICAL);
                    cell.setGravity(Gravity.CENTER);
                    cell.setPadding(dp(4), dp(6), dp(4), dp(6));

                    ImageView iv = new ImageView(this);
                    iv.setImageDrawable((Drawable) it[1]);
                    cell.addView(iv, new LinearLayout.LayoutParams(dp(42), dp(42)));

                    TextView tv = new TextView(this);
                    tv.setText((CharSequence) it[0]);
                    tv.setTextColor(Color.WHITE);
                    tv.setTextSize(11);
                    tv.setGravity(Gravity.CENTER);
                    tv.setSingleLine(true);
                    tv.setEllipsize(TextUtils.TruncateAt.END);
                    cell.addView(tv);

                    final String pkg = (String) it[2];
                    final String cls = (String) it[3];
                    cell.setOnClickListener(v -> {
                        mOverscanRequested = true;
                        sendDaemonCmd("OVERSCAN_ON", () -> {
                            try {
                                Intent i = new Intent(Intent.ACTION_MAIN);
                                i.addCategory(Intent.CATEGORY_LAUNCHER);
                                i.setComponent(new ComponentName(pkg, cls));
                                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                startActivity(i);
                            } catch (Throwable t) {
                                Toast.makeText(this, R.string.err_open_app, Toast.LENGTH_SHORT).show();
                            }
                        });
                    });

                    row.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    col++;
                }
                while (row != null && col % 4 != 0) {
                    row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
                    col++;
                }
            });
        }).start();
    }

    private void refreshNotifications() {
        if (mNotifList == null) return;
        mNotifList.removeAllViews();
        SViewNotificationService svc = SViewNotificationService.getInstance();
        if (svc == null) {
            TextView tv = new TextView(this);
            tv.setText(R.string.notif_no_access);
            tv.setTextColor(0xDDFFFFFF);
            tv.setTextSize(13);
            tv.setBackground(pill(0x44000000, 12));
            tv.setPadding(dp(10), dp(10), dp(10), dp(10));
            mNotifList.addView(tv);
            return;
        }

        StatusBarNotification[] list = svc.safeGetActiveNotifications();
        int count = 0;
        PackageManager pm = getPackageManager();
        for (StatusBarNotification sbn : list) {
            Notification n = sbn.getNotification();
            if (n == null || n.extras == null) continue;
            CharSequence title = n.extras.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence text = n.extras.getCharSequence(Notification.EXTRA_TEXT);
            if (title == null && text == null) continue;

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(pill(0x55000000, 14));
            card.setPadding(dp(8), dp(8), dp(8), dp(8));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.setMargins(0, 0, 0, dp(6));

            try {
                Drawable icon = pm.getApplicationIcon(sbn.getPackageName());
                ImageView iv = new ImageView(this);
                iv.setImageDrawable(icon);
                LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(26), dp(26));
                ip.setMargins(0, 0, dp(8), 0);
                card.addView(iv, ip);
            } catch (Throwable ignored) {}

            LinearLayout txt = new LinearLayout(this);
            txt.setOrientation(LinearLayout.VERTICAL);
            TextView t1 = new TextView(this);
            t1.setText(title != null ? title : sbn.getPackageName());
            t1.setTextColor(Color.WHITE);
            t1.setTextSize(13);
            t1.setTypeface(Typeface.DEFAULT_BOLD);
            t1.setSingleLine(true);
            txt.addView(t1);

            if (text != null) {
                TextView t2 = new TextView(this);
                t2.setText(text);
                t2.setTextColor(0xCCFFFFFF);
                t2.setTextSize(12);
                t2.setMaxLines(2);
                t2.setEllipsize(TextUtils.TruncateAt.END);
                txt.addView(t2);
            }
            card.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            final PendingIntent pi = n.contentIntent;
            final String notifKey = sbn.getKey();
            final boolean autoCancel = (n.flags & Notification.FLAG_AUTO_CANCEL) != 0;
            card.setOnClickListener(v -> {
                if (pi == null) return;
                mOverscanRequested = true;
                sendDaemonCmd("OVERSCAN_ON", () -> {
                    try {
                        pi.send();
                        if (autoCancel) {
                            SViewNotificationService s2 = SViewNotificationService.getInstance();
                            if (s2 != null) s2.cancelNotification(notifKey);
                        }
                    } catch (Throwable t) {
                        Toast.makeText(this, R.string.err_open_app, Toast.LENGTH_SHORT).show();
                    }
                });
            });
            mNotifList.addView(card, cp);
            count++;
        }

        if (count == 0) {
            TextView empty = new TextView(this);
            empty.setText(R.string.notif_empty);
            empty.setTextColor(0xAAFFFFFF);
            empty.setTextSize(14);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(32), 0, 0);
            mNotifList.addView(empty);
        }
    }

    private void applyBackgroundTheme() {
        if (mCurrentArt != null && mBgImage != null) {
            mBgImage.setImageBitmap(mCurrentArt);
            mBgImage.setVisibility(View.VISIBLE);
            mWallpaperScrim.setBackgroundColor(0x66000000);
            return;
        }
        if (mBgImage != null) mBgImage.setVisibility(View.GONE);
        int[][] grads = {
                {0xFF0F2027, 0xFF2C5364},
                {0xFF1A1A2E, 0xFF16213E},
                {0xFF3A1C71, 0xFFD76D77},
                {0xFF000000, 0xFF000000}
        };
        int[] c = grads[mThemeIdx % grads.length];
        mRootBg.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, c));
        mWallpaperScrim.setBackgroundColor(0x00000000);
        if (mThemeIdx == 0) {
            new Thread(() -> {
                try {
                    final Drawable wp = WallpaperManager.getInstance(this).getDrawable();
                    if (wp != null) {
                        mHandler.post(() -> {
                            if (mThemeIdx == 0 && !isDestroyed()) {
                                mRootBg.setBackground(wp);
                                mWallpaperScrim.setBackgroundColor(0x66000000);
                            }
                        });
                    }
                } catch (Throwable ignored) {}
            }).start();
        }
    }

    private void initTorch() {
        try {
            CameraManager cm = (CameraManager) getSystemService(CAMERA_SERVICE);
            if (cm != null && cm.getCameraIdList().length > 0) {
                mTorchCamId = cm.getCameraIdList()[0];
            }
        } catch (Throwable ignored) {}
    }

    private void toggleTorch() {
        if (mTorchCamId == null) return;
        try {
            CameraManager cm = (CameraManager) getSystemService(CAMERA_SERVICE);
            mTorchOn = !mTorchOn;
            cm.setTorchMode(mTorchCamId, mTorchOn);
            setStatusBarExpandDisabled(true);
        updateTogglesUi();
        } catch (Throwable t) {
            mTorchOn = false;
        }
    }

    private void toggleWifi() {
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            if (wm != null) wm.setWifiEnabled(!wm.isWifiEnabled());
        } catch (Throwable ignored) {}
        mHandler.postDelayed(this::updateTogglesUi, 250);
    }

    private void toggleBt() {
        try {
            BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
            if (ba != null) {
                if (ba.isEnabled()) ba.disable(); else ba.enable();
            }
        } catch (Throwable ignored) {}
        mHandler.postDelayed(this::updateTogglesUi, 300);
    }

    private void cycleRinger() {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am == null) return;
            int mode = am.getRingerMode();
            int next = (mode == AudioManager.RINGER_MODE_NORMAL) ? AudioManager.RINGER_MODE_VIBRATE
                    : (mode == AudioManager.RINGER_MODE_VIBRATE) ? AudioManager.RINGER_MODE_SILENT
                    : AudioManager.RINGER_MODE_NORMAL;
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (next == AudioManager.RINGER_MODE_SILENT && nm != null && !nm.isNotificationPolicyAccessGranted()) {
                next = AudioManager.RINGER_MODE_NORMAL;
            }
            am.setRingerMode(next);
            setStatusBarExpandDisabled(true);
        updateTogglesUi();
        } catch (Throwable ignored) {}
    }

    private void updateTogglesUi() {
        int activeColor = 0xCC1E88E5;
        int offColor = 0x55000000;
        if (mBtnTorchMain != null) mBtnTorchMain.setBackground(pill(mTorchOn ? activeColor : offColor, 18));
        if (mBtnTorchQuick != null) mBtnTorchQuick.setBackground(pill(mTorchOn ? activeColor : offColor, 16));

        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            boolean w = wm != null && wm.isWifiEnabled();
            if (mBtnWifi != null) mBtnWifi.setBackground(pill(w ? activeColor : offColor, 16));
        } catch (Throwable ignored) {}

        try {
            BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
            boolean b = ba != null && ba.isEnabled();
            if (mBtnBt != null) mBtnBt.setBackground(pill(b ? activeColor : offColor, 16));
        } catch (Throwable ignored) {}

        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null && mBtnSound != null) {
                int r = am.getRingerMode();
                mBtnSound.setText(getString(r == AudioManager.RINGER_MODE_NORMAL ? R.string.sound_normal
                        : r == AudioManager.RINGER_MODE_VIBRATE ? R.string.sound_vibrate : R.string.sound_silent));
                mBtnSound.setBackground(pill(r == AudioManager.RINGER_MODE_NORMAL ? activeColor : offColor, 16));
            }
        } catch (Throwable ignored) {}
    }

    private void sendMediaKey(int keyCode) {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null) {
                am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
                am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, keyCode));
            }
        } catch (Throwable ignored) {}
        mHandler.postDelayed(this::updateMediaUi, 200);
    }

    private void setAlbumArtBackground(Bitmap art, String key) {
        if (art == null && mCurrentArt == null) return;
        if (art != null && key != null && key.equals(mLastArtKey) && mCurrentArt != null) return;
        mCurrentArt = art;
        mLastArtKey = key != null ? key : "";
        applyBackgroundTheme();
    }

    private void updateMediaUi() {
        if (mMediaTitle == null || mMediaPlayIcon == null) return;
        try {
            MediaSessionManager msm = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
            if (msm != null && SViewNotificationService.getInstance() != null) {
                List<MediaController> list = msm.getActiveSessions(
                        new ComponentName(this, SViewNotificationService.class));
                if (list != null && !list.isEmpty()) {
                    MediaController mc = list.get(0);
                    if (mActiveController != mc) {
                        if (mActiveController != null) {
                            try { mActiveController.unregisterCallback(mMediaCallback); } catch (Throwable ignored) {}
                        }
                        mActiveController = mc;
                        try { mActiveController.registerCallback(mMediaCallback); } catch (Throwable ignored) {}
                    }
                    PlaybackState ps = mc.getPlaybackState();
                    int st = ps != null ? ps.getState() : PlaybackState.STATE_NONE;
                    boolean playing = (st == PlaybackState.STATE_PLAYING);
                    boolean active = playing || (st == PlaybackState.STATE_PAUSED)
                            || (st == PlaybackState.STATE_BUFFERING);

                    MediaMetadata md = mc.getMetadata();
                    String t = null, a = null;
                    Bitmap art = null;
                    if (md != null) {
                        t = md.getString(MediaMetadata.METADATA_KEY_TITLE);
                        a = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
                        art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                        if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
                        if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
                    }
                    mMediaTitle.setText(t != null ? t : getString(R.string.media_playing));
                    mMediaArtist.setText(a != null ? a : "");
                    mMediaPlayIcon.setIcon(playing ? VectorIconView.ICON_PAUSE : VectorIconView.ICON_PLAY);
                    setAlbumArtBackground(playing ? art : null, (t != null ? t : "") + "|" + (a != null ? a : ""));
                    return;
                }
            }
        } catch (Throwable ignored) {}
        if (mActiveController != null) {
            try { mActiveController.unregisterCallback(mMediaCallback); } catch (Throwable ignored) {}
            mActiveController = null;
        }
        mMediaTitle.setText(R.string.media_default_title);
        mMediaArtist.setText(R.string.media_default_artist);
        mMediaPlayIcon.setIcon(VectorIconView.ICON_PLAY);
        setAlbumArtBackground(null, "");
    }

    private void setLocked(boolean locked) {
        mLocked = locked;
        if (mLockOverlay != null) mLockOverlay.setVisibility(locked ? View.VISIBLE : View.GONE);
        if (mShellView != null) mShellView.setVisibility(locked ? View.INVISIBLE : View.VISIBLE);
        if (locked) updateLockNotifCount();
    }

    private void updateLockNotifCount() {
        if (mLockNotifView == null) return;
        SViewNotificationService svc = SViewNotificationService.getInstance();
        int cnt = 0;
        if (svc != null) {
            for (StatusBarNotification sbn : svc.safeGetActiveNotifications()) {
                Notification n = sbn.getNotification();
                if (n != null && n.extras != null &&
                        (n.extras.getCharSequence(Notification.EXTRA_TITLE) != null ||
                         n.extras.getCharSequence(Notification.EXTRA_TEXT) != null)) {
                    cnt++;
                }
            }
        }
        mLockNotifView.setText(cnt > 0 ? getString(R.string.notif_count, cnt) : "");
        mLockNotifView.setVisibility(cnt > 0 ? View.VISIBLE : View.INVISIBLE);
    }

    private LinearLayout buildVolumeOverlay() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackground(pill(0xDD1A1A1A, 18));
        box.setPadding(dp(12), dp(8), dp(12), dp(8));
        box.setVisibility(View.GONE);

        VectorIconView spk = new VectorIconView(this, VectorIconView.ICON_VOL);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(18), dp(18));
        slp.setMargins(0, 0, dp(6), 0);
        box.addView(spk, slp);

        mVolBar = new SeekBar(this);
        mVolBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                try {
                    AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                    if (am != null) am.setStreamVolume(mVolStream, progress, 0);
                    if (mVolText != null) mVolText.setText(String.valueOf(progress));
                    mHandler.removeCallbacks(mHideVolRunnable);
                    mHandler.postDelayed(mHideVolRunnable, 2000);
                } catch (Throwable ignored) {}
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        box.addView(mVolBar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        mVolText = new TextView(this);
        mVolText.setTextColor(Color.WHITE);
        mVolText.setTextSize(12);
        mVolText.setTypeface(Typeface.DEFAULT_BOLD);
        mVolText.setPadding(dp(6), 0, 0, 0);
        box.addView(mVolText);
        return box;
    }

    private void adjustVolumeInWindow(int direction) {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am == null) return;
            am.adjustSuggestedStreamVolume(direction, AudioManager.USE_DEFAULT_STREAM_TYPE, 0);
            int mode = am.getMode();
            if (am.isMusicActive()) {
                mVolStream = AudioManager.STREAM_MUSIC;
            } else if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION) {
                mVolStream = AudioManager.STREAM_VOICE_CALL;
            } else {
                mVolStream = AudioManager.STREAM_RING;
            }
            int max = am.getStreamMaxVolume(mVolStream);
            int cur = am.getStreamVolume(mVolStream);
            if (mVolBar != null) {
                mVolBar.setMax(max);
                mVolBar.setProgress(cur);
            }
            if (mVolText != null) mVolText.setText(String.valueOf(cur));
            if (mVolOverlay != null) mVolOverlay.setVisibility(View.VISIBLE);
            mHandler.removeCallbacks(mHideVolRunnable);
            mHandler.postDelayed(mHideVolRunnable, 2000);
        } catch (Throwable ignored) {}
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            adjustVolumeInWindow(AudioManager.ADJUST_RAISE);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            adjustVolumeInWindow(AudioManager.ADJUST_LOWER);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    private LinearLayout buildLockOverlay() {
        LinearLayout ov = new LinearLayout(this);
        ov.setOrientation(LinearLayout.VERTICAL);
        ov.setPadding(dp(14), dp(8), dp(14), dp(8));
        ov.setGravity(Gravity.CENTER_HORIZONTAL);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        mLockBatteryView = new TextView(this);
        mLockBatteryView.setText("--%");
        mLockBatteryView.setTextColor(Color.WHITE);
        mLockBatteryView.setTextSize(13);
        mLockBatteryView.setTypeface(Typeface.DEFAULT_BOLD);
        mLockBatteryView.setBackground(pill(0x44000000, 12));
        mLockBatteryView.setPadding(dp(10), dp(3), dp(10), dp(3));
        top.addView(mLockBatteryView);

        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        mLockNotifView = new TextView(this);
        mLockNotifView.setTextColor(Color.WHITE);
        mLockNotifView.setTextSize(12);
        mLockNotifView.setBackground(pill(0x44000000, 12));
        mLockNotifView.setPadding(dp(10), dp(3), dp(10), dp(3));
        mLockNotifView.setVisibility(View.INVISIBLE);
        top.addView(mLockNotifView);
        ov.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextClock clock = new TextClock(this);
        clock.setFormat24Hour("HH:mm");
        clock.setFormat12Hour("hh:mm");
        clock.setTextColor(Color.WHITE);
        clock.setTextSize(48);
        clock.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        clock.setGravity(Gravity.CENTER);
        ov.addView(clock);

        TextClock date = new TextClock(this);
        date.setFormat24Hour("EEEE, d MMMM");
        date.setFormat12Hour("EEEE, d MMMM");
        date.setTextColor(0xDDFFFFFF);
        date.setTextSize(13);
        date.setGravity(Gravity.CENTER);
        ov.addView(date);

        RingUnlockView ring = new RingUnlockView(this);
        ring.setListener(toCamera -> {
            setLocked(false);
            if (toCamera) {
                startActivity(new Intent(this, SquareCameraActivity.class));
            }
        });
        ov.addView(ring, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return ov;
    }

    private void applyWindowBrightness() {
        try {
            int mode = Settings.System.getInt(getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            if (mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) {
                int cur = Settings.System.getInt(getContentResolver(),
                        Settings.System.SCREEN_BRIGHTNESS, 128);
                lp.screenBrightness = Math.max(cur / 255f, 0.35f);
            } else {
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
            }
            getWindow().setAttributes(lp);
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyWindowBrightness();
        mOverscanRequested = false;
        sendDaemonCmd("OVERSCAN_OFF", () -> {
            if (mOuterFrame != null) mOuterFrame.requestApplyInsets();
            updateWindowBox();
        });
        setStatusBarExpandDisabled(true);
        updateTogglesUi();
        refreshNotifications();
        updateMediaUi();
    }

    @Override
    protected void onDestroy() {
        SViewNotificationService.setUpdateListener(null);
        try {
            if (mActiveController != null) {
                mActiveController.unregisterCallback(mMediaCallback);
                mActiveController = null;
            }
            MediaSessionManager msm = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
            if (msm != null) msm.removeOnActiveSessionsChangedListener(mSessionsListener);
        } catch (Throwable ignored) {}
        try { unregisterReceiver(mCloseReceiver); } catch (Throwable ignored) {}
        try { unregisterReceiver(mStateReceiver); } catch (Throwable ignored) {}
        setStatusBarExpandDisabled(false);
        if (mTorchOn) toggleTorch();
        super.onDestroy();
    }

    interface OnUnlockListener { void onUnlock(boolean toCamera); }

    private static class VectorIconView extends View {
        static final int ICON_SUN = 1;
        static final int ICON_PREV = 2;
        static final int ICON_PLAY = 3;
        static final int ICON_PAUSE = 4;
        static final int ICON_NEXT = 5;
        static final int ICON_LOCK = 6;
        static final int ICON_VOL = 7;

        private int mIcon;
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);

        VectorIconView(Context c, int icon) {
            super(c);
            mIcon = icon;
            mPaint.setColor(Color.WHITE);
            mPaint.setStyle(Paint.Style.FILL);
            mStroke.setColor(Color.WHITE);
            mStroke.setStyle(Paint.Style.STROKE);
            mStroke.setStrokeCap(Paint.Cap.ROUND);
        }

        void setIcon(int icon) {
            if (mIcon != icon) {
                mIcon = icon;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f;
            float s = Math.min(w, h);

            switch (mIcon) {
                case ICON_SUN: {
                    float r = s * 0.22f;
                    canvas.drawCircle(cx, cy, r, mPaint);
                    mStroke.setStrokeWidth(s * 0.08f);
                    for (int i = 0; i < 8; i++) {
                        double a = i * Math.PI / 4.0;
                        float x1 = cx + (float) Math.cos(a) * s * 0.32f;
                        float y1 = cy + (float) Math.sin(a) * s * 0.32f;
                        float x2 = cx + (float) Math.cos(a) * s * 0.45f;
                        float y2 = cy + (float) Math.sin(a) * s * 0.45f;
                        canvas.drawLine(x1, y1, x2, y2, mStroke);
                    }
                    break;
                }
                case ICON_PLAY: {
                    Path p = new Path();
                    p.moveTo(cx - s * 0.22f, cy - s * 0.30f);
                    p.lineTo(cx + s * 0.30f, cy);
                    p.lineTo(cx - s * 0.22f, cy + s * 0.30f);
                    p.close();
                    canvas.drawPath(p, mPaint);
                    break;
                }
                case ICON_PAUSE: {
                    float bw = s * 0.16f;
                    float bh = s * 0.56f;
                    float gap = s * 0.10f;
                    canvas.drawRoundRect(new RectF(cx - gap - bw, cy - bh / 2f, cx - gap, cy + bh / 2f),
                            bw * 0.3f, bw * 0.3f, mPaint);
                    canvas.drawRoundRect(new RectF(cx + gap, cy - bh / 2f, cx + gap + bw, cy + bh / 2f),
                            bw * 0.3f, bw * 0.3f, mPaint);
                    break;
                }
                case ICON_PREV: {
                    float bw = s * 0.10f;
                    float bh = s * 0.52f;
                    canvas.drawRect(cx - s * 0.28f, cy - bh / 2f, cx - s * 0.28f + bw, cy + bh / 2f, mPaint);
                    Path p = new Path();
                    p.moveTo(cx + s * 0.28f, cy - s * 0.26f);
                    p.lineTo(cx - s * 0.14f, cy);
                    p.lineTo(cx + s * 0.28f, cy + s * 0.26f);
                    p.close();
                    canvas.drawPath(p, mPaint);
                    break;
                }
                case ICON_NEXT: {
                    float bw = s * 0.10f;
                    float bh = s * 0.52f;
                    canvas.drawRect(cx + s * 0.28f - bw, cy - bh / 2f, cx + s * 0.28f, cy + bh / 2f, mPaint);
                    Path p = new Path();
                    p.moveTo(cx - s * 0.28f, cy - s * 0.26f);
                    p.lineTo(cx + s * 0.14f, cy);
                    p.lineTo(cx - s * 0.28f, cy + s * 0.26f);
                    p.close();
                    canvas.drawPath(p, mPaint);
                    break;
                }
                case ICON_VOL: {
                    Path sp = new Path();
                    sp.moveTo(cx - s * 0.35f, cy - s * 0.16f);
                    sp.lineTo(cx - s * 0.14f, cy - s * 0.16f);
                    sp.lineTo(cx + s * 0.10f, cy - s * 0.36f);
                    sp.lineTo(cx + s * 0.10f, cy + s * 0.36f);
                    sp.lineTo(cx - s * 0.14f, cy + s * 0.16f);
                    sp.lineTo(cx - s * 0.35f, cy + s * 0.16f);
                    sp.close();
                    canvas.drawPath(sp, mPaint);
                    mStroke.setStrokeWidth(s * 0.08f);
                    canvas.drawArc(new RectF(cx + s * 0.06f, cy - s * 0.22f, cx + s * 0.32f, cy + s * 0.22f),
                            -55, 110, false, mStroke);
                    canvas.drawArc(new RectF(cx + s * 0.12f, cy - s * 0.34f, cx + s * 0.45f, cy + s * 0.34f),
                            -55, 110, false, mStroke);
                    break;
                }
                case ICON_LOCK: {
                    mStroke.setStrokeWidth(s * 0.11f);
                    float bw = s * 0.54f, bh = s * 0.42f;
                    canvas.drawArc(new RectF(cx - s * 0.18f, cy - s * 0.38f, cx + s * 0.18f, cy),
                            180, 180, false, mStroke);
                    canvas.drawRoundRect(new RectF(cx - bw / 2f, cy - s * 0.10f, cx + bw / 2f, cy - s * 0.10f + bh),
                            s * 0.08f, s * 0.08f, mPaint);
                    break;
                }
            }
        }
    }

    private class RingUnlockView extends View {
        private OnUnlockListener mListener;
        private final Paint mRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mHandlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mIconDark = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mIconLight = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean mDragging = false;
        private float mDx = 0, mDy = 0;

        RingUnlockView(Context c) {
            super(c);
            mRingPaint.setStyle(Paint.Style.STROKE);
            mRingPaint.setColor(0x88FFFFFF);
            mRingPaint.setStrokeWidth(dp(2));
            mRingPaint.setPathEffect(new DashPathEffect(new float[]{dp(4), dp(6)}, 0));

            mHandlePaint.setStyle(Paint.Style.FILL);

            mIconDark.setColor(0xFF1A1A1A);
            mIconDark.setStyle(Paint.Style.STROKE);
            mIconDark.setStrokeWidth(dp(2));
            mIconDark.setStrokeCap(Paint.Cap.ROUND);

            mIconLight.setColor(0xDDFFFFFF);
            mIconLight.setStyle(Paint.Style.STROKE);
            mIconLight.setStrokeWidth(dp(2));
            mIconLight.setStrokeCap(Paint.Cap.ROUND);
        }

        void setListener(OnUnlockListener l) { mListener = l; }

        private void drawLockGlyph(Canvas c, float x, float y, Paint p, boolean open) {
            float s = dp(7);
            p.setStyle(Paint.Style.STROKE);
            if (open) {
                c.drawArc(new RectF(x - s * 0.5f, y - s * 1.1f, x + s * 0.5f, y - s * 0.1f), 190, 150, false, p);
            } else {
                c.drawArc(new RectF(x - s * 0.5f, y - s * 1.0f, x + s * 0.5f, y), 180, 180, false, p);
            }
            p.setStyle(Paint.Style.FILL);
            c.drawRoundRect(new RectF(x - s * 0.8f, y - s * 0.25f, x + s * 0.8f, y + s * 0.85f),
                    dp(2), dp(2), p);
        }

        private void drawCamGlyph(Canvas c, float x, float y, Paint p) {
            float s = dp(8);
            p.setStyle(Paint.Style.STROKE);
            c.drawRoundRect(new RectF(x - s, y - s * 0.65f, x + s, y + s * 0.65f), dp(2), dp(2), p);
            c.drawCircle(x, y, s * 0.35f, p);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float outerR = Math.min(cx, cy) - dp(12);
            if (outerR < dp(40)) outerR = dp(40);
            float handleR = dp(20);

            if (mDragging) {
                mRingPaint.setAlpha(150);
                canvas.drawCircle(cx, cy, outerR, mRingPaint);
                drawLockGlyph(canvas, cx + outerR, cy, mIconLight, true);
                drawCamGlyph(canvas, cx - outerR, cy, mIconLight);
            } else {
                mRingPaint.setAlpha(90);
                canvas.drawCircle(cx, cy, outerR * 0.48f, mRingPaint);
            }

            mHandlePaint.setColor(mDragging ? 0xFFFFFFFF : 0xCCFFFFFF);
            canvas.drawCircle(cx + mDx, cy + mDy, handleR, mHandlePaint);
            drawLockGlyph(canvas, cx + mDx, cy + mDy, mIconDark, false);
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float outerR = Math.min(cx, cy) - dp(12);
            if (outerR < dp(40)) outerR = dp(40);

            switch (ev.getAction()) {
                case MotionEvent.ACTION_DOWN: {
                    float d = (float) Math.hypot(ev.getX() - cx, ev.getY() - cy);
                    if (d <= dp(38)) {
                        mDragging = true;
                        mDx = 0; mDy = 0;
                        getParent().requestDisallowInterceptTouchEvent(true);
                        invalidate();
                        return true;
                    }
                    return false;
                }
                case MotionEvent.ACTION_MOVE: {
                    if (!mDragging) return false;
                    float dx = ev.getX() - cx;
                    float dy = ev.getY() - cy;
                    float dist = (float) Math.hypot(dx, dy);
                    if (dist > outerR) {
                        dx = dx * outerR / dist;
                        dy = dy * outerR / dist;
                    }
                    mDx = dx; mDy = dy;
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    if (!mDragging) return false;
                    boolean toCam = (mDx < -outerR * 0.65f && Math.abs(mDy) < outerR * 0.55f);
                    boolean toUnlock = (mDx > outerR * 0.65f && Math.abs(mDy) < outerR * 0.55f);
                    boolean unlocked = toCam || toUnlock;
                    mDragging = false;
                    mDx = 0; mDy = 0;
                    invalidate();
                    if (unlocked && mListener != null) {
                        mListener.onUnlock(toCam);
                    }
                    return true;
                }
            }
            return super.onTouchEvent(ev);
        }
    }

    private static class SnapPager extends HorizontalScrollView {
        interface OnPageChangedListener { void onPageChanged(int page); }
        private OnPageChangedListener mListener;
        private int mCurrentPage = 0;

        SnapPager(Context c) { super(c); }
        void setOnPageChangedListener(OnPageChangedListener l) { mListener = l; }

        void scrollToPage(int page) {
            int w = getWidth();
            if (w <= 0) return;
            smoothScrollTo(page * w, 0);
            if (mCurrentPage != page) {
                mCurrentPage = page;
                if (mListener != null) mListener.onPageChanged(page);
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            int h = MeasureSpec.getSize(heightMeasureSpec);
            if (w > 0 && h > 0 && getChildCount() > 0 && getChildAt(0) instanceof ViewGroup) {
                ViewGroup container = (ViewGroup) getChildAt(0);
                for (int i = 0; i < container.getChildCount(); i++) {
                    View child = container.getChildAt(i);
                    ViewGroup.LayoutParams lp = child.getLayoutParams();
                    if (lp.width != w || lp.height != h) {
                        lp.width = w;
                        lp.height = h;
                    }
                }
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            int w = r - l;
            if (changed && w > 0) {
                scrollTo(mCurrentPage * w, 0);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            boolean res = super.onTouchEvent(ev);
            if (ev.getAction() == MotionEvent.ACTION_UP || ev.getAction() == MotionEvent.ACTION_CANCEL) {
                int w = getWidth();
                if (w > 0) {
                    int page = Math.max(0, Math.min(3, (getScrollX() + w / 2) / w));
                    post(() -> scrollToPage(page));
                }
            }
            return res;
        }
    }
}
