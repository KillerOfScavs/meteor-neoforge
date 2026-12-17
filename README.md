English

# Meteor Client — unofficial NeoForge port (Minecraft 1.21.1)

This is a fork of an unofficial port of [Meteor Client](https://github.com/MeteorDevelopment/meteor-client)
(version `0.5.8`) from Fabric to **NeoForge**. All credit for the client, its modules and its
design goes to **Meteor Development** and the Meteor Client contributors. This repository only
contains the loader/API migration work.

- Minecraft: **1.21.1**
- Loader: **NeoForge 21.1.x** (built and tested against `21.1.267`)
- Java: **21**
- Mod id: `meteorclient`, version `0.5.8`
- License: **GPL-3.0** (see [LICENSE](LICENSE)) — same as upstream

## Status

Changes relative to z1vard/meteor-neoforge:
- fixed block esp not rendering with iris shaders
- fixed the color settings for block esp not saving or applying correctly
- added copy & paste buttons for the block esp color settings

What is in the port:

- All **194 modules** of 0.5.8, **38 commands**, the GUI, HUD, configs, friends, waypoints,
  macros and profiles.
- **183 mixins** and an access transformer, ported to 1.21.1 / NeoForge mappings.
- The two Fabric ASM transformers were replaced with regular mixins
  (`GameRendererMixin` for FOV/Zoom, `CompressionDecoderMixin` for AntiPacketKick).

A list of the runtime bugs found and fixed during the port is in [CHANGELOG.md](CHANGELOG.md).

Verified in game (manually, by launching the built jar):

- client startup, world join, config loading/saving, GUI and HUD rendering;
- **Zoom**, **Xray** (blocks and fluids, with and without Sodium), **KillAura**,
  **CrystalAura**, **Bed Aura** (placing and detonating beds), chat feedback when
  toggling modules;
- **Tracers**, **Chams** and **ESP**, both without and with Sodium + Iris and an
  active shader pack.

Not verified / not working:

- **Addons are not supported.** Fabric's `meteor` entrypoint mechanism does not exist on
  NeoForge, so only the built-in Meteor addon is registered. Third-party addons built for
  Fabric will not load, and the addon credits/update check is effectively inactive because
  the built-in addon has no repository or commit attached.
- **Baritone is optional and not bundled.** If `baritone.api.BaritoneAPI` is present at
  runtime, the Baritone path manager is enabled automatically; otherwise the client uses a
  no-op path manager (`Path Manager: none` in the log). Baritone-dependent features
  (`Excavator`, `Infinity Miner`, Baritone-based `Locate`, pathing modules) only work with
  Baritone installed.
- **Sodium and Iris are supported; other Fabric-only compat mods are not.**
  Sodium replaces the vanilla chunk meshing pipeline, so Xray is implemented with
  string-targeted mixins (`meteor-client-sodium.mixins.json`) that are only applied when
  Sodium is loaded. With Sodium installed, hidden blocks are removed from the mesh instead
  of being drawn with the configured opacity, so the `opacity` setting has no effect and a
  warning is shown in the Xray settings. Meteor's post-process shaders (Chams, ESP outline,
  storage outline) work with Iris shader packs: the entity silhouette is rendered during the
  level pass and the screen-space quad is drawn after Iris composites the level into the main
  render target, so it is not erased by the shader pack's final pass. The passes are still
  skipped while Iris renders the shadow map, so it is not polluted. Lithium, Indigo and
  ViaFabricPlus mixins were not ported. `Fullbright`'s
  `Luminance` mode only re-lights vanilla chunk meshes, so with Sodium use the default `Gamma`
  mode instead.
- Most modules were **not individually tested**. They compile and are registered, but only
  the features listed above were checked in a live game.
- Auras and other targeting modules keep the upstream target rules: `TargetUtils.getPlayerTarget`
  only accepts players in survival mode, so "not working" reports are often the upstream
  behaviour rather than a port bug.

## Installation

1. Install **NeoForge 21.1.x** for Minecraft 1.21.1.
2. Put `meteor-client-0.5.8-neoforge.jar` (from the Releases page, once published, or built
   locally) into the instance's `mods` folder.
3. Launch the game and open the GUI with **Right Shift**.

Meteor's own libraries (Orbit, Starscript, discord-ipc, reflections, Netty proxy handlers,
WaybackAuthLib) are embedded in the jar, so no extra downloads are needed.

## Building

JDK **21** is required. Gradle uses a Java toolchain, so `JAVA_HOME` must point to a JDK 21.

```powershell
$env:JAVA_HOME='C:\path\to\jdk-21'
cd meteor-neoforge
.\gradlew.bat build
```

On Linux/macOS use `./gradlew build`. The result is
`build/libs/meteor-client-0.5.8-neoforge.jar` (plus a `-sources.jar`).

The first build downloads the pinned Baritone release
(`baritone-unoptimized-neoforge-1.11.3.jar`, LGPL-3.0, from
[cabaletta/baritone](https://github.com/cabaletta/baritone/releases)) into `libs/`.
It is used **only for compilation** of the optional integration, is never bundled into the
mod jar, and `libs/*.jar` is git-ignored. For an offline build, put that file into `libs/`
manually.

Development client: `.\gradlew.bat runClient`.

## External connections

Nothing was disabled or removed relative to upstream Meteor. The code makes the following
outgoing requests; "default" means the behaviour without changing any setting.

| Address | Purpose | What is sent | Enabled by default |
|---|---|---|---|
| `https://meteorclient.com/api/capeowners`, `https://meteorclient.com/api/capes`, cape texture URLs | Meteor capes (`utils/network/Capes.java`) | GET; no payload beyond the request itself (the server sees your IP) | **Yes**, on every client start |
| `https://meteorclient.com/api/online/ping` | Online-player counter | POST, empty body; repeats every 5 minutes while the client runs | **Yes** |
| `https://meteorclient.com/api/online/leave` | Online-player counter | POST, empty body, on client shutdown | **Yes** |
| `https://meteorclient.com/api/stats` | Update check on the first title screen | GET; the response's `version` field is read, nothing is uploaded | **Yes**, once per launch (skipped only if the mod version cannot be read) |
| `https://api.github.com/repos/...` | Addon commit/update check (`CommitsScreen`, `TitleScreenCredits`) | GET; optional `Authorization: Bearer` from `meteor.github.authorization` or the addon's token | **No** in practice: the built-in addon has no repo/commit, and the screen is only reachable from it |
| `https://laby.net/api/v2/user/<uuid>/get-profile` | `/namehistory` command | GET with the target UUID | Only when the command is used |
| `https://api.mojang.com/users/profiles/minecraft/<name>` | Resolving a UUID when adding a friend by name | GET with the username | Only when adding a friend |
| `https://sessionserver.mojang.com/session/minecraft/profile/<uuid>` | Player head / skin lookup (`PlayerHeadUtils`, `EntityOwner`) | GET with the UUID | Only when a skin has to be fetched |
| `https://login.live.com/oauth20_authorize.srf`, `https://login.live.com/oauth20_token.srf` | Microsoft account login (`MicrosoftLogin`) | OAuth code / refresh token, `client_id`, redirect to `http://127.0.0.1:<port>` | Only when adding a Microsoft account |
| `https://user.auth.xboxlive.com/user/authenticate`, `https://xsts.auth.xboxlive.com/xsts/authorize` | Xbox Live / XSTS authentication | Xbox Live access token, XSTS request | Only when adding a Microsoft account |
| `https://api.minecraftservices.com/authentication/login_with_xbox`, `/entitlements/mcstore`, `/minecraft/profile` | Minecraft session and game ownership | XSTS token, then the Minecraft access token | Only when adding a Microsoft account |
| `http://authserver.thealtening.com`, `http://sessionserver.thealtening.com` | TheAltening alternative login | TheAltening token | Only if you add a TheAltening account |
| Discord Rich Presence (`discord-ipc`) | Presence in Discord | Local IPC socket only, no HTTP | **No**: module `discord-presence` is off by default |
| Swarm (`ServerSocket` / `Socket`) | Multi-client swarm control | Local TCP between your own clients | Only when you start Swarm |
| Proxy (`netty-handler-proxy`) | SOCKS4/5 proxy | Only the traffic you route through the proxy | Only if a proxy is configured |

Notes:

- All HTTP requests go through `utils/network/Http.java`, which always sends a browser-like
  `User-Agent` (`Mozilla/5.0 … Chrome/112`).
- There is no telemetry beyond the `meteorclient.com` endpoints above, no crash reporting and
  no analytics.
- Meteor's own settings, accounts and configs are stored locally in `.minecraft/meteor-client/`.

## Disclaimer

Meteor Client is a utility mod for **anarchy and single-player** use. Such clients are banned
on many servers, and using one can get your account or IP banned. You use this software at
your own risk and are responsible for complying with the rules of any server you join.

This port is not affiliated with or endorsed by Meteor Development. It is an unofficial
community build; report port-specific issues here, not to the upstream project.

## AI Notice

This fork's code is written entirely with generative AI, mostly deepseek v4.1-flash.

## License

The project is licensed under the **GNU General Public License v3.0** — the full text is in
[LICENSE](LICENSE). The source code is open. Meteor Client is GPL-3.0 by Meteor Development;
this port keeps the same license and the original copyright headers.
