/*
 * SPDX-FileCopyrightText: 2026 Gustyx-Power
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.intelligence.search;

import android.content.ContentResolver;
import android.content.Context;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;

import com.android.settings.intelligence.R;

import org.json.JSONObject;

/**
 * Applies the global HenshinOS Liquid Glass or Solid material from
 * Settings.Secure (henshin_panel_material and henshin_glass_style) to
 * SettingsIntelligence search bar and results card.
 */
final class HenshinSearchStyle {
    private static final String MATERIAL_KEY = "henshin_panel_material";
    private static final String STYLE_KEY = "henshin_glass_style";
    private static final String INTENSITY_KEY = "henshin_glass_intensity";
    private static final String CARD_CORNER_KEY = "henshin_settings_card_corner";
    private static final int DEFAULT_CORNER = 50;

    private final Context mContext;
    private final View mSearchBar;
    private final View mResultsCard;
    private ContentObserver mObserver;

    HenshinSearchStyle(Context context, View root) {
        mContext = context;
        mSearchBar = root.findViewById(R.id.search_bar);
        mResultsCard = root.findViewById(R.id.list_results);
        View container = root.findViewById(R.id.search_bar_container);
        if (container instanceof ViewGroup) {
            ((ViewGroup) container).setClipChildren(false);
            ((ViewGroup) container).setClipToPadding(false);
        }
        if (root instanceof ViewGroup) {
            ((ViewGroup) root).setClipChildren(false);
        }
    }

    void attach() {
        apply();
        if (mObserver != null) {
            return;
        }
        mObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override
            public void onChange(boolean selfChange, Uri uri) {
                apply();
            }
        };
        ContentResolver cr = mContext.getContentResolver();
        cr.registerContentObserver(Settings.Secure.getUriFor(MATERIAL_KEY), false, mObserver);
        cr.registerContentObserver(Settings.Secure.getUriFor(STYLE_KEY), false, mObserver);
        cr.registerContentObserver(Settings.Secure.getUriFor(INTENSITY_KEY), false, mObserver);
        cr.registerContentObserver(Settings.Secure.getUriFor(CARD_CORNER_KEY), false, mObserver);
    }

    void detach() {
        if (mObserver != null) {
            try {
                mContext.getContentResolver().unregisterContentObserver(mObserver);
            } catch (Exception ignored) {
            }
            mObserver = null;
        }
    }

    void apply() {
        boolean solid = Settings.Secure.getInt(
                mContext.getContentResolver(), MATERIAL_KEY, 0) != 0;
        boolean dark = (mContext.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        float density = mContext.getResources().getDisplayMetrics().density;
        Style s = readStyle(mContext);

        if (mSearchBar != null) {
            applySurface(mSearchBar, s, solid, dark, density, true);
        }
        if (mResultsCard != null) {
            applySurface(mResultsCard, s, solid, dark, density, false);
        }
    }

    private void applySurface(
            View target, Style s, boolean solid, boolean dark, float density, boolean isBar) {
        int cardColor = mContext.getColor(R.color.henshin_card);
        int glassBase = mContext.getColor(R.color.henshin_glass_base);
        int separatorColor = mContext.getColor(R.color.henshin_separator);
        int edgeColor = mContext.getColor(R.color.henshin_glass_edge);

        float cornerDp = cornerDp(s.corner);
        float cornerPx = cornerDp * density;

        if (solid) {
            if (isBar) {
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(dark ? glassBase : cardColor);
                bg.setCornerRadius(cornerPx);
                bg.setStroke(Math.max(1, Math.round(density)), separatorColor);
                target.setBackground(bg);
                target.setElevation((dark ? 6f : 4f) * density);
            } else {
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(cardColor);
                bg.setCornerRadius(cornerPx);
                target.setBackground(bg);
                target.setElevation(0f);
            }
            return;
        }

        int base = s.surfaceColor != null ? s.surfaceColor : (isBar ? glassBase : cardColor);
        if (s.tint != null && s.tintAlpha > 0f) {
            float weight = clamp(s.tintAlpha * (dark ? 0.42f : 0.30f), 0f, 0.85f);
            base = blendArgb(base, s.tint, weight);
        }
        if (s.brightness != 0f) {
            float shift = clamp(s.brightness, -1f, 1f) * 0.22f;
            base = shift > 0f
                    ? blendArgb(base, Color.WHITE, shift)
                    : blendArgb(base, Color.BLACK, -shift);
        }
        if (s.surfaceColor == null) {
            int intensity = blurToIntensity(s.blur);
            float alphaFactor = isBar
                    ? (dark ? opacity(intensity, 0.82f, 0.52f, 0.96f)
                            : opacity(intensity, 0.88f, 0.60f, 0.98f))
                    : (dark ? opacity(intensity, 0.92f, 0.72f, 1.0f)
                            : opacity(intensity, 0.96f, 0.78f, 1.0f));
            base = withAlpha(base, alphaFactor);
        }

        int rimTop;
        if (s.highlight && s.highlightWidth > 0f) {
            rimTop = withAlpha(s.highlightColor != null ? s.highlightColor : edgeColor,
                    clamp(s.highlightAlpha, 0f, 1f));
        } else if (s.border) {
            rimTop = withAlpha(s.borderColor != null ? s.borderColor : edgeColor,
                    clamp(s.borderAlpha, 0f, 1f));
        } else {
            rimTop = Color.TRANSPARENT;
        }

        int rimBottom;
        if (s.border) {
            int fallbackBottom = dark ? 0x2EFFFFFF : 0x28000000;
            rimBottom = withAlpha(s.borderColor != null ? s.borderColor : fallbackBottom,
                    clamp(s.borderAlpha, 0f, 1f));
        } else if (s.highlight) {
            rimBottom = withAlpha(rimTop, 0.25f);
        } else {
            rimBottom = Color.TRANSPARENT;
        }

        int sheenTop = s.highlight
                ? withAlpha(s.highlightColor != null ? s.highlightColor : Color.WHITE,
                        s.highlightColor != null
                                ? clamp(s.highlightAlpha * 0.18f, 0f, 0.30f)
                                : clamp(s.highlightAlpha * (dark ? 0.14f : 0.35f), 0f, 0.45f))
                : Color.TRANSPARENT;

        int strokePx = 0;
        if (s.highlight && s.highlightWidth > 0f) {
            strokePx = Math.max(1, Math.round(s.highlightWidth * density));
        } else if (s.border && s.borderAlpha > 0f) {
            strokePx = Math.max(1, Math.round(density));
        }

        GradientDrawable rim = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[]{rimTop, rimBottom});
        rim.setCornerRadius(cornerPx);

        GradientDrawable fill = new GradientDrawable();
        fill.setColor(base);
        fill.setCornerRadius(Math.max(0f, cornerPx - strokePx));

        GradientDrawable sheen = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, new int[]{sheenTop, Color.TRANSPARENT});
        sheen.setCornerRadius(Math.max(0f, cornerPx - strokePx));

        LayerDrawable layered = new LayerDrawable(new GradientDrawable[]{rim, fill, sheen});
        layered.setLayerInset(1, strokePx, strokePx, strokePx, strokePx);
        layered.setLayerInset(2, strokePx, strokePx, strokePx, strokePx);
        target.setBackground(layered);

        if (s.shadow && s.shadowRadius > 0f && s.shadowAlpha > 0f) {
            float elev = clamp(s.shadowRadius * 0.45f * density, 0f, (isBar ? 16f : 12f) * density);
            int shadowBase = s.shadowColor != null ? s.shadowColor : 0xFF0B1220;
            int shadowColor = withAlpha(shadowBase,
                    clamp(s.shadowAlpha * (dark ? 0.6f : 1.0f), 0f, 0.6f));
            target.setElevation(elev);
            target.setOutlineAmbientShadowColor(shadowColor);
            target.setOutlineSpotShadowColor(shadowColor);
        } else {
            target.setElevation(0f);
        }
    }

    private static float cornerDp(int roundness) {
        int r = Math.max(0, Math.min(100, roundness));
        if (r < DEFAULT_CORNER) {
            return 8f + (26f - 8f) * (r / (float) DEFAULT_CORNER);
        }
        return 26f + (40f - 26f) * ((r - DEFAULT_CORNER) / 50f);
    }

    private static int blurToIntensity(float blur) {
        if (blur <= 14f) {
            return Math.round(clamp((blur - 5f) / 9f * 50f, 0f, 50f));
        }
        return Math.round(clamp(50f + (blur - 14f) / 16f * 50f, 50f, 100f));
    }

    private static float opacity(int value, float original, float clear, float opaque) {
        float delta = (value - 50) / 50f;
        return original + delta * (delta < 0f ? original - clear : opaque - original);
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static int withAlpha(int color, float factor) {
        int alpha = Math.round(clamp(Color.alpha(color) * factor, 0f, 255f));
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    private static int blendArgb(int c1, int c2, float ratio) {
        float inv = 1f - ratio;
        int a = Math.round(Color.alpha(c1) * inv + Color.alpha(c2) * ratio);
        int r = Math.round(Color.red(c1) * inv + Color.red(c2) * ratio);
        int g = Math.round(Color.green(c1) * inv + Color.green(c2) * ratio);
        int b = Math.round(Color.blue(c1) * inv + Color.blue(c2) * ratio);
        return Color.argb(a, r, g, b);
    }

    private static Style readStyle(Context context) {
        Style s = new Style();
        s.corner = Settings.Secure.getInt(
                context.getContentResolver(), CARD_CORNER_KEY, DEFAULT_CORNER);
        String json = Settings.Secure.getString(context.getContentResolver(), STYLE_KEY);
        if (json == null || json.isEmpty()) {
            int intensity = Settings.Secure.getInt(
                    context.getContentResolver(), INTENSITY_KEY, 50);
            s.blur = intensity < 50
                    ? 5f + 9f * intensity / 50f
                    : 14f + 16f * (intensity - 50) / 50f;
            return s;
        }
        try {
            JSONObject obj = new JSONObject(json);
    
            s.blur = (float) obj.optDouble("blur", s.blur);
            s.brightness = (float) obj.optDouble("brightness", s.brightness);
            s.tint = optColor(obj, "tint");
            s.tintAlpha = (float) obj.optDouble("tintAlpha", s.tintAlpha);
            s.surfaceColor = optColor(obj, "surfaceColor");
            s.highlight = obj.optBoolean("highlight", s.highlight);
            s.highlightWidth = (float) obj.optDouble("highlightWidth", s.highlightWidth);
            s.highlightAlpha = (float) obj.optDouble("highlightAlpha", s.highlightAlpha);
            s.highlightColor = optColor(obj, "highlightColor");
            s.border = obj.optBoolean("border", s.border);
            s.borderAlpha = (float) obj.optDouble("borderAlpha", s.borderAlpha);
            s.borderColor = optColor(obj, "borderColor");
            s.shadow = obj.optBoolean("shadow", s.shadow);
            s.shadowRadius = (float) obj.optDouble("shadowRadius", s.shadowRadius);
            s.shadowAlpha = (float) obj.optDouble("shadowAlpha", s.shadowAlpha);
            s.shadowColor = optColor(obj, "shadowColor");
        } catch (Exception ignored) {
        }
        return s;
    }

    private static Integer optColor(JSONObject obj, String key) {
        if (!obj.has(key) || obj.isNull(key)) {
            return null;
        }
        return obj.optInt(key);
    }

    private static final class Style {
        int corner = DEFAULT_CORNER;
        float blur = 14f;
        float brightness = 0f;
        Integer tint = null;
        float tintAlpha = 1f;
        Integer surfaceColor = null;
        boolean highlight = true;
        float highlightWidth = 1f;
        float highlightAlpha = 1f;
        Integer highlightColor = null;
        boolean border = true;
        float borderAlpha = 1f;
        Integer borderColor = null;
        boolean shadow = true;
        float shadowRadius = 14f;
        float shadowAlpha = 0.1f;
        Integer shadowColor = null;
    }
}
