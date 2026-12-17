/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.utils.misc;

import java.lang.reflect.Method;

/**
 * Reflective bridge to Iris' public API.
 *
 * <p>Iris is an optional dependency and cannot be referenced directly, so the API is looked up by
 * name. Every check silently returns {@code false} when Iris is not installed or when the API
 * revision in use does not expose the queried method.
 */
public final class IrisCompat {
    private static boolean initialized;
    private static Object api;
    private static Method isShaderPackInUse;
    private static Method isRenderingShadowPass;
    private static Method unlockDepthColor;

    private IrisCompat() {
    }

    private static void init() {
        if (initialized) return;
        initialized = true;

        try {
            Class<?> cls = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            api = cls.getMethod("getInstance").invoke(null);
            isShaderPackInUse = cls.getMethod("isShaderPackInUse");

            try {
                isRenderingShadowPass = cls.getMethod("isRenderingShadowPass");
            } catch (NoSuchMethodException ignored) {
                // Older Iris versions do not expose the shadow pass state.
            }
        } catch (Throwable ignored) {
            api = null;
        }

        // DepthColorStorage is Iris' internal "an unknown shader is being drawn" lock. While it is
        // active every attempt to change the colour/depth write masks is discarded, so a mod that
        // draws with its own GL program (Meteor does) ends up writing nothing at all.
        try {
            Class<?> storage = Class.forName("net.irisshaders.iris.gl.blending.DepthColorStorage");
            unlockDepthColor = storage.getMethod("unlockDepthColor");
        } catch (Throwable ignored) {
            unlockDepthColor = null;
        }
    }

    /**
     * Releases Iris' colour/depth write lock, if it happens to be held.
     *
     * <p>Iris locks the write masks while an "unknown" (non-Iris) shader is active and relies on
     * that shader being cleared again to release it. Any code that draws with its own GL program
     * (bypassing Minecraft's {@code ShaderInstance} lifecycle) can therefore run while all colour
     * writes are disabled, which makes the geometry completely invisible. Calling this before such
     * a draw restores the masks Iris saved when it took the lock. It is a no-op when the lock is
     * not held or when Iris is not installed.
     */
    public static void unlockDepthColor() {
        init();
        if (unlockDepthColor == null) return;

        try {
            unlockDepthColor.invoke(null);
        } catch (Throwable ignored) {
            // Nothing sensible to do – the caller falls back to forcing the masks through raw GL.
        }
    }

    /**
     * @return whether a shader pack is currently active.
     */
    public static boolean isShaderPackInUse() {
        init();
        if (api == null || isShaderPackInUse == null) return false;

        try {
            return (Boolean) isShaderPackInUse.invoke(api);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * @return whether Iris is currently rendering the shadow map. Rendering into the world during
     * this pass writes into the shadow framebuffer, which produces broken shadows and stray geometry.
     */
    public static boolean isRenderingShadowPass() {
        init();
        if (api == null || isRenderingShadowPass == null) return false;

        try {
            return (Boolean) isRenderingShadowPass.invoke(api);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
