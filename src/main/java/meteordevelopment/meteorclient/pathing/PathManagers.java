/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.pathing;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.utils.PreInit;

import java.lang.reflect.InvocationTargetException;

public class PathManagers {
    private static IPathManager INSTANCE = new NopPathManager();

    public static IPathManager get() {
        return INSTANCE;
    }

    @PreInit
    public static void init() {
        if (exists("meteordevelopment.voyager.PathManager")) {
            try {
                INSTANCE = (IPathManager) Class.forName("meteordevelopment.voyager.PathManager").getConstructor().newInstance();
            } catch (InstantiationException | IllegalAccessException | InvocationTargetException |
                     NoSuchMethodException | ClassNotFoundException e) {
                throw new RuntimeException(e);
            }
        }

        if (exists("baritone.api.BaritoneAPI")) {
            BaritoneUtils.IS_AVAILABLE = true;
            BaritoneUtils.IS_PRESENT = true;

            if (INSTANCE instanceof NopPathManager)
                INSTANCE = new BaritonePathManager();
        } else if (BaritoneUtils.isPresent()) {
            // Release builds of Baritone are obfuscated and no longer expose baritone.api.BaritoneAPI,
            // but their chat commands still work. Control Baritone through those instead of leaving
            // every module (KillAura's pause-baritone in particular) pointing at a no-op manager.
            BaritoneUtils.IS_PRESENT = true;

            if (INSTANCE instanceof NopPathManager)
                INSTANCE = new CommandBaritonePathManager();
        }

        MeteorClient.LOG.info("Path Manager: {}", INSTANCE.getName());
    }

    private static boolean exists(String name) {
        try {
            Class.forName(name);
            return true;
        } catch (Throwable ignored) {
            // Also catches NoClassDefFoundError and ExceptionInInitializerError so an obfuscated or
            // broken optional dependency cannot take the client down during init.
            return false;
        }
    }
}
