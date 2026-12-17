/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.utils.render.color;

import org.jetbrains.annotations.Nullable;

import static meteordevelopment.meteorclient.MeteorClient.mc;

/**
 * Hex/clipboard helpers shared by the colour screen and the copy/paste buttons next to colour
 * settings. The canonical form is {@code #RRGGBBAA}.
 */
public final class ColorUtils {
    private ColorUtils() {
    }

    public static String toHex(Color color) {
        return String.format("#%02X%02X%02X%02X", color.r, color.g, color.b, color.a);
    }

    public static void copy(Color color) {
        mc.keyboardHandler.setClipboard(toHex(color));
    }

    /**
     * Reads a colour from the clipboard. Accepts {@code #RRGGBB}, {@code #RRGGBBAA}, the same
     * without the {@code #}, and the legacy {@code r,g,b[,a]} form.
     */
    public static @Nullable SettingColor paste() {
        return fromString(mc.keyboardHandler.getClipboard());
    }

    public static @Nullable SettingColor fromString(@Nullable String string) {
        if (string == null) return null;

        String trimmed = string.trim();
        if (trimmed.isEmpty()) return null;

        // Try RGBA first: "255,0,0,255" would otherwise be read as the hex digits "25500255".
        SettingColor color = fromRgba(trimmed);
        return color != null ? color : fromHex(trimmed);
    }

    public static @Nullable SettingColor fromRgba(String string) {
        String[] rgba = string.replaceAll("[^0-9,]", "").split(",");
        if (rgba.length < 3 || rgba.length > 4) return null;

        try {
            SettingColor color = new SettingColor(Integer.parseInt(rgba[0]), Integer.parseInt(rgba[1]), Integer.parseInt(rgba[2]));
            if (rgba.length == 4) color.a = Integer.parseInt(rgba[3]);

            color.validate();
            return color;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static @Nullable SettingColor fromHex(String string) {
        String hex = string.toLowerCase().replaceAll("[^0-9a-f]", "");
        if (hex.length() != 6 && hex.length() != 8) return null;

        try {
            SettingColor color = new SettingColor(
                Integer.parseInt(hex.substring(0, 2), 16),
                Integer.parseInt(hex.substring(2, 4), 16),
                Integer.parseInt(hex.substring(4, 6), 16)
            );
            if (hex.length() == 8) color.a = Integer.parseInt(hex.substring(6, 8), 16);

            color.validate();
            return color;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Copies the components into an existing colour instead of replacing it, so modules holding a
     * reference to the setting's object see the new value.
     */
    public static void apply(Color target, Color source) {
        target.r = source.r;
        target.g = source.g;
        target.b = source.b;
        target.a = source.a;
        target.validate();
    }
}
