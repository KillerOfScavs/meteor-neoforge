/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.pathing;

import baritone.api.BaritoneAPI;
import net.minecraft.client.Minecraft;

import java.nio.file.Files;
import java.nio.file.Path;

public class BaritoneUtils {
    /** Whether Baritone's public API ({@code baritone.api}) can be used. */
    public static boolean IS_AVAILABLE = false;
    /**
     * Whether Baritone is installed at all. Release builds of Baritone are run through ProGuard,
     * which renames most of the public API package, so {@link #IS_AVAILABLE} stays {@code false}
     * for them even though Baritone is present and its chat commands work.
     */
    public static boolean IS_PRESENT = false;
    /** Set while Meteor sends a Baritone command, so it is not treated as a normal chat message. */
    public static boolean sendingBaritoneCommand = false;

    private static String cachedPrefix;

    private BaritoneUtils() {
    }

    public static String getPrefix() {
        if (cachedPrefix != null) return cachedPrefix;

        if (IS_AVAILABLE) {
            try {
                return cachedPrefix = BaritoneAPI.getSettings().prefix.value;
            } catch (Throwable ignored) {
                // The API class exists but failed to initialise - fall back to the config file.
            }
        }

        return cachedPrefix = readPrefixFromConfig();
    }

    /**
     * @return whether the Baritone mod is installed, whether or not its API is usable.
     */
    public static boolean isPresent() {
        if (IS_PRESENT) return true;

        try {
            if (net.neoforged.fml.ModList.get().isLoaded("baritone") || net.neoforged.fml.ModList.get().isLoaded("baritoe")) {
                return true;
            }
        } catch (Throwable ignored) {
            // ModList is not available yet.
        }

        return exists("baritone.BaritoneProvider");
    }

    private static String readPrefixFromConfig() {
        try {
            Path path = Minecraft.getInstance().gameDirectory.toPath().resolve("baritone").resolve("settings.txt");
            if (Files.isRegularFile(path)) {
                for (String line : Files.readAllLines(path)) {
                    String trimmed = line.trim();
                    if (trimmed.startsWith("prefix ")) {
                        String prefix = trimmed.substring("prefix ".length()).trim();
                        if (!prefix.isEmpty()) return prefix;
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        return "#";
    }

    private static boolean exists(String name) {
        try {
            Class.forName(name, false, BaritoneUtils.class.getClassLoader());
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
