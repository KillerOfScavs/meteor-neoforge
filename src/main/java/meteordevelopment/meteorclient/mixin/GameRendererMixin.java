/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.render.GetFovEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.render.RenderAfterWorldEvent;
import meteordevelopment.meteorclient.mixininterface.IVec3d;
import meteordevelopment.meteorclient.renderer.Renderer3D;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.player.LiquidInteract;
import meteordevelopment.meteorclient.systems.modules.player.NoMiningTrace;
import meteordevelopment.meteorclient.systems.modules.render.Freecam;
import meteordevelopment.meteorclient.systems.modules.render.NoRender;
import meteordevelopment.meteorclient.systems.modules.render.Zoom;
import meteordevelopment.meteorclient.systems.modules.world.HighwayBuilder;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.misc.IrisCompat;
import meteordevelopment.meteorclient.utils.render.NametagUtils;
import meteordevelopment.meteorclient.utils.render.RenderUtils;
import meteordevelopment.meteorclient.utils.render.postprocess.PostProcessShaders;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {

    @Shadow
    @Final
    Minecraft minecraft;

    @Shadow
    public abstract void pick(float tickDelta);

    @Shadow
    public abstract void resetData();

    @Shadow
    @Final
    private Camera mainCamera;

    @Shadow
    private boolean panoramicMode;

    @Shadow
    protected abstract void bobView(PoseStack matrices, float tickDelta);

    @Shadow
    protected abstract void bobHurt(PoseStack matrices, float tickDelta);

    @Unique
    private Renderer3D renderer;

    @Unique
    private final PoseStack matrices = new PoseStack();

    @Inject(method = "renderLevel", at = @At(value = "INVOKE_STRING", target = "Lnet/minecraft/util/profiling/ProfilerFiller;popPush(Ljava/lang/String;)V", args = { "ldc=hand" }))
    private void onRenderWorld(DeltaTracker tickCounter, CallbackInfo ci, @Local(ordinal = 0) Matrix4f projection, @Local(ordinal = 1) Matrix4f view) {
        if (!Utils.canUpdate())
            return;
        minecraft.getProfiler().push(MeteorClient.MOD_ID + "_render");
        // Create renderer
        if (renderer == null)
            renderer = new Renderer3D();
        // RenderSystem's projection is not reliable here: Iris' shadow pass and the F3 profile pie
        // (Minecraft#renderFpsMeter) both overwrite it and do not always restore the level
        // projection, which made the 3D pass render with an ortho matrix and disappear. Use the
        // projection this particular renderLevel call was given instead, and put the old one back
        // when done so the rest of the frame is unaffected.
        Matrix4f previousProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        RenderSystem.setProjectionMatrix(new Matrix4f(projection), VertexSorting.DISTANCE_TO_ORIGIN);
        try {
            // Call utility classes
            RenderUtils.updateScreenCenter();
            NametagUtils.onRender(view);
            // Update model view matrix
            //
            // Iris moves view bobbing and the hurt tilt from the projection matrix into the model view
            // matrix, and replaces the pose stack vanilla passes around with an identity one. The 3D
            // pass therefore has to use Meteor's own pose stack (which contains the bobbing transform)
            // instead of vanilla's, otherwise the model view ends up conjugated by it.
            RenderSystem.getModelViewStack().pushMatrix().mul(view);
            matrices.pushPose();
            bobHurt(matrices, mainCamera.getPartialTickTime());
            if (minecraft.options.bobView().get())
                bobView(matrices, mainCamera.getPartialTickTime());
            RenderSystem.getModelViewStack().mul(new Matrix4f(matrices.last().pose()).invert());
            RenderSystem.applyModelViewMatrix();
            Render3DEvent event = Render3DEvent.get(matrices, renderer, tickCounter.getGameTimeDeltaPartialTick(true), mainCamera.getPosition().x, mainCamera.getPosition().y, mainCamera.getPosition().z);
            // Render
            // A shader pack may still be drawing into one of its own targets; make sure the 3D pass
            // ends up in the target the frame is finally presented from.
            if (IrisCompat.isShaderPackInUse()) minecraft.getMainRenderTarget().bindWrite(true);
            renderer.begin();
            MeteorClient.EVENT_BUS.post(event);
            renderer.render(matrices);
            matrices.popPose();
            // Revert model view matrix
            RenderSystem.getModelViewStack().popMatrix();
            RenderSystem.applyModelViewMatrix();
        } finally {
            RenderSystem.setProjectionMatrix(previousProjection, VertexSorting.DISTANCE_TO_ORIGIN);
        }
        minecraft.getProfiler().pop();
    }

    /**
     * Draws the Chams/ESP screen-space passes right after the level has been rendered.
     *
     * <p>They cannot be drawn from inside the level render: Iris composites the level into the main
     * target at the end of {@code LevelRenderer#renderLevel}, so anything drawn before that is
     * discarded by its final pass. This point is after the composite but still before the first
     * person hand and the HUD.
     */
    @Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V", shift = At.Shift.AFTER))
    private void onRenderLevelEnd(CallbackInfo info) {
        PostProcessShaders.drawEffects();
    }

    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void onRenderWorldTail(CallbackInfo info) {
        MeteorClient.EVENT_BUS.post(RenderAfterWorldEvent.get());
    }

    @ModifyReturnValue(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;", at = @At("RETURN"))
    private HitResult onUpdateTargetedEntity(HitResult original, @Local HitResult hitResult) {
        if (Modules.get().get(NoMiningTrace.class).canWork(original instanceof EntityHitResult ehr ? ehr.getEntity() : null) && hitResult.getType() == HitResult.Type.BLOCK) {
            return hitResult;
        }
        return original;
    }

    @Redirect(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;pick(DFZ)Lnet/minecraft/world/phys/HitResult;"))
    private HitResult updateTargetedEntityEntityRayTraceProxy(Entity entity, double maxDistance, float tickDelta, boolean includeFluids) {
        if (Modules.get().isActive(LiquidInteract.class)) {
            HitResult result = entity.pick(maxDistance, tickDelta, includeFluids);
            if (result.getType() != HitResult.Type.MISS)
                return result;
            return entity.pick(maxDistance, tickDelta, true);
        }
        return entity.pick(maxDistance, tickDelta, includeFluids);
    }

    @Inject(method = "displayItemActivation", at = @At("HEAD"), cancellable = true)
    private void onShowFloatingItem(ItemStack floatingItem, CallbackInfo info) {
        if (floatingItem.getItem() == Items.TOTEM_OF_UNDYING && Modules.get().get(NoRender.class).noTotemAnimation()) {
            info.cancel();
        }
    }

    @ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;lerp(FFF)F"))
    private float applyCameraTransformationsMathHelperLerpProxy(float original) {
        return Modules.get().get(NoRender.class).noNausea() ? 0 : original;
    }

    @Inject(method = "renderConfusionOverlay", at = @At("HEAD"), cancellable = true)
    private void onRenderNausea(GuiGraphics context, float distortionStrength, CallbackInfo ci) {
        if (Modules.get().get(NoRender.class).noNausea())
            ci.cancel();
    }

    /**
     * Replaces Meteor's GameRendererTransformer ASM transformer, which replaced the FOV values
     * computed by {@code GameRenderer.getFov} with the result of {@link GetFovEvent} so that the
     * Zoom module can scale the field of view. The hand rendering call ({@code useFovSetting == false})
     * was intentionally left alone by the original transformer and is left alone here as well.
     */
    @ModifyReturnValue(method = "getFov", at = @At("RETURN"))
    private double meteor$modifyFov(double original, Camera camera, float partialTick, boolean useFovSetting) {
        if (!useFovSetting) return original;
        return MeteorClient.EVENT_BUS.post(GetFovEvent.get(original)).fov;
    }

    // Freecam
    @Unique
    private boolean freecamSet = false;

    @Inject(method = "pick(F)V", at = @At("HEAD"), cancellable = true)
    private void updateTargetedEntityInvoke(float tickDelta, CallbackInfo info) {
        Freecam freecam = Modules.get().get(Freecam.class);
        boolean highwayBuilder = Modules.get().isActive(HighwayBuilder.class);
        if ((freecam.isActive() || highwayBuilder) && minecraft.getCameraEntity() != null && !freecamSet) {
            info.cancel();
            Entity cameraE = minecraft.getCameraEntity();
            double x = cameraE.getX();
            double y = cameraE.getY();
            double z = cameraE.getZ();
            double prevX = cameraE.xo;
            double prevY = cameraE.yo;
            double prevZ = cameraE.zo;
            float yaw = cameraE.getYRot();
            float pitch = cameraE.getXRot();
            float prevYaw = cameraE.yRotO;
            float prevPitch = cameraE.xRotO;
            if (highwayBuilder) {
                cameraE.setYRot(mainCamera.getYRot());
                cameraE.setXRot(mainCamera.getXRot());
            } else {
                ((IVec3d) cameraE.position()).set(freecam.pos.x, freecam.pos.y - cameraE.getEyeHeight(cameraE.getPose()), freecam.pos.z);
                cameraE.xo = freecam.prevPos.x;
                cameraE.yo = freecam.prevPos.y - cameraE.getEyeHeight(cameraE.getPose());
                cameraE.zo = freecam.prevPos.z;
                cameraE.setYRot(freecam.yaw);
                cameraE.setXRot(freecam.pitch);
                cameraE.yRotO = freecam.prevYaw;
                cameraE.xRotO = freecam.prevPitch;
            }
            freecamSet = true;
            pick(tickDelta);
            freecamSet = false;
            ((IVec3d) cameraE.position()).set(x, y, z);
            cameraE.xo = prevX;
            cameraE.yo = prevY;
            cameraE.zo = prevZ;
            cameraE.setYRot(yaw);
            cameraE.setXRot(pitch);
            cameraE.yRotO = prevYaw;
            cameraE.xRotO = prevPitch;
        }
    }

    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void renderHand(Camera camera, float tickDelta, Matrix4f matrix4f, CallbackInfo ci) {
        if (!Modules.get().get(Freecam.class).renderHands() || !Modules.get().get(Zoom.class).renderHands())
            ci.cancel();
    }
}
