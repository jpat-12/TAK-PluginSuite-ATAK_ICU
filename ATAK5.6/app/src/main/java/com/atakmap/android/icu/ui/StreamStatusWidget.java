package com.atakmap.android.icu.ui;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import com.atakmap.android.icu.ICUVideoDropDownReceiver;
import com.atakmap.android.icu.plugin.R;
import com.atakmap.android.ipc.AtakBroadcast;
import com.atakmap.android.maps.MapTextFormat;
import com.atakmap.android.maps.MapView;
import com.atakmap.android.navigation.views.NavView;
import com.atakmap.android.navigation.views.buttons.NavZoomButton;
import com.atakmap.android.widgets.LayoutWidget;
import com.atakmap.android.widgets.MapWidget;
import com.atakmap.android.widgets.MarkerIconWidget;
import com.atakmap.android.widgets.TextWidget;
import com.atakmap.coremap.log.Log;
import com.atakmap.coremap.maps.assets.Icon;
import com.atakmap.map.AtakMapView;
import com.atakmap.map.opengl.GLRenderGlobals;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Persistent map-anchored status indicator — a camera button in the style of ATAK's own
 * map controls, with a small red/amber/green status dot and a pulsing "LIVE" label while streaming, mirroring ATAK's built-in
 * "Display Connection Widget" (Settings › Network Preferences › Network Connection
 * Preferences). Lives in the plugin's own {@link LayoutWidget} (owned by
 * {@code ICUVideoMapComponent}, an {@code AbstractWidgetMapComponent}), so it renders
 * on the map regardless of whether the plugin's drop-down pane is open.
 *
 * <p>Defaults to sitting directly below ATAK's on-screen zoom +/- control
 * ({@link NavZoomButton}, found by walking {@link NavView}'s view tree — there's no
 * public accessor for it) so it reads as part of the same left-side HUD cluster. A
 * long-press-and-drag on the icon lets the user relocate it; once moved, the custom
 * position is persisted (per device) and the zoom-button auto-alignment is disabled
 * until app data is cleared. A plain tap always opens the plugin pane.</p>
 */
public class StreamStatusWidget implements AtakMapView.OnMapViewResizedListener {

    private static final String TAG = "ICU.StreamStatusWidget";

    // Same box as ATAK's nav buttons. The ring in ic_map_button fills the middle 32dp of it,
    // so distances below are measured from the box, not from the ring.
    private static final float ICON_DP       = 48f;
    private static final float DOT_CENTER_DP = 34.8f; // on the ring, lower right
    private static final float DOT_RADIUS_DP = 4.5f;
    private static final float SHADOW_DP     = 1.5f;
    private static final float LABEL_TOP_DP  = 43f;   // just under the ring

    // The button from before 3.3.5: the ICU logo with a bigger dot on its corner, in the same box.
    private static final float CLASSIC_INSET_DP      = 4f;
    private static final float CLASSIC_LOGO_DP       = 40f;
    private static final float CLASSIC_DOT_CENTER_DP = 37f;   // on the logo, lower right
    private static final float CLASSIC_DOT_RADIUS_DP = 6f;
    private static final float CLASSIC_LABEL_TOP_DP  = 45f;

    private static final float LABEL_TEXT_DP = 10f;
    private static final float MARGIN_X_DP   = 16f;
    private static final float LABEL_RESERVE_DP = 14f; // vertical room to keep "LIVE" on-screen

    private static final String PREFS_NAME  = "icu_status_widget";
    private static final String KEY_USER_POSITIONED = "user_positioned";
    private static final String KEY_X = "pos_x";
    private static final String KEY_Y = "pos_y";

    // "LIVE" breathes between MIN_ALPHA and full opacity over PULSE_PERIOD_MS.
    private static final int  MIN_ALPHA        = 70;
    private static final long PULSE_PERIOD_MS  = 1400L;
    private static final long PULSE_FRAME_MS   = 50L;
    private static final int  LIVE_TEXT_RGB    = 0x2ECC71;

    private final MapView mapView;
    private final LayoutWidget rootLayout;
    private final MarkerIconWidget iconWidget = new MarkerIconWidget();
    private final TextWidget liveText;
    private final SharedPreferences prefs;

    private final Context pluginContext;
    private boolean classic;
    /** The dot: red, amber or green. Only LIVE shows the label. */
    public enum State {
        IDLE(0xFFE74C3C), CONNECTING(0xFFF5A623), LIVE(0xFF2ECC71);
        final int dotColor;
        State(int dotColor) { this.dotColor = dotColor; }
    }

    private final Bitmap[] images = new Bitmap[State.values().length];
    private final Icon[] icons = new Icon[State.values().length];
    // ATAK's overlay scaling that the icons and label were last sized for.
    private float builtScale;

    private final float density;
    private final float iconPx;
    private final float marginXPx;
    private final float labelReservePx;

    private State state = State.IDLE;
    private boolean userPositioned;
    private float customX;
    private float customY;

    // Drag state (icon widget is the drag handle for the whole group).
    private float dragAnchorDX;
    private float dragAnchorDY;
    private boolean longPressArmed;
    private boolean dragMoved;

    private final ViewTreeObserver.OnGlobalLayoutListener navLayoutListener = this::relayout;
    private final Handler pulseHandler = new Handler(Looper.getMainLooper());
    private long pulseStartMs;
    private final Runnable pulseTick = new Runnable() {
        @Override public void run() {
            if (state != State.LIVE) return;
            long elapsed = System.currentTimeMillis() - pulseStartMs;
            double phase = (elapsed % PULSE_PERIOD_MS) / (double) PULSE_PERIOD_MS;
            double wave = 0.5 - 0.5 * Math.cos(phase * 2 * Math.PI); // 0 -> 1 -> 0
            int alpha = (int) (MIN_ALPHA + wave * (255 - MIN_ALPHA));
            liveText.setColor((alpha << 24) | LIVE_TEXT_RGB);
            pulseHandler.postDelayed(this, PULSE_FRAME_MS);
        }
    };

    public StreamStatusWidget(MapView mapView, Context pluginContext, LayoutWidget rootLayout) {
        this.mapView = mapView;
        this.rootLayout = rootLayout;
        this.pluginContext = pluginContext;

        density        = mapView.getContext().getResources().getDisplayMetrics().density;
        iconPx         = ICON_DP * density;
        marginXPx      = MARGIN_X_DP * density;
        labelReservePx = LABEL_RESERVE_DP * density;

        // Persist against the HOST ATAK context: a plugin context's SharedPreferences
        // are not backed by ATAK's persistent data dir and are lost on restart. Unlike
        // the resource/icon lookups below (which MUST use the plugin package), a named
        // prefs file keyed off the host context is collision-free and persistent.
        prefs = mapView.getContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        userPositioned = prefs.getBoolean(KEY_USER_POSITIONED, false);
        customX = prefs.getFloat(KEY_X, 0f);
        customY = prefs.getFloat(KEY_Y, 0f);

        drawImages();

        liveText = new TextWidget("LIVE");
        liveText.setColor(0xFF000000 | LIVE_TEXT_RGB);
        liveText.setBackground(TextWidget.TRANSLUCENT_BLACK);
        liveText.setVisible(false);
        // The label overlaps the button's hit box; touchable, it would swallow taps there.
        liveText.setTouchable(false);

        applyOverlayScale();

        // Tap = open the plugin pane. Long-press-and-drag = relocate the whole badge.
        iconWidget.addOnClickListener(new MapWidget.OnClickListener() {
            @Override public void onMapWidgetClick(MapWidget widget, MotionEvent event) {
                AtakBroadcast.getInstance().sendBroadcast(
                        new Intent(ICUVideoDropDownReceiver.SHOW));
            }
        });
        iconWidget.addOnPressListener(new MapWidget.OnPressListener() {
            @Override public void onMapWidgetPress(MapWidget widget, MotionEvent event) {
                dragAnchorDX = iconWidget.getPointX() - event.getX();
                dragAnchorDY = iconWidget.getPointY() - event.getY();
                longPressArmed = false;
                dragMoved = false;
            }
        });
        iconWidget.addOnLongPressListener(new MapWidget.OnLongPressListener() {
            @Override public void onMapWidgetLongPress(MapWidget widget) {
                longPressArmed = true;
            }
        });
        iconWidget.addOnMoveListener(new MapWidget.OnMoveListener() {
            @Override public boolean onMapWidgetMove(MapWidget widget, MotionEvent event) {
                if (!longPressArmed) return false;
                dragMoved = true;
                float x = clamp(event.getX() + dragAnchorDX, 0, mapView.getWidth() - iconPx);
                float y = clamp(event.getY() + dragAnchorDY, 0,
                        mapView.getHeight() - iconPx - labelReservePx);
                placeAt(x, y);
                return true;
            }
        });
        iconWidget.addOnUnpressListener(new MapWidget.OnUnpressListener() {
            @Override public void onMapWidgetUnpress(MapWidget widget, MotionEvent event) {
                if (dragMoved) {
                    userPositioned = true;
                    customX = iconWidget.getPointX();
                    customY = iconWidget.getPointY();
                    prefs.edit().putBoolean(KEY_USER_POSITIONED, true)
                            .putFloat(KEY_X, customX).putFloat(KEY_Y, customY).apply();
                }
                longPressArmed = false;
                dragMoved = false;
            }
        });

        rootLayout.addWidget(iconWidget);
        rootLayout.addWidget(liveText);
        mapView.addOnMapViewResizedListener(this);
        // Re-sync if the zoom button moves for a reason other than a map resize
        // (nav flipped to the right side, buttons toggled, etc) — no-op once the
        // user has dragged the badge to a custom position.
        NavView.getInstance().getViewTreeObserver().addOnGlobalLayoutListener(navLayoutListener);
        // First layout pass may not have happened yet when the plugin loads.
        mapView.post(this::relayout);
        relayout();
    }

    private boolean enabled = true;

    /** Show/hide the whole badge (user setting). Idempotent. */
    public void setEnabled(boolean on) {
        if (enabled == on) return;
        enabled = on;
        if (on) {
            rootLayout.addWidget(iconWidget);
            rootLayout.addWidget(liveText);
            mapView.post(this::relayout);
        } else {
            rootLayout.removeWidget(iconWidget);
            rootLayout.removeWidget(liveText);
        }
    }

    /** Draw the button as the ICU logo, as before 3.3.5 (user setting). Idempotent. */
    public void setClassic(boolean on) {
        if (classic == on) return;
        classic = on;
        drawImages();
        builtScale = 0f;               // so that relayout() rebuilds the icons
        relayout();
    }

    public void setState(State now) {
        if (state == now) return;
        state = now;
        showIcon();
        liveText.setVisible(state == State.LIVE);
        pulseHandler.removeCallbacks(pulseTick);
        if (state == State.LIVE) {
            pulseStartMs = System.currentTimeMillis();
            pulseHandler.post(pulseTick);
        } else {
            liveText.setColor(0xFF000000 | LIVE_TEXT_RGB); // reset to full opacity for next time
        }
    }

    public void dispose() {
        pulseHandler.removeCallbacks(pulseTick);
        mapView.removeOnMapViewResizedListener(this);
        NavView.getInstance().getViewTreeObserver().removeOnGlobalLayoutListener(navLayoutListener);
        rootLayout.removeWidget(iconWidget);
        rootLayout.removeWidget(liveText);
    }

    @Override
    public void onMapViewResized(AtakMapView view) {
        relayout();
    }

    /**
     * ATAK multiplies widget icon sizes, hit boxes and text by its overlay scaling setting, but
     * not widget positions. Divide it out, so that the badge keeps the size of the nav buttons
     * beside it and its parts stay lined up. Rebuilds only when the setting has changed.
     */
    private void applyOverlayScale() {
        float scale = GLRenderGlobals.getRelativeScaling();
        if (scale <= 0f || scale == builtScale) return;
        builtScale = scale;

        int size = Math.round(iconPx / scale);
        // A name per look: ATAK may keep the picture it first loaded from an address.
        String name = classic ? "icu_map_button_classic" : "icu_map_button";
        for (State s : State.values()) {
            icons[s.ordinal()] = toIcon(images[s.ordinal()],
                    name + "_" + s.name().toLowerCase(java.util.Locale.US) + ".png", size);
        }
        showIcon();

        int textSize = Math.max(1, Math.round(LABEL_TEXT_DP * density / scale));
        liveText.setTextFormat(new MapTextFormat(Typeface.DEFAULT_BOLD, textSize));
    }

    private void showIcon() {
        iconWidget.setIcon(icons[state.ordinal()]);
        // Take taps on the "LIVE" label too, which reads as part of the button. Must come
        // after setIcon(), which resets the bounds to exactly the bitmap.
        int side = Math.round(iconPx / builtScale);
        iconWidget.setMarkerHitBounds(0, 0, side,
                Math.round((iconPx + labelReservePx) / builtScale));
    }

    private void relayout() {
        applyOverlayScale();
        float x, y;
        if (userPositioned) {
            x = clamp(customX, 0, mapView.getWidth() - iconPx);
            y = clamp(customY, 0, mapView.getHeight() - iconPx - labelReservePx);
        } else {
            View zoomButton = findZoomButton(NavView.getInstance());
            if (zoomButton != null && zoomButton.getWidth() > 0) {
                int[] mapLoc = new int[2];
                mapView.getLocationOnScreen(mapLoc);
                int[] zoomLoc = new int[2];
                zoomButton.getLocationOnScreen(zoomLoc);
                // Centered under the zoom control. Both boxes have built-in padding, so
                // touching boxes give the same spacing as ATAK's own buttons.
                x = zoomLoc[0] - mapLoc[0] + (zoomButton.getWidth() - iconPx) / 2f;
                y = (zoomLoc[1] - mapLoc[1]) + zoomButton.getHeight();
            } else {
                // Zoom control not found (disabled, or NavView not laid out yet) — fall
                // back to a reasonable left-edge, vertically-centered position.
                x = marginXPx;
                y = mapView.getHeight() / 2f;
            }
        }
        placeAt(x, y);
    }

    private void placeAt(float x, float y) {
        iconWidget.setPoint(x, y);
        // Center the whole label: ATAK pads the text inside its background.
        float labelWidth = liveText.getSize(true, false)[0];
        liveText.setPoint(x + (iconPx - labelWidth) / 2f,
                y + (classic ? CLASSIC_LABEL_TOP_DP : LABEL_TOP_DP) * density);
    }

    private static float clamp(float v, float min, float max) {
        if (max < min) return min;
        return Math.max(min, Math.min(max, v));
    }

    /** Recursively searches ATAK's nav bar for the zoom +/- control (no public accessor). */
    private static View findZoomButton(View root) {
        if (root instanceof NavZoomButton) return root;
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findZoomButton(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private void drawImages() {
        for (State s : State.values())
            images[s.ordinal()] = classic ? drawClassicButton(s.dotColor) : drawButton(s.dotColor);
    }

    /** The button from before 3.3.5: the ICU logo with the status dot on its corner. */
    private Bitmap drawClassicButton(int dotColor) {
        int size = Math.round(iconPx);
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Drawable logo = pluginContext.getDrawable(R.drawable.ic_launcher);
        if (logo != null) {
            int from = Math.round(CLASSIC_INSET_DP * density);
            int to = from + Math.round(CLASSIC_LOGO_DP * density);
            logo.setBounds(from, from, to, to);
            logo.draw(canvas);
        }
        drawDot(canvas, dotColor, CLASSIC_DOT_CENTER_DP, CLASSIC_DOT_RADIUS_DP, 1f);
        return out;
    }

    /** Draws the button at its exact on-screen size: soft shadow, camera in a ring, status dot. */
    private Bitmap drawButton(int dotColor) {
        int size = Math.round(iconPx);
        Bitmap art = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Drawable button = pluginContext.getDrawable(R.drawable.ic_map_button);
        if (button != null) {
            button.setBounds(0, 0, size, size);
            button.draw(new Canvas(art));
        }

        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);

        // White lines need the shadow to stay readable on snow, sand and light imagery.
        Paint blur = new Paint();
        blur.setMaskFilter(new BlurMaskFilter(SHADOW_DP * density, BlurMaskFilter.Blur.NORMAL));
        int[] offset = new int[2];
        Bitmap shadow = art.extractAlpha(blur, offset);
        Paint black = new Paint();
        black.setColor(Color.BLACK);
        // Drawn twice, as ATAK does for its nav buttons, because one pass is too faint.
        for (int i = 0; i < 2; i++) {
            canvas.drawBitmap(shadow, offset[0], offset[1] + density * 0.5f, black);
        }
        canvas.drawBitmap(art, 0, 0, null);

        drawDot(canvas, dotColor, DOT_CENTER_DP, DOT_RADIUS_DP, 1.2f);
        return out;
    }

    private void drawDot(Canvas canvas, int color, float centerDp, float radiusDp, float lineDp) {
        float center = centerDp * density;
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(color);
        canvas.drawCircle(center, center, radiusDp * density, fill);

        Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
        outline.setColor(Color.WHITE);
        outline.setStyle(Paint.Style.STROKE);
        outline.setStrokeWidth(lineDp * density);
        canvas.drawCircle(center, center, radiusDp * density, outline);
    }

    /** Saves the image as a PNG, because ATAK loads widget icons only by address. */
    private Icon toIcon(Bitmap image, String cacheFileName, int size) {
        // ATAK's cache folder: this runs in ATAK's process, which can't write to the plugin's.
        File out = new File(mapView.getContext().getCacheDir(), cacheFileName);
        try (FileOutputStream os = new FileOutputStream(out)) {
            image.compress(Bitmap.CompressFormat.PNG, 100, os);
        } catch (Exception e) {
            Log.w(TAG, "toIcon: failed writing " + cacheFileName, e);
        }

        return new Icon.Builder()
                .setAnchor(0, 0)
                .setSize(size, size)
                .setImageUri(Icon.STATE_DEFAULT, "file://" + out.getAbsolutePath())
                .build();
    }
}
