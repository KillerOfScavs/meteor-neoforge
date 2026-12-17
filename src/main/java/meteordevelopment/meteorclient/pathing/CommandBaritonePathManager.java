/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.pathing;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.Settings;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

import java.util.function.Predicate;

/**
 * Controls Baritone through its chat commands.
 *
 * <p>Release builds of Baritone are run through ProGuard, which renames most of the public API
 * ({@code baritone.api.BaritoneAPI} does not even exist), so {@link BaritonePathManager} cannot be
 * used. Baritone's command manager is stable across those builds, and sending a command through
 * {@code ClientPacketListener#sendChat} makes Baritone handle it locally, exactly as if it had been
 * typed into the chat screen.
 */
public class CommandBaritonePathManager implements IPathManager {
    private static final Minecraft mc = Minecraft.getInstance();

    private final CommandBaritoneSettings settings = new CommandBaritoneSettings();
    private boolean paused;
    private boolean warnedAboutFollow;

    public CommandBaritonePathManager() {
        MeteorClient.EVENT_BUS.subscribe(this);
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        paused = false;
    }

    @Override
    public String getName() {
        return "Baritone (commands)";
    }

    @Override
    public boolean isPathing() {
        // The obfuscated build exposes no way to query this. Reporting true makes callers that
        // optionally pause Baritone (KillAura, AutoEat, AutoGap) actually send the pause command;
        // Baritone ignores it when it is not doing anything.
        return true;
    }

    @Override
    public void pause() {
        if (paused) return;
        paused = true;
        send("pause");
    }

    @Override
    public void resume() {
        if (!paused) return;
        paused = false;
        send("resume");
    }

    @Override
    public void stop() {
        paused = false;
        send("stop");
    }

    @Override
    public void moveTo(BlockPos pos, boolean ignoreY) {
        if (ignoreY) send("goto " + pos.getX() + " " + pos.getZ());
        else send("goto " + pos.getX() + " " + pos.getY() + " " + pos.getZ());
    }

    @Override
    public void moveInDirection(float yaw) {
        if (mc.player == null) return;

        Vec3 pos = mc.player.position();
        float theta = (float) Math.toRadians(yaw);

        int x = (int) Math.floor(pos.x - Mth.sin(theta) * 100);
        int z = (int) Math.floor(pos.z + Mth.cos(theta) * 100);

        send("goto " + x + " " + z);
    }

    @Override
    public void mine(Block... blocks) {
        if (blocks.length == 0) return;

        StringBuilder command = new StringBuilder("mine");
        for (Block block : blocks) command.append(' ').append(BuiltInRegistries.BLOCK.getKey(block));

        send(command.toString());
    }

    @Override
    public void follow(Predicate<Entity> entity) {
        if (warnedAboutFollow) return;
        warnedAboutFollow = true;
        MeteorClient.LOG.warn("Baritone without its API cannot follow entities; use the 'follow' command manually.");
    }

    @Override
    public float getTargetYaw() {
        return 0;
    }

    @Override
    public float getTargetPitch() {
        return 0;
    }

    @Override
    public ISettings getSettings() {
        return settings;
    }

    private static void send(String command) {
        if (mc.player == null || mc.getConnection() == null) return;

        BaritoneUtils.sendingBaritoneCommand = true;
        try {
            mc.getConnection().sendChat(BaritoneUtils.getPrefix() + command);
        } finally {
            BaritoneUtils.sendingBaritoneCommand = false;
        }
    }

    private static class CommandBaritoneSettings implements ISettings {
        private final Settings settings = new Settings();

        private final Setting<Boolean> walkOnWater = bool("assumeWalkOnWater", false);
        private final Setting<Boolean> walkOnLava = bool("assumeWalkOnLava", false);
        private final Setting<Boolean> step = bool("assumeStep", false);
        private final Setting<Boolean> noFall = new BoolSetting.Builder()
            .name("maxFallHeightNoWater")
            .description("Whether Baritone may fall without placing a water bucket.")
            .defaultValue(false)
            .onChanged(value -> send("set maxFallHeightNoWater " + (value ? 159159 : 3)))
            .build();

        private Setting<Boolean> bool(String name, boolean defaultValue) {
            return new BoolSetting.Builder()
                .name(name)
                .defaultValue(defaultValue)
                .onChanged(value -> send("set " + name + " " + value))
                .build();
        }

        @Override
        public Settings get() {
            return settings;
        }

        @Override
        public Setting<Boolean> getWalkOnWater() {
            return walkOnWater;
        }

        @Override
        public Setting<Boolean> getWalkOnLava() {
            return walkOnLava;
        }

        @Override
        public Setting<Boolean> getStep() {
            return step;
        }

        @Override
        public Setting<Boolean> getNoFall() {
            return noFall;
        }

        @Override
        public void save() {
            // Baritone saves its own settings file.
        }
    }
}
