/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.mixin;

import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.fml.loading.moddiscovery.ModInfo;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Applies Baritone integration mixins only when Baritone is present at runtime.
 * Baritone is an optional dependency and is not shipped with the mod.
 *
 * <p>Detection must not load any Baritone class: mixin configs are prepared before the target
 * class is transformed, and loading it here makes Mixin fail with
 * {@code MixinTargetAlreadyLoadedException}. Mod ids and class resources are both side effect free.
 */
public class BaritoneMixinPlugin implements IMixinConfigPlugin {
    private static final String BARITONE_API_RESOURCE = "baritone/api/BaritoneAPI.class";
    private static final String COME_COMMAND_RESOURCE = "baritone/command/defaults/ComeCommand.class";

    private boolean baritonePresent;
    private boolean comeCommandPresent;

    @Override
    public void onLoad(String mixinPackage) {
        baritonePresent = hasResource(BARITONE_API_RESOURCE) || isModLoaded("baritone") || isModLoaded("baritoe");

        // Obfuscated builds rename every internal class, so there is no ComeCommand to hook into.
        // Sinytra Connector eagerly loads classes referenced by Fabric mods before mixins are
        // prepared, which trips Mixin's "target was loaded too early" check for this target, so
        // the hook is skipped there as well.
        comeCommandPresent = baritonePresent && hasResource(COME_COMMAND_RESOURCE) && !isConnectorLoaded();
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (!baritonePresent) return false;
        if (mixinClassName.endsWith("ComeCommandMixin")) return comeCommandPresent;

        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    private static boolean isConnectorLoaded() {
        return isModLoaded("connector") || hasResource("org/sinytra/connector/service/ConnectorLoaderService.class");
    }

    private static boolean hasResource(String path) {
        ClassLoader loader = BaritoneMixinPlugin.class.getClassLoader();
        return loader != null && loader.getResource(path) != null;
    }

    private static boolean isModLoaded(String id) {
        try {
            LoadingModList modList = FMLLoader.getLoadingModList();
            if (modList != null) {
                List<ModInfo> mods = modList.getMods();
                if (mods != null) {
                    for (ModInfo mod : mods) {
                        if (id.equals(mod.getModId())) return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        return false;
    }
}
