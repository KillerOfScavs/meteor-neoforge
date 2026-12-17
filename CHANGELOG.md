# Changelog

## 0.5.8-neoforge — NeoForge 21.1.267 / Minecraft 1.21.1

Unofficial NeoForge port of Meteor Client `0.5.8`. This file lists the problems found and
fixed while porting the client, in the order they were found. The detailed log with
diagnostics is in [PORTING_NOTES.md](PORTING_NOTES.md).

### Port and build

- Sources migrated from Yarn to the official Mojang mappings (Loom `migrateMappings`), then
  moved into a NeoForge project (`net.neoforged.moddev`, NeoForge `21.1.267`, Java 21).
- NeoForge entry point (`@Mod`), mod id `meteorclient` (a dash is not allowed); the resource
  namespace and the config folder stay `meteor-client`.
- `neoforge.mods.toml`, mixin configs, and a 127-entry access transformer generated from the
  Fabric access widener.
- Fabric-only compat mixins (original Sodium, Lithium, Indigo, ViaFabricPlus) removed;
  Sodium 0.8 support was reimplemented separately (see below).
- The two Fabric ASM transformers were replaced with regular mixins:
  `GameRendererTransformer` → `GameRendererMixin` (Zoom FOV),
  `PacketInflaterTransformer` → `CompressionDecoderMixin` (AntiPacketKick).
- Baritone integration compiles against the official
  `baritone-unoptimized-neoforge-1.11.3.jar`: `compileOnly`, downloaded and SHA-256 pinned
  at build time, never bundled into the mod jar.

### Startup and world-join crashes

- **No `@PreInit`/`@PostInit` ran at all** (`PostProcessShaders.CHAMS is null`): `ReflectInit`
  used `org.reflections`, which cannot open ModLauncher's `union:` URLs, so the scan found
  zero classes. Rewritten without Reflections: classpath and `ModList` scanning,
  `Class.forName(..., false, loader)` + `getDeclaredMethods()`.
- **Init order**: `MeteorClient.init()` was called from `RegisterClientReloadListenersEvent`,
  which fires inside the `Minecraft` constructor, before resources and fonts are loaded.
  Moved to the first `ClientTickEvent.Post`, like the Fabric build.
- **Block model crash** (`ThreadLocal.get() is null` in `BlockModelRendererMixin`): NeoForge
  added wider `tesselateWithAO`/`tesselateWithoutAO` overloads, and the narrower ones are
  now one-line delegates, so the injection never ran and the alpha array stayed `null`.
  Moved to the 12-argument overloads and made the alpha lookup null-safe.
- **`@WrapOperation` crash on world join**: MixinExtras requires `Operation` to be the *last*
  parameter; the `SectionCompilerMixin` signature was fixed (the offline validator now
  checks this too).
- **Tooltip components**: `GuiGraphics.renderTooltip` no longer adds the data itself; the
  code moved to `ClientHooks.gatherTooltipComponents`. `DrawContextMixin` was removed and a
  `RegisterClientTooltipComponentFactoriesEvent` listener added instead.

### Mixins that silently did nothing

NeoForge adds wider overloads whose narrow versions only delegate, so hooks on the narrow
version never fire. Moved to the versions that are actually called:

- `BlockRenderManagerMixin` → 6-argument `renderBreakingTexture`
  (`NoRender.noBlockBreakOverlay`, `BreakIndicators`);
- `ArmorFeatureRendererMixin` → 12-argument `renderArmorPiece` (`NoRender.noArmor`);
- `InGameHudMixin` → `renderSelectedItemName(GuiGraphics, int)` (`NoRender.noHeldItemName`);
- `GameRendererMixin.onRenderWorld`: the `tickDelta` local no longer exists (partial tick
  comes from `DeltaTracker`); switched to `getGameTimeDeltaPartialTick(true)` and
  MixinExtras `@Local`;
- `MinecraftClientMixin.onDoItemUseHand`: `LocalCapture.CAPTURE_FAILHARD` expected five
  locals that are not in the LVT of `startUseItem`; switched to `@Local ItemStack`.

### Modules

- **Zoom** did nothing: the FOV event was created but never posted to the event bus. Fixed,
  and the FOV hook now matches the old transformer (the hand is not scaled).
- **Xray** did nothing: NeoForge selects chunk layers through
  `BakedModel.getRenderTypes(...)` inside `SectionCompiler`, not through
  `ItemBlockRenderTypes`, so the old `RenderLayersMixin` was never consulted. Added
  `SectionCompilerMixin` (0 < alpha < 255 → translucent layer, alpha 0 → skip tessellation)
  and a `renderLiquid` hook so water and lava disappear as well.
- **Auras "not working"**: NeoForge sends only `ClientboundCustomSetTimePayload` (the vanilla
  time packet is skipped when the client advertises the channel), so `TickRate` never
  updated, `getTickRate()` returned `NaN`, and `pause-on-lag` blocked every tick of
  `KillAura`, `CrystalAura` and `HighwayBuilder`. Added `utils/network/TimePackets`;
  `getTickRate()` falls back to 20 when there are no measurements.
- **Bed Aura** placed beds but never detonated them: it used the off-hand, and since 1.21 a
  bed only explodes when used with the main hand (`BedBlock.useWithoutItem`). Switched to
  `MAIN_HAND`.
- **GUI toggles** now print "Toggled … on/off". Upstream only prints for keybinds and
  `/toggle`, which made the `Chat Feedback` setting look broken.
- **Block ESP colour settings** did not stick: the block table held a stale copy of the block
  data, and the colour editor could write the default config back over the saved one. The table
  now re-reads the live setting when a block is clicked and refreshes after the editor closes,
  and the editor only writes a value when it actually changed.
- **Freecam** did not rotate the camera and WASD moved in the wrong direction: NeoForge calls
  the three-argument `Camera.setRotation(FFF)` in `Camera.setup`, so the old hook on
  `setRotation(FF)` never ran. The rotation is now applied in `Camera.setup` TAIL.
- **Colour picker** now has a `Hex` field that shows the current colour as `#RRGGBBAA` and
  accepts typed or pasted hex (`#RRGGBB`, `#RRGGBBAA`, or without the `#`). It stays in sync
  while dragging the HSV quad and the RGB(A) fields, so colours can be copied between settings
  by pasting the same value.
- **Copy/Paste buttons** next to every colour setting's edit button (and every entry of a colour
  list). `Copy` puts the colour on the clipboard as `#RRGGBBAA`; `Paste` accepts that form,
  `#RRGGBB`, without the `#`, or the legacy `r,g,b[,a]` form and updates the setting in place.

### Sodium 0.8 and Iris 1.8

- **Xray with Sodium**: Sodium builds chunk meshes from its own `LevelSlice` snapshot, so
  none of the vanilla rendering hooks run. Added `meteor-client-sodium.mixins.json` with a
  string-targeted `SodiumLevelSliceMixin` (`getBlockState` → air for hidden blocks,
  `getBrightness` → 15). `SodiumMixinPlugin` never loads Sodium classes (doing so caused
  `MixinTargetAlreadyLoadedException`), and the config is `required: false`.
- **Chams/ESP with Iris**: the passes are skipped during Iris' shadow pass, so the shadow
  map is not polluted.
- **Chams/ESP ghost entities with Iris**: `OutlineBufferSource` writes a normal copy of every
  entity next to the outline copy. That copy went into the shared buffer source captured at
  init; under Iris the getter is swapped for its own deferred source, so the captured buffer
  was never flushed after the entity pass and was drained later by the first-person hand —
  drawing textured entity ghosts at the hand's transform. The delegate is now a
  `DiscardingBufferSource` that drops the unused copy.
- **Chams/ESP invisible with a shader pack**: Iris renders the level into its own targets and
  only writes the final image into the main render target at the end of
  `LevelRenderer.renderLevel` (`finalizeLevelRendering()`), so the fullscreen quad drawn
  during the level was overwritten by its final pass. The pass is now split:
  `captureSilhouette()` during the level, `drawEffect()` right after the level has been
  composited (before the first-person hand and the HUD). The framebuffer and viewport that
  were bound during the capture are restored so the rest of the level render keeps going
  into Iris' target.
- **Block ESP invisible with a shader pack**: the 3D pass took its projection from
  `RenderSystem`, but Iris' shadow pass and the F3 profile pie (`Minecraft#renderFpsMeter`) both
  overwrite that matrix and do not always restore the level projection. Meteor's shader then
  projected every block outline with an ortho matrix, collapsing it off-screen. `GameRendererMixin`
  now uses the projection that `GameRenderer#renderLevel` was called with, restores the previous
  one afterwards, and uses Meteor's own pose stack for the 3D pass (Iris moves bobbing/the hurt
  tilt into the model view matrix and replaces vanilla's pose stack with an identity one). This
  also fixes Meteor nametags, which read the same clobbered projection. In addition, `Mesh`
  releases Iris' colour/depth write lock, saves and restores the colour/depth write masks,
  re-asserts depth, blend, cull and the colour mask through raw GL (so a stale state cache cannot
  hide the geometry) and the 3D pass explicitly binds the render target the frame is presented
  from. The block shape lookup also uses a render-thread-only position now; the search worker
  could previously move the shared one mid-frame.
- **KillAura could not pause Baritone**: the NeoForge release build of Baritone is run through
  ProGuard and does not contain `baritone.api.BaritoneAPI`, so Meteor logged `Path Manager: none`
  and every `pause()`/`resume()` was a no-op. Baritone is now detected by mod id
  (`baritone`/`baritoe`) or by `baritone.BaritoneProvider`, and a `CommandBaritonePathManager`
  drives it through its own `pause`/`resume`/`stop`/`goto`/`mine` chat commands. KillAura also
  resumes Baritone when it is disabled or otherwise stops attacking (lag, using an item, no
  targets), not only when the target list becomes empty.
- **Baritone API builds**: with a non-obfuscated Baritone (`baritone-unoptimized`/`baritone-api`)
  the existing `BaritonePathManager` is used. Its old target-rotation lookup reflected into the
  now-private `LookBehavior.rotation` fields and crashed the client on startup; it now uses
  `IPlayerContext#playerRotations()`. `BaritoneMixinPlugin` also no longer calls `Class.forName`
  on `ComeCommand` (that loaded the mixin target too early and crashed with
  `MixinTargetAlreadyLoadedException`); it uses class resources instead, and skips the
  `ComeCommand` hook when Sinytra Connector is installed because Connector eagerly loads that
  class before mixins are prepared.

### Known limitations

- Addons are not supported: Fabric's `meteor` entrypoint mechanism does not exist on
  NeoForge.
- Baritone is optional and not bundled; Baritone-dependent features need it installed.
- With Sodium, Xray removes hidden blocks instead of drawing them with the configured
  opacity.
- `Fullbright`'s `Luminance` mode only affects vanilla chunk meshes; use `Gamma` with Sodium.
- Most modules were not individually tested.
