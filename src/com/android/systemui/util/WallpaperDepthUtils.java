/*
 * Copyright (C) 2023-2024 The risingOS Android Project
 * Copyright (C) 2026 MistOS
 * Copyright (C) 2026 The PenguinOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.android.systemui.util;

import android.app.WallpaperInfo;
import android.app.WallpaperManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.AsyncTask;
import android.os.Handler;
import android.os.HandlerExecutor;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;
import android.os.UserHandle;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.ArrayMap;
import android.util.MathUtils;
import android.view.IWallpaperZoomListener;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.WindowManagerGlobal;
import android.widget.FrameLayout;

import com.android.systemui.Dependency;
import com.android.systemui.broadcast.BroadcastDispatcher;
import com.android.systemui.media.MediaViewController;
import com.android.systemui.penguin.DepthSubject;
import com.android.systemui.qs.shared.style.GlassBackdrop;
import com.android.systemui.settings.UserTracker;
import com.android.systemui.statusbar.phone.ScrimController;
import com.android.systemui.statusbar.phone.ScrimState;
import com.android.systemui.tuner.TunerService;

import dagger.Lazy;

import java.io.File;
import java.util.Objects;

/**
 * Lock screen depth wallpaper: the cut-out subject is drawn above the clock, over a copy of the
 * lock wallpaper drawn with the same transform, so both layers always line up. Both layers follow
 * the system wallpaper zoom, and the subject is dropped as soon as the wallpaper it was cut from
 * changes.
 */
public class WallpaperDepthUtils implements DepthSubject {

    private static final String TAG = "DepthWallpaper";

    private static final String WALLPAPER_DEPTH_KEY = "system:depth_wallpaper_subject_image_uri";
    private static final String WALLPAPER_DEPTH_ENABLED_KEY = "system:depth_wallpaper_enabled";
    private static final String WALLPAPER_DEPTH_OPACITY_KEY = "system:depth_wallpaper_opacity";
    private static final String WALLPAPER_DEPTH_OFFSET_X_KEY = "system:depth_wallpaper_offset_x";
    private static final String WALLPAPER_DEPTH_OFFSET_Y_KEY = "system:depth_wallpaper_offset_y";
    private static final String WALLPAPER_DEPTH_BOTTOM_FADE_KEY = "system:depth_wallpaper_bottom_fade";
    private static final String WALLPAPER_DEPTH_FADE_CURVE_KEY = "system:depth_wallpaper_fade_curve";
    private static final String WALLPAPER_DEPTH_BOTTOM_INSET_KEY = "system:depth_wallpaper_bottom_inset";
    private static final String WALLPAPER_DEPTH_FLOATING_KEY = "depth_wallpaper_floating";

    private static final int DEFAULT_FADE_CURVE_PERCENT = 50;
    private static final int DEFAULT_BOTTOM_FADE_DP = 100;
    private static final int DEFAULT_BOTTOM_INSET_DP = 180;

    private static WallpaperDepthUtils instance;
    private final FrameLayout mLockScreenBackground;
    private final FrameLayout mLockScreenSubject;

    private final Context mContext;
    private final Lazy<ScrimController> mScrimControllerLazy;
    private final TunerService mTunerService;
    private final BroadcastDispatcher mBroadcastDispatcher;
    private final UserTracker mUserTracker;
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private final FloatingDepthMotion mFloatingMotion;
    private boolean mTunableRegistered;

    private IWallpaperZoomListener mWallpaperZoomListener;
    private int mWallpaperZoomDisplayId;
    private boolean mHasWallpaperZoom;
    private float mWallpaperZoomScale = 1f;
    private float mWallpaperZoomPivotX = Float.NaN;
    private float mWallpaperZoomPivotY = Float.NaN;
    private final int[] mParentLocation = new int[2];

    private boolean mDWallpaperEnabled;
    private int mDWallOpacity = 255;
    private String mWallpaperSubjectPath;
    private int mSubjectWallpaperId;
    private int mSubjectUserId;
    private boolean mDozing;
    private boolean mBouncerShowing;
    private boolean mGlanceableHubShowing;
    private boolean mUnlocking;
    private boolean mOnLockscreenScene = true;
    private boolean mExpandedMediaArtVisible;
    private boolean mFloating;
    private boolean mWallpaperLoaded;
    private Rect mLoadedBounds;
    private String mLoadedSubjectPath;
    private LoadWallpaperTask mLoadWallpaperTask;
    private int mOffsetX;
    private int mOffsetY;

    private int mBottomFadeDp = DEFAULT_BOTTOM_FADE_DP;
    private int mFadeCurvePercent = DEFAULT_FADE_CURVE_PERCENT;
    private int mBottomInsetDp = DEFAULT_BOTTOM_INSET_DP;

    private volatile Rect mMediaCardBounds;
    // Window bounds of the lock screen clocks; the subject is drawn only inside them.
    private final ArrayMap<Object, Rect> mClockBounds = new ArrayMap<>();
    private final Path mClockClip = new Path();
    private final java.util.ArrayList<RectF> mGlassHoleRects = new java.util.ArrayList<>();
    private float[] mGlassHoleCorners = new float[8];
    private int mGlassHoleCount;
    private final Paint mGlassHolePaint = newGlassHolePaint();
    private final Matrix mGlassMatrix = new Matrix();
    private final int[] mGlassParentLoc = new int[2];

    private WallpaperDepthUtils(Context context, Lazy<ScrimController> scrimControllerLazy) {
        mContext = context.getApplicationContext();
        mScrimControllerLazy = scrimControllerLazy;
        mTunerService = Dependency.get(TunerService.class);
        mBroadcastDispatcher = Dependency.get(BroadcastDispatcher.class);
        mUserTracker = Dependency.get(UserTracker.class);
        mFloatingMotion = new FloatingDepthMotion(mContext);

        mLockScreenBackground = new FrameLayout(mContext) {
            @Override
            public void draw(Canvas canvas) {
                final int holes = saveForGlassHoles(this, canvas);
                super.draw(canvas);
                cutGlassHoles(canvas, holes);
            }

            @Override
            public void setVisibility(int visibility) {
                super.setVisibility(visibility);
                GlassBackdrop.setWallpaperCopy(visibility == View.VISIBLE);
            }

            @Override
            protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                super.onLayout(changed, left, top, right, bottom);
                applyWallpaperZoom();
            }
        };
        mLockScreenBackground.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
        setNonInteractive(mLockScreenBackground);

        mLockScreenSubject = new FrameLayout(mContext) {
            private final int[] mLoc = new int[2];

            @Override
            public void draw(Canvas canvas) {
                final Rect card = mMediaCardBounds;
                // With no clock the subject would just cover the other lock screen items.
                if (mClockBounds.isEmpty()) return;
                if (card == null
                        && GlassBackdrop.INSTANCE.getRegions().isEmpty()) {
                    super.draw(canvas);
                    return;
                }
                getLocationInWindow(mLoc);
                canvas.save();
                if (mClockBounds.size() == 1) {
                    // Only over the clock: elsewhere the subject would cover the media card,
                    // the lock icon and the other lock screen items
                    final Rect clock = mClockBounds.valueAt(0);
                    canvas.clipRect(clock.left - mLoc[0], clock.top - mLoc[1],
                            clock.right - mLoc[0], clock.bottom - mLoc[1]);
                } else if (!mClockBounds.isEmpty()) {
                    mClockClip.rewind();
                    for (int i = 0; i < mClockBounds.size(); i++) {
                        Rect clock = mClockBounds.valueAt(i);
                        mClockClip.addRect(clock.left - mLoc[0], clock.top - mLoc[1],
                                clock.right - mLoc[0], clock.bottom - mLoc[1], Path.Direction.CW);
                    }
                    canvas.clipPath(mClockClip);
                }
                if (card != null) {
                    // Leave the lockscreen media card uncovered
                    canvas.clipOutRect(card.left - mLoc[0], card.top - mLoc[1],
                            card.right - mLoc[0], card.bottom - mLoc[1]);
                }
                final int holes = saveForGlassHoles(this, canvas);
                final int dimSave = dimLikeWallpaper(this, canvas, holes);
                super.draw(canvas);
                applyWallpaperDim(canvas, dimSave);
                cutGlassHoles(canvas, holes);
                canvas.restore();
            }

            @Override
            protected void onAttachedToWindow() {
                super.onAttachedToWindow();
                registerTunable();
                updateWallpaperZoomListener();
                getViewTreeObserver().addOnPreDrawListener(mDimWatcher);
            }

            @Override
            protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                super.onLayout(changed, left, top, right, bottom);
                attachBackgroundLayer();
                applyWallpaperZoom();
            }

            @Override
            protected void onConfigurationChanged(Configuration configuration) {
                super.onConfigurationChanged(configuration);
                mMainHandler.post(() -> {
                    if (!mTunableRegistered) return;
                    Rect bounds = getDepthWallpaperBounds();
                    if (mWallpaperLoaded && mLoadedBounds != null
                            && !bounds.equals(mLoadedBounds)) {
                        updateDepthWallpaper(true);
                    } else if (mLoadWallpaperTask != null
                            && !bounds.equals(mLoadWallpaperTask.mDisplayBounds)) {
                        updateDepthWallpaper(true);
                    } else {
                        updateDepthWallpaperVisibility();
                    }
                });
            }

            @Override
            protected void onDetachedFromWindow() {
                super.onDetachedFromWindow();
                getViewTreeObserver().removeOnPreDrawListener(mDimWatcher);
                if (mLockScreenBackground.getParent() instanceof ViewGroup parent) {
                    parent.removeView(mLockScreenBackground);
                }
                WallpaperDepthUtils.this.onDetachedFromWindow();
            }
        };
        mLockScreenSubject.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
        // Make view non-interactive so touches pass through to notifications
        setNonInteractive(mLockScreenSubject);
        GlassBackdrop.addListener(() -> {
            mLockScreenBackground.invalidate();
            mLockScreenSubject.invalidate();
        });
        registerTunable();
    }

    /**
     * Leaves the glass regions (notification cards, shortcuts) undrawn, so their window blur of
     * the real wallpaper behind the window shows instead of this sharp copy. The holes are cut
     * out of a layer on the GPU: clipping out their union path made Skia draw a full-screen
     * mask on the CPU and upload it on every frame the cards moved.
     *
     * @return the save count for {@link #cutGlassHoles}, or -1 when there is nothing to cut
     */
    private int saveForGlassHoles(View view, Canvas canvas) {
        mGlassHoleCount = 0;
        if (GlassBackdrop.INSTANCE.getRegions().isEmpty()
                || !(view.getParent() instanceof View parent)) {
            return -1;
        }
        parent.getLocationInWindow(mGlassParentLoc);
        // The views are scaled with the wallpaper zoom.
        view.getMatrix().invert(mGlassMatrix);
        final float dx = mGlassParentLoc[0] + view.getLeft();
        final float dy = mGlassParentLoc[1] + view.getTop();
        for (GlassBackdrop.Region region : GlassBackdrop.INSTANCE.getRegions().values()) {
            if (region.liveAlpha() <= 0f) continue;
            final androidx.compose.ui.geometry.Rect b = region.liveBounds();
            if (mGlassHoleCount == mGlassHoleRects.size()) mGlassHoleRects.add(new RectF());
            if (mGlassHoleCount == mGlassHoleCorners.length) {
                mGlassHoleCorners = java.util.Arrays.copyOf(mGlassHoleCorners,
                        mGlassHoleCount * 2);
            }
            final RectF hole = mGlassHoleRects.get(mGlassHoleCount);
            hole.set(b.getLeft() - dx, b.getTop() - dy, b.getRight() - dx, b.getBottom() - dy);
            mGlassMatrix.mapRect(hole);
            mGlassHoleCorners[mGlassHoleCount++] = mGlassMatrix.mapRadius(region.getCorner());
        }
        if (mGlassHoleCount == 0) return mGlassHoleSave = -1;
        return mGlassHoleSave =
                canvas.saveLayer(0f, 0f, view.getWidth(), view.getHeight(), null);
    }

    private int mGlassHoleSave = -1;
    private static final float MAX_SUBJECT_DIM = 0.5f;
    private int mDimColor;
    private final Paint mDimPaint = newDimPaint();

    private static Paint newDimPaint() {
        final Paint paint = new Paint();
        paint.setXfermode(new android.graphics.PorterDuffXfermode(
                android.graphics.PorterDuff.Mode.SRC_ATOP));
        return paint;
    }

    /**
     * The lock screen scrim dims the wallpaper behind the subject; the subject is drawn above it.
     * Drawn only over the clock, an undimmed subject showed as a lighter box, so it takes the
     * same dim.
     *
     * @return the save count for {@link #applyWallpaperDim}, or -1 when there is no dim
     */
    /** The lock screen scrim's dim over the wallpaper now, or 0 without one. */
    private static int scrimDim(View view) {
        final int sceneDim = com.android.systemui.penguin.DepthSubject.Companion.getWallpaperDim();
        if (sceneDim != 0) return sceneDim;
        final View scrim = view.getRootView().findViewById(com.android.systemui.res.R.id.scrim_behind);
        if (!(scrim instanceof com.android.systemui.scrim.ScrimView behind)
                || behind.getVisibility() != View.VISIBLE) {
            return 0;
        }
        final float alpha = behind.getViewAlpha() * behind.getAlpha();
        final int tint = behind.getTint();
        // The keyguard dims by about 0.2; a higher value means this scrim is not over the
        // wallpaper now.
        if (alpha <= 0f || alpha > MAX_SUBJECT_DIM) return 0;
        return android.graphics.Color.argb(Math.round(255 * Math.min(1f, alpha)),
                android.graphics.Color.red(tint), android.graphics.Color.green(tint),
                android.graphics.Color.blue(tint));
    }

    // The subject is not redrawn when only the scrim changes.
    private final android.view.ViewTreeObserver.OnPreDrawListener mDimWatcher = () -> {
        final View subject = WallpaperDepthUtils.this.mLockScreenSubject;
        if (subject != null && subject.getVisibility() == View.VISIBLE
                && scrimDim(subject) != mDimColor) {
            subject.invalidate();
        }
        return true;
    };

    private int dimLikeWallpaper(View view, Canvas canvas, int holes) {
        mDimColor = scrimDim(view);
        if (mDimColor == 0) return -1;
        // The glass hole layer already isolates the subject.
        if (holes >= 0) return holes;
        return canvas.saveLayer(0f, 0f, view.getWidth(), view.getHeight(), null);
    }

    private void applyWallpaperDim(Canvas canvas, int save) {
        if (save < 0 || mDimColor == 0) return;
        mDimPaint.setColor(mDimColor);
        canvas.drawPaint(mDimPaint);
        if (save != mGlassHoleSave) canvas.restoreToCount(save);
    }

    private void cutGlassHoles(Canvas canvas, int save) {
        if (save < 0) return;
        for (int i = 0; i < mGlassHoleCount; i++) {
            final float corner = mGlassHoleCorners[i];
            canvas.drawRoundRect(mGlassHoleRects.get(i), corner, corner, mGlassHolePaint);
        }
        canvas.restoreToCount(save);
    }

    private static Paint newGlassHolePaint() {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setXfermode(new android.graphics.PorterDuffXfermode(
                android.graphics.PorterDuff.Mode.DST_OUT));
        return paint;
    }

    private static void setNonInteractive(View view) {
        view.setClickable(false);
        view.setFocusable(false);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        view.setVisibility(View.GONE);
    }

    public static WallpaperDepthUtils getInstance(Context context,
            Lazy<ScrimController> scrimControllerLazy) {
        if (instance == null) {
            instance = new WallpaperDepthUtils(context, scrimControllerLazy);
            DepthSubject.Companion.setInstance(instance);
        }
        return instance;
    }

    public static WallpaperDepthUtils get() {
        return instance;
    }

    /** The copy of the wallpaper sits under everything else in the window. */
    private void attachBackgroundLayer() {
        if (mLockScreenSubject.getParent() instanceof ViewGroup parent
                && mLockScreenBackground.getParent() == null) {
            parent.addView(mLockScreenBackground, 0);
        }
    }

    private void registerTunable() {
        if (mTunableRegistered) return;
        mTunableRegistered = true;
        mBroadcastDispatcher.registerReceiver(mWallpaperChangedReceiver,
                new IntentFilter(Intent.ACTION_WALLPAPER_CHANGED),
                new HandlerExecutor(mMainHandler), UserHandle.ALL);
        clearDepthWallpaperIfChanged();
        mTunerService.addTunable(mTunable, WALLPAPER_DEPTH_KEY,
                WALLPAPER_DEPTH_ENABLED_KEY, WALLPAPER_DEPTH_OPACITY_KEY,
                WALLPAPER_DEPTH_OFFSET_X_KEY, WALLPAPER_DEPTH_OFFSET_Y_KEY,
                WALLPAPER_DEPTH_BOTTOM_FADE_KEY, WALLPAPER_DEPTH_FADE_CURVE_KEY,
                WALLPAPER_DEPTH_BOTTOM_INSET_KEY, WALLPAPER_DEPTH_FLOATING_KEY);
    }

    private int getLockWallpaperId(int userId) {
        WallpaperManager wm = WallpaperManager.getInstance(mContext);
        int lockId = wm.getWallpaperIdForUser(WallpaperManager.FLAG_LOCK, userId);
        return lockId > 0 ? lockId
                : wm.getWallpaperIdForUser(WallpaperManager.FLAG_SYSTEM, userId);
    }

    private boolean isGalleryLockWallpaper(int userId) {
        WallpaperManager wm = WallpaperManager.getInstance(mContext);
        int which = wm.getWallpaperIdForUser(WallpaperManager.FLAG_LOCK, userId) > 0
                ? WallpaperManager.FLAG_LOCK : WallpaperManager.FLAG_SYSTEM;
        WallpaperInfo info = wm.getWallpaperInfo(which, userId);
        return info != null && "com.android.wallpaper".equals(info.getPackageName())
                && info.getServiceName().startsWith("com.android.customization.gallery.");
    }

    private final BroadcastReceiver mWallpaperChangedReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (mTunableRegistered && Intent.ACTION_WALLPAPER_CHANGED.equals(intent.getAction())) {
                clearDepthWallpaperIfChanged();
            }
        }
    };

    /**
     * Drops the subject when it was cut from another user's wallpaper or from a lock wallpaper
     * that has since been replaced, so a stale subject never floats over a new wallpaper.
     */
    private void clearDepthWallpaperIfChanged() {
        if (mWallpaperSubjectPath == null) {
            return;
        }
        if (mSubjectUserId != mUserTracker.getUserId()) {
            mWallpaperSubjectPath = null;
            clearDepthWallpaper();
            updateWallpaperZoomListener();
            return;
        }
        int lockWallpaperId = getLockWallpaperId(mSubjectUserId);
        if (mSubjectWallpaperId == lockWallpaperId) {
            return;
        }
        // The gallery puts its effect over the photo the subject was just cut from, and the
        // effect masks itself with that subject, so the new wallpaper keeps it.
        if (isGalleryLockWallpaper(mSubjectUserId)) {
            mSubjectWallpaperId = lockWallpaperId;
            return;
        }
        String currentSubjectPath = mTunerService.getValue(WALLPAPER_DEPTH_KEY);
        if (currentSubjectPath != null && !currentSubjectPath.equals(mWallpaperSubjectPath)) {
            mTunable.onTuningChanged(WALLPAPER_DEPTH_KEY, currentSubjectPath);
            return;
        }
        mWallpaperSubjectPath = null;
        clearDepthWallpaper();
        updateWallpaperZoomListener();
        mTunerService.setValue(WALLPAPER_DEPTH_KEY, (String) null);
    }

    @Override
    public void setClockBounds(Object owner, Rect bounds) {
        final Rect old = mClockBounds.get(owner);
        if (Objects.equals(old, bounds)) return;
        if (bounds == null || bounds.isEmpty()) {
            if (mClockBounds.remove(owner) == null) return;
        } else {
            mClockBounds.put(owner, new Rect(bounds));
        }
        mLockScreenSubject.invalidate();
    }

    @Override
    public void setMediaCardBounds(Rect bounds) {
        final Rect old = mMediaCardBounds;
        if (old == null ? bounds == null : old.equals(bounds)) return;
        mMediaCardBounds = bounds == null ? null : new Rect(bounds);
        mLockScreenSubject.postInvalidateOnAnimation();
    }

    @Override
    public void setExpandedMediaArtVisible(boolean visible) {
        if (mExpandedMediaArtVisible == visible) return;
        mExpandedMediaArtVisible = visible;
        updateDepthWallpaperVisibility();
    }

    @Override
    public void setLockscreenScene(boolean onLockscreen) {
        if (mOnLockscreenScene == onLockscreen) return;
        mOnLockscreenScene = onLockscreen;
        if (onLockscreen) {
            updateDepthWallpaperVisibility();
        } else {
            hideDepthWallpaperImmediate();
        }
    }

    public void onUnlockStarted() {
        if (mUnlocking) return;
        mUnlocking = true;
        hideDepthWallpaperImmediate();
    }

    public void onUnlockCancelled() {
        if (!mUnlocking) return;
        mUnlocking = false;
        runOnMain(() -> {
            mLockScreenSubject.animate().cancel();
            mLockScreenSubject.setAlpha(1f);
            mLockScreenBackground.animate().cancel();
            mLockScreenBackground.setAlpha(1f);
        });
        updateDepthWallpaperVisibility();
    }

    public void onUnlockCompleted() {
        mUnlocking = false;
    }

    @Override
    public void onDozingChanged(boolean dozing) {
        if (mDozing == dozing) return;
        mDozing = dozing;
        if (mDozing) {
            hideDepthWallpaper();
        } else {
            updateDepthWallpaperVisibility();
            // The scrim reaches KEYGUARD a little after the doze ends
            mLockScreenSubject.postDelayed(this::updateDepthWallpaperVisibility, 200);
            mLockScreenSubject.postDelayed(this::updateDepthWallpaperVisibility, 500);
        }
    }

    @Override
    public void onBouncerShowingChanged(boolean showing) {
        if (mBouncerShowing == showing) return;
        mBouncerShowing = showing;
        if (mBouncerShowing) {
            hideDepthWallpaperImmediate();
        } else {
            updateDepthWallpaperVisibility();
        }
    }

    @Override
    public void onGlanceableHubShowingChanged(boolean showing) {
        if (mGlanceableHubShowing == showing) return;
        mGlanceableHubShowing = showing;
        if (mGlanceableHubShowing) {
            hideDepthWallpaperImmediate();
        } else {
            updateDepthWallpaperVisibility();
        }
    }

    private final TunerService.Tunable mTunable = new TunerService.Tunable() {
        @Override
        public void onTuningChanged(String key, String newValue) {
            switch (key) {
                case WALLPAPER_DEPTH_ENABLED_KEY:
                    mDWallpaperEnabled = TunerService.parseIntegerSwitch(newValue, false);
                    updateWallpaperZoomListener();
                    updateDepthWallpaper(true);
                    break;
                case WALLPAPER_DEPTH_KEY:
                    mWallpaperSubjectPath = newValue;
                    mSubjectUserId = mUserTracker.getUserId();
                    mSubjectWallpaperId = getLockWallpaperId(mSubjectUserId);
                    updateWallpaperZoomListener();
                    updateDepthWallpaper(true);
                    break;
                case WALLPAPER_DEPTH_OPACITY_KEY:
                    int opacity = TunerService.parseInteger(newValue, 100);
                    mDWallOpacity = Math.round(opacity * 2.55f);
                    if (mLockScreenSubject.getBackground() != null) {
                        mLockScreenSubject.getBackground().setAlpha(mDWallOpacity);
                    }
                    break;
                case WALLPAPER_DEPTH_OFFSET_X_KEY:
                    mOffsetX = TunerService.parseInteger(newValue, 0);
                    updateDepthWallpaper(true);
                    break;
                case WALLPAPER_DEPTH_OFFSET_Y_KEY:
                    mOffsetY = TunerService.parseInteger(newValue, 0);
                    updateDepthWallpaper(true);
                    break;
                case WALLPAPER_DEPTH_BOTTOM_FADE_KEY:
                    mBottomFadeDp = TunerService.parseInteger(newValue, DEFAULT_BOTTOM_FADE_DP);
                    applyBottomFade();
                    break;
                case WALLPAPER_DEPTH_FADE_CURVE_KEY:
                    mFadeCurvePercent = TunerService.parseInteger(
                            newValue, DEFAULT_FADE_CURVE_PERCENT);
                    applyFadeCurve();
                    break;
                case WALLPAPER_DEPTH_BOTTOM_INSET_KEY:
                    mBottomInsetDp = TunerService.parseInteger(newValue, DEFAULT_BOTTOM_INSET_DP);
                    applyBottomInset();
                    break;
                case WALLPAPER_DEPTH_FLOATING_KEY:
                    mFloating = TunerService.parseIntegerSwitch(newValue, false);
                    updateDepthWallpaperVisibility();
                    break;
                default:
                    break;
            }
        }
    };

    @Override
    public void setSubjectAlpha(float subjectAlpha) {
        mLockScreenSubject.post(() -> mLockScreenSubject.setAlpha(subjectAlpha));
    }

    private FadeBottomDrawable getSubjectDrawable() {
        return mLockScreenSubject.getBackground() instanceof FadeBottomDrawable d ? d : null;
    }

    private void applyBottomFade() {
        FadeBottomDrawable d = getSubjectDrawable();
        if (d != null) d.setFadeHeightPx(dpToPx(mBottomFadeDp));
    }

    private void applyBottomInset() {
        FadeBottomDrawable d = getSubjectDrawable();
        if (d != null) d.setBottomInsetPx(dpToPx(mBottomInsetDp));
    }

    private void applyFadeCurve() {
        FadeBottomDrawable d = getSubjectDrawable();
        if (d != null) d.setFadeCurveExponent(computeFadeCurveExponent());
    }

    private float computeFadeCurveExponent() {
        float percent = MathUtils.constrain(mFadeCurvePercent, 0, 100) / 100f;
        return 0.2f + percent * 0.8f;
    }

    private int dpToPx(int dp) {
        DisplayMetrics displayMetrics = mContext.getResources().getDisplayMetrics();
        return Math.round(dp * displayMetrics.density);
    }

    @Override
    public void updateDepthWallpaper() {
        updateDepthWallpaper(false);
    }

    @Override
    public View getView() {
        return mLockScreenSubject;
    }

    public FrameLayout getDepthWallpaperView() {
        return mLockScreenSubject;
    }

    public FrameLayout getBackgroundView() {
        return mLockScreenBackground;
    }

    private void updateWallpaperZoomListener() {
        if (!isDWallpaperEnabled() || !mLockScreenSubject.isAttachedToWindow()) {
            unregisterWallpaperZoomListener();
            updateDepthWallpaperVisibility();
            return;
        }
        if (mWallpaperZoomListener != null) return;
        mWallpaperZoomDisplayId = mLockScreenSubject.getDisplay().getDisplayId();
        mWallpaperZoomListener = new IWallpaperZoomListener.Stub() {
            @Override
            public void onWallpaperZoomChanged(float scale, float pivotX, float pivotY) {
                mMainHandler.post(() -> {
                    if (mWallpaperZoomListener != this) return;
                    boolean firstUpdate = !mHasWallpaperZoom;
                    setWallpaperZoom(scale, pivotX, pivotY);
                    if (firstUpdate) {
                        updateDepthWallpaperVisibility();
                    }
                });
            }
        };
        try {
            WindowManagerGlobal.getWindowManagerService().registerWallpaperZoomListener(
                    mWallpaperZoomListener, mWallpaperZoomDisplayId);
        } catch (RemoteException | IllegalArgumentException e) {
            Log.w(TAG, "Unable to listen for wallpaper zoom", e);
            mWallpaperZoomListener = null;
            // Still show the layers, just without following the zoom
            setWallpaperZoom(1f, Float.NaN, Float.NaN);
        }
    }

    private void unregisterWallpaperZoomListener() {
        if (mWallpaperZoomListener == null) return;
        IWallpaperZoomListener listener = mWallpaperZoomListener;
        mWallpaperZoomListener = null;
        mHasWallpaperZoom = false;
        try {
            WindowManagerGlobal.getWindowManagerService().unregisterWallpaperZoomListener(
                    listener, mWallpaperZoomDisplayId);
        } catch (RemoteException e) {
            Log.w(TAG, "Unable to remove wallpaper zoom listener", e);
        }
    }

    private void setWallpaperZoom(float scale, float pivotX, float pivotY) {
        mWallpaperZoomScale = Float.isFinite(scale) && scale > 0f ? scale : 1f;
        mWallpaperZoomPivotX = pivotX;
        mWallpaperZoomPivotY = pivotY;
        mHasWallpaperZoom = true;
        applyWallpaperZoom();
    }

    /** Scales both layers exactly like the system wallpaper, around the same screen point. */
    private void applyWallpaperZoom() {
        if (!mHasWallpaperZoom) return;
        applyWallpaperZoom(mLockScreenBackground);
        applyWallpaperZoom(mLockScreenSubject);
    }

    private void applyWallpaperZoom(View view) {
        if (Float.isFinite(mWallpaperZoomPivotX) && Float.isFinite(mWallpaperZoomPivotY)
                && view.getParent() instanceof View parent) {
            parent.getLocationOnScreen(mParentLocation);
            view.setPivotX(mWallpaperZoomPivotX - mParentLocation[0] - view.getLeft());
            view.setPivotY(mWallpaperZoomPivotY - mParentLocation[1] - view.getTop());
        } else {
            view.setPivotX(view.getWidth() / 2f);
            view.setPivotY(view.getHeight() / 2f);
        }
        view.setScaleX(mWallpaperZoomScale);
        view.setScaleY(mWallpaperZoomScale);
    }

    private boolean isDWallpaperEnabled() {
        return mDWallpaperEnabled && mWallpaperSubjectPath != null
                && !mWallpaperSubjectPath.isEmpty();
    }

    private boolean isAlbumArtVisible() {
        try {
            MediaViewController controller = MediaViewController.get(mContext);
            return controller != null && controller.albumArtVisible();
        } catch (Throwable t) {
            return false;
        }
    }

    private ScrimState getScrimState() {
        try {
            ScrimController controller = mScrimControllerLazy != null
                    ? mScrimControllerLazy.get() : null;
            return controller != null ? controller.getState() : null;
        } catch (Throwable t) {
            // Ignore legacy assertion error if SceneContainer is active
            return null;
        }
    }

    private boolean canShowDepthWallpaper() {
        final ScrimState state = getScrimState();
        return isDWallpaperEnabled()
                && mWallpaperLoaded
                && mHasWallpaperZoom
                && !mDozing
                && !mBouncerShowing
                && !mGlanceableHubShowing
                && !mUnlocking
                && mOnLockscreenScene
                && (state == null || state == ScrimState.KEYGUARD)
                && mContext.getResources().getConfiguration().orientation
                        != Configuration.ORIENTATION_LANDSCAPE
                && !isAlbumArtVisible()
                && !mExpandedMediaArtVisible;
    }

    @Override
    public void updateDepthWallpaperVisibility() {
        mLockScreenSubject.post(() -> {
            attachBackgroundLayer();
            final boolean canShow = canShowDepthWallpaper();
            if (Log.isLoggable(TAG, Log.DEBUG)) {
                Log.d(TAG, "visible=" + canShow + " loaded=" + mWallpaperLoaded
                        + " zoom=" + mHasWallpaperZoom + " dozing=" + mDozing
                        + " bouncer=" + mBouncerShowing + " hub=" + mGlanceableHubShowing
                        + " unlocking=" + mUnlocking + " lockscreen=" + mOnLockscreenScene
                        + " art=" + isAlbumArtVisible() + " expandedArt="
                        + mExpandedMediaArtVisible);
            }
            if (canShow) {
                mLockScreenSubject.animate().cancel();
                mLockScreenSubject.setAlpha(1f);
                mLockScreenBackground.animate().cancel();
                mLockScreenBackground.setAlpha(1f);
            }
            final int visibility = canShow ? View.VISIBLE : View.GONE;
            mLockScreenSubject.setVisibility(visibility);
            mLockScreenBackground.setVisibility(visibility);
            updateFloating(canShow);
        });
    }

    @Override
    public void hideDepthWallpaper() {
        mLockScreenSubject.post(() -> {
            updateFloating(false);
            mLockScreenSubject.setVisibility(View.GONE);
            mLockScreenBackground.setVisibility(View.GONE);
        });
    }

    @Override
    public void hideDepthWallpaperImmediate() {
        runOnMain(() -> {
            updateFloating(false);
            mLockScreenSubject.animate().cancel();
            mLockScreenBackground.animate().cancel();
            if (mLockScreenSubject.getVisibility() != View.VISIBLE) {
                mLockScreenBackground.setVisibility(View.GONE);
                return;
            }
            mLockScreenSubject.animate()
                    .alpha(0f)
                    .setDuration(120)
                    .withEndAction(() -> {
                        mLockScreenSubject.setAlpha(1f);
                        mLockScreenBackground.setAlpha(1f);
                        if (canShowDepthWallpaper()) return;
                        mLockScreenSubject.setVisibility(View.GONE);
                        mLockScreenBackground.setVisibility(View.GONE);
                    })
                    .start();
            mLockScreenBackground.animate().alpha(0f).setDuration(120).start();
        });
    }

    private void runOnMain(Runnable r) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            r.run();
        } else {
            mMainHandler.post(r);
        }
    }

    private void updateFloating(boolean subjectShowing) {
        if (subjectShowing && mFloating
                && mLockScreenSubject.getParent() instanceof ViewGroup root) {
            mFloatingMotion.start(root);
        } else {
            mFloatingMotion.stop();
        }
    }

    /** Always portrait, so sleeping in landscape never stretches the layers. */
    private Rect getDepthWallpaperBounds() {
        Rect bounds = mContext.getSystemService(WindowManager.class)
                .getCurrentWindowMetrics()
                .getBounds();
        return new Rect(0, 0,
                Math.min(bounds.width(), bounds.height()),
                Math.max(bounds.width(), bounds.height()));
    }

    public Bitmap getResizedBitmap(Bitmap wallpaperBitmap, float xOffsetDp, float yOffsetDp) {
        return getResizedBitmap(wallpaperBitmap, xOffsetDp, yOffsetDp,
                getDepthWallpaperBounds(), mContext.getResources().getDisplayMetrics().density);
    }

    /** Center-crops to the bounds; the offset moves the image without clamping it. */
    private static Bitmap getResizedBitmap(Bitmap wallpaperBitmap, float xOffsetDp,
            float yOffsetDp, Rect displayBounds, float density) {
        int width = displayBounds.width();
        int height = displayBounds.height();
        float scale = Math.max(width / (float) wallpaperBitmap.getWidth(),
                height / (float) wallpaperBitmap.getHeight());
        Matrix matrix = new Matrix();
        matrix.setScale(scale, scale);
        matrix.postTranslate(
                (width - wallpaperBitmap.getWidth() * scale) / 2f + xOffsetDp * density,
                (height - wallpaperBitmap.getHeight() * scale) / 2f + yOffsetDp * density);
        Bitmap resizedBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(resizedBitmap);
        canvas.drawBitmap(wallpaperBitmap, matrix, new Paint(Paint.FILTER_BITMAP_FLAG));
        return resizedBitmap;
    }

    @Override
    public void updateDepthWallpaper(boolean forced) {
        if (!mTunableRegistered || !isDWallpaperEnabled()) {
            clearDepthWallpaper();
            return;
        }
        if (forced || (!mWallpaperLoaded && mLoadWallpaperTask == null)) {
            // Keep the current layers on screen while the same subject is reloaded
            boolean keepLayers = mWallpaperLoaded
                    && mSubjectUserId == mUserTracker.getUserId()
                    && mSubjectWallpaperId == getLockWallpaperId(mSubjectUserId)
                    && Objects.equals(mLoadedSubjectPath, mWallpaperSubjectPath);
            if (keepLayers) {
                if (mLoadWallpaperTask != null) mLoadWallpaperTask.cancel(false);
            } else {
                clearDepthWallpaper();
            }
            mLoadWallpaperTask = new LoadWallpaperTask(mWallpaperSubjectPath, mOffsetX, mOffsetY,
                    mSubjectUserId);
            mLoadWallpaperTask.execute();
        }
        updateDepthWallpaperVisibility();
    }

    private void clearDepthWallpaper() {
        if (mLoadWallpaperTask != null) {
            mLoadWallpaperTask.cancel(false);
            mLoadWallpaperTask = null;
        }
        mWallpaperLoaded = false;
        mLoadedBounds = null;
        mLoadedSubjectPath = null;
        updateFloating(false);
        mLockScreenSubject.animate().cancel();
        mLockScreenSubject.setVisibility(View.GONE);
        mLockScreenSubject.setAlpha(1f);
        mLockScreenSubject.setBackground(null);
        mLockScreenBackground.animate().cancel();
        mLockScreenBackground.setVisibility(View.GONE);
        mLockScreenBackground.setAlpha(1f);
        mLockScreenBackground.setBackground(null);
    }

    /** The lock wallpaper as the subject extractor saw it; null under a live wallpaper. */
    private Bitmap loadLockWallpaperBitmap(int userId) {
        Context userContext = mContext.createContextAsUser(UserHandle.of(userId), 0);
        WallpaperManager wm = WallpaperManager.getInstance(userContext);
        if (wm == null) return null;
        try {
            if (wm.getWallpaperInfo(WallpaperManager.FLAG_LOCK) != null) {
                // Keep the live wallpaper visible behind the subject
                return null;
            }
        } catch (Exception ignored) {
        }
        for (int which : new int[] {WallpaperManager.FLAG_LOCK, WallpaperManager.FLAG_SYSTEM}) {
            try (ParcelFileDescriptor pfd = wm.getWallpaperFile(which)) {
                if (pfd != null) {
                    Bitmap bmp = BitmapFactory.decodeFileDescriptor(pfd.getFileDescriptor());
                    if (bmp != null) return bmp;
                }
            } catch (Exception ignored) {
            }
        }
        try {
            Drawable drawable = wm.getDrawable();
            if (drawable instanceof BitmapDrawable bd && bd.getBitmap() != null) {
                return bd.getBitmap().copy(Bitmap.Config.ARGB_8888, false);
            }
        } catch (Exception ignored) {
        }
        try {
            File deFile = new File(userContext.createDeviceProtectedStorageContext()
                    .getFilesDir(), "wallpaper.jpg");
            if (deFile.exists()) {
                return BitmapFactory.decodeFile(deFile.getAbsolutePath());
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static final class WallpaperLayers {
        final Drawable background;
        final FadeBottomDrawable subject;

        WallpaperLayers(Drawable background, FadeBottomDrawable subject) {
            this.background = background;
            this.subject = subject;
        }
    }

    private class LoadWallpaperTask extends AsyncTask<Void, Void, WallpaperLayers> {
        private final String mSubjectPath;
        private final int mSubjectOffsetX;
        private final int mSubjectOffsetY;
        private final int mUserId;
        private final Rect mDisplayBounds;
        private final float mDensity;
        private final int mFadePx;
        private final int mInsetPx;
        private final float mCurve;

        LoadWallpaperTask(String subjectPath, int offsetX, int offsetY, int userId) {
            mSubjectPath = subjectPath;
            mSubjectOffsetX = offsetX;
            mSubjectOffsetY = offsetY;
            mUserId = userId;
            mDisplayBounds = getDepthWallpaperBounds();
            mDensity = mContext.getResources().getDisplayMetrics().density;
            mFadePx = dpToPx(mBottomFadeDp);
            mInsetPx = dpToPx(mBottomInsetDp);
            mCurve = computeFadeCurveExponent();
        }

        @Override
        protected WallpaperLayers doInBackground(Void... voids) {
            try {
                if (isCancelled()) return null;
                Bitmap bitmap = BitmapFactory.decodeFile(mSubjectPath);
                if (bitmap == null) {
                    Log.w(TAG, "Failed to decode subject " + mSubjectPath);
                    return null;
                }
                Bitmap subject = getResizedBitmap(bitmap, mSubjectOffsetX, mSubjectOffsetY,
                        mDisplayBounds, mDensity);
                bitmap.recycle();
                if (isCancelled()) return null;

                FadeBottomDrawable subjectDrawable = new FadeBottomDrawable(subject, mFadePx);
                subjectDrawable.setFadeCurveExponent(mCurve);
                subjectDrawable.setBottomInsetPx(mInsetPx);

                Drawable backgroundDrawable = null;
                Bitmap wallpaper = loadLockWallpaperBitmap(mUserId);
                if (wallpaper != null && !isCancelled()) {
                    Bitmap resized = getResizedBitmap(wallpaper, 0, 0, mDisplayBounds, mDensity);
                    wallpaper.recycle();
                    backgroundDrawable = new BitmapDrawable(mContext.getResources(), resized);
                }
                return new WallpaperLayers(backgroundDrawable, subjectDrawable);
            } catch (OutOfMemoryError e) {
                Log.e(TAG, "Out of memory loading the depth wallpaper", e);
                return null;
            } catch (Exception e) {
                Log.e(TAG, "Error loading the depth wallpaper", e);
                return null;
            }
        }

        @Override
        protected void onPostExecute(WallpaperLayers layers) {
            if (mLoadWallpaperTask != this || isCancelled()) return;
            clearDepthWallpaperIfChanged();
            if (mLoadWallpaperTask != this) return;
            mLoadWallpaperTask = null;
            if (!isDWallpaperEnabled() || layers == null) {
                clearDepthWallpaper();
                return;
            }
            mLockScreenBackground.setBackground(layers.background);
            mLockScreenSubject.setBackground(layers.subject);
            layers.subject.setAlpha(mDWallOpacity);
            applyBottomFade();
            applyFadeCurve();
            applyBottomInset();
            mWallpaperLoaded = true;
            mLoadedBounds = new Rect(mDisplayBounds);
            mLoadedSubjectPath = mSubjectPath;
            applyWallpaperZoom();
            updateDepthWallpaperVisibility();
        }
    }

    public void onDetachedFromWindow() {
        unregisterWallpaperZoomListener();
        clearDepthWallpaper();
        mBroadcastDispatcher.unregisterReceiver(mWallpaperChangedReceiver);
        mTunerService.removeTunable(mTunable);
        mTunableRegistered = false;
    }
}
