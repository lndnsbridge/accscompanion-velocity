# [ACCS] ResourcePack — Project Handoff

Prepared 2026-12-08 from the current checkout and recent implementation history. This is a transfer document for continuing or condensing the project elsewhere. Treat the source code as the authority for implemented behavior; some older documentation still contains superseded consent-based or disabled-provider descriptions.

## 1. Project identity and objective

- **Project:** `[ACCS] ResourcePack`
- **Checkout:** `C:\Users\londo\Desktop\ACCS ChatGPT\accs-resourcepack`
- **Build version:** `1.0.0` development preview
- **Minecraft:** Java Edition 1.21.1
- **Java:** 21
- **Modules:** `common`, `fabric`, `paper`, `velocity`
- **Goal:** Gate access to protected Minecraft backends based on compatibility with the ACCS resource-pack version, while avoiding repeated downloads on ordinary joins.

The supported players use the ACCS custom Fabric modpack. On join, its ACCS ResourcePack client companion reports the value of exactly one translation key, `accs.resourcepack.version`. The server compares that value with its configured required version. This is a cooperative compatibility check, not a trusted-client or anti-cheat system.

The project is explicitly not intended to enumerate mods, read third-party translation keys, fingerprint clients or devices, detect hacked clients, collect unrelated settings, or evade SignShield or other client protections. The check is disclosed to players in a join message. The current desired flow is automatic; there is no consent prompt or consent command in the user-facing platform commands.

## 2. User requirements and decisions to preserve

1. Check only `accs.resourcepack.version` and compare it with the configured required version. Current Fabric/Paper integrations configure no alternate accepted versions, so they require an exact match. The common validator has an accepted-version set, but it is not currently exposed through platform configuration.
2. Perform the check automatically on connection, without asking the player to run a command or consent first. Inform the player what is checked.
3. Do not send or redownload the resource pack as part of a normal join/check. The pack is distributed and updated through the ACCS modpack process.
4. Keep a Velocity network's hub accessible without verification so players can fix compatibility problems. Deny protected backend entry until the current connection is verified.
5. Offer `/resourcepack verify` for manual reverification after updating the pack. Invalidate the prior success while a new check is pending.
6. Keep all verification state connection-scoped and clear it on disconnect. Do not persist returned translation values or unrelated player data.
7. Keep Minecraft's normal resource-pack delivery as an optional, explicitly invoked recovery path, separate from marker verification.
8. Preserve the expected release names:
   - `[ACCS] ResourcePack Fabric 1.0.0.jar`
   - `[ACCS] ResourcePack Paper 1.0.0.jar`
   - `[ACCS] ResourcePack Velocity 1.0.0.jar`
9. Treat build, ChatGPT Sync copy, installation, and live server operation as distinct states. The current preview was built locally; it was not installed on a live server and was not copied to ChatGPT Sync.

## 3. Runtime flow

### Client marker exchange

1. Fabric server or Paper hub creates an in-memory session for the player's current connection.
2. The server tells the player that it will check `accs.resourcepack.version` and sends a request over the `accs:rp_check` custom/plugin-message channel.
3. The supported Fabric client companion receives a request UUID, looks up only `accs.resourcepack.version` in Minecraft's active `Language` table, and returns the value with the same UUID. If the key is absent, it returns an empty string.
4. The server accepts only a matching outstanding request from the current session. It compares the returned value against the required version and classifies the result. Missing response, malformed/stale response, missing key, timeout, mismatch, or older version does not verify.
5. The Paper hub reports the result to Velocity. On a successful configured result, Velocity can authorize transfer to the protected main backend; by default, `auto-transfer=true` moves a player from hub to main when verification succeeds.

The marker wire format is bounded and versioned: protocol byte, request/response kind, UUID, 16-bit UTF-8 byte length, then value. Total payload maximum is 512 bytes; returned value maximum is 128 UTF-8 bytes. Request IDs prevent responses from satisfying a different pending request. Session/connection IDs reject stale responses after reconnect.

### Velocity routing and access control

- New connections are directed to the configured hub.
- Hub access remains available regardless of verification state.
- Connections to configured protected servers are denied unless Velocity has a current-connection `VERIFIED` state for its required version.
- `/play` connects to main only if verified; otherwise it returns/routes the player to the hub. `/hub` always routes to the configured hub.
- Velocity only forwards marker requests from the trusted hub to the player and marker responses from the player back to that hub. Other marker-channel traffic is consumed.
- Paper-to-Velocity status uses `accs:resourcepack`, HMAC-SHA256, the shared secret, player UUID, proxy-issued connection token, required version and state. Velocity checks the source backend against the trusted list and checks MAC, player, token, version and bounds.
- Backend ports must be firewalled so users cannot bypass the proxy and connect directly. Velocity forwarding secrets do not replace network isolation.

### Optional pack-delivery recovery

`/resourcepack delivery` is a separate opt-in action by the player/staff. It uses Minecraft's standard server pack mechanism and requires an HTTPS URL plus the digest. A successful load applies to that explicit delivery request; it is not proof about a different pack already installed locally. This route does not run on normal join or replace the marker check.

## 4. Module map

### `common`

Package: `net.accs.resourcepack.common`.

- `ResourcePackConfig`, `ResourcePackConfigKeys`: required and accepted versions, HTTPS delivery validation, timeouts, and the fixed key `accs.resourcepack.version`.
- `ConnectionSession`, `SessionRegistry`: atomic, in-memory state scoped to player UUID and generated connection UUID; stale connection responses are rejected.
- `VerificationState`, `VerificationResult`, `VerificationMethod`: pending, verified, mismatch/outdated, timeout and inconclusive outcomes.
- `MarkerCheckProtocol`: strict bounded request/response encoding described above.
- `BackendStatusProtocol`: bounded HMAC-authenticated proxy/hub token and status messages.
- `VerificationProvider`, `UnavailableTranslationProvider`: abstraction/legacy scaffolding; the active Fabric/Paper implementation directly uses `MarkerCheckProtocol` and the custom client response.

**Important cleanup opportunity:** consent-oriented state remains in `ConsentStatus`, `ConnectionSession`, `ResourcePackConfig.requireConsent`, and old tests/provider scaffolding. The current platform configs set `requireConsent=false`, so the implemented platform flow is automatic. This residual model is legacy and can confuse future maintainers; remove it or clearly deprecate it if the new project is to have no consent path at all.

### `fabric`

- Fabric mod ID: `accs_resourcepack`; dual dedicated-server and client entrypoints in the same JAR.
- Server side: loads config; registers marker payload; creates sessions on join; automatically requests the marker; handles responses, timeout, manual `/resourcepack verify`, `/resourcepack status`, and optional `/resourcepack delivery`.
- Client side: listens for `accs:rp_check`, reads only the one key from the active language table, returns the one-key result.
- The mod must be installed server-side and in supported clients for this protocol. The resource pack must separately define the version marker.
- The standalone Fabric server module currently checks/reports state but **does not block gameplay** based on state. Main-server enforcement is implemented at Velocity, not standalone Fabric.

Key source files:

- `fabric/src/main/java/net/accs/resourcepack/fabric/ResourcePackFabric.java`
- `fabric/src/main/java/net/accs/resourcepack/fabric/FabricSessions.java`
- `fabric/src/main/java/net/accs/resourcepack/fabric/ResourcePackClient.java`
- `fabric/src/main/java/net/accs/resourcepack/fabric/MarkerPayload.java`
- `fabric/src/main/java/net/accs/resourcepack/fabric/FabricConfig.java`

### `paper`

- Bukkit/Paper plugin runs on the verification hub.
- On player join it sends the disclosure and schedules the marker request one tick later, intended to let Velocity's connection-token plugin message arrive first.
- Receives client marker responses on `accs:rp_check`, reports current state to Velocity on `accs:resourcepack`, supports manual verify/status and optional delivery.
- Uses configured shared secret; a blank or short secret prevents authenticated status reporting.
- Current plugin descriptor declares `accs.resourcepack.use` default true and an admin permission node for future use. Command-level permissions are incomplete; see unfinished work.

Key source/config files:

- `paper/src/main/java/net/accs/resourcepack/paper/ResourcePackPaper.java`
- `paper/src/main/resources/plugin.yml`
- `paper/src/main/resources/config.yml`

### `velocity`

- Velocity plugin sets initial hub routing, protects configured backends, validates trusted hub status messages and marker forwarding, and implements `/resourcepack`, `/play`, `/hub`.
- Default generated config has `hub-server=hub`, `main-server=main`, `protected-servers=main`, `trusted-verification-servers=hub`, `required-version=1.0.0`, `auto-transfer=true`, and blank `shared-secret` (must be configured).

Key source file: `velocity/src/main/java/net/accs/resourcepack/velocity/ResourcePackVelocity.java`.

## 5. Resource-pack marker

The example is at `examples/resourcepack/assets/accs/lang/en_us.json`:

```json
{
  "accs.resourcepack.version": "1.0.0"
}
```

Example `pack.mcmeta` uses pack format 34 for Minecraft 1.21.1. Keep the key in the ACCS resource pack, not the companion mod; otherwise the client mod could make the key appear present when the actual pack is absent. Check pack priority: a higher-priority pack can override the active value.

## 6. Configuration summary

### Fabric

`config/ACCS/resourcepack-fabric.properties` (created by the mod):

- `required-version=1.0.0`
- `download-url=` blank disables optional recovery delivery; nonblank must be HTTPS.
- `download-sha1=` blank disables optional recovery delivery; set the correct 40-hex SHA-1 for the exact ZIP.

### Paper

Plugin config in `plugins/ACCSResourcePack/config.yml`:

- `resource-pack.required-version`
- `resource-pack.download-url`
- `resource-pack.download-sha1`
- `verification.timeout-ms` and `verification.max-retries` exist, but automated retries are not implemented; timeout handling is present.
- `velocity.shared-secret`: must match Velocity, be random, and have at least 32 characters. Store privately.

### Velocity

Generated plugin data file `resourcepack.properties`:

- `hub-server`, `main-server`
- `protected-servers` CSV
- `trusted-verification-servers` CSV
- `required-version`
- `auto-transfer`
- `shared-secret`: same random 32+ character value as Paper.

Restart is currently required to reload Velocity config. Match required versions between Paper and Velocity. Keep the Paper backend reachable only through the proxy.

## 7. Commands and permissions

### Fabric and Paper

- `/resourcepack verify`: manually re-run the automatic one-key check; the previous successful proxy status is revoked while reverification is pending.
- `/resourcepack status`: current connection's check state and required version.
- `/resourcepack delivery`: explicitly request standard Minecraft pack delivery if configured.

### Velocity

- `/resourcepack`: show verification state/protected access.
- `/play`: join main if verified; otherwise route to hub.
- `/hub`: route to unrestricted hub.

Permission implementation is incomplete. Paper's `accs.resourcepack.use` defaults true. Velocity has `accs.resourcepack.use` and `accs.resourcepack.play` checks; default proxy permission behavior should be verified. Fabric commands do not integrate a permission provider. `accs.resourcepack.admin` is reserved/not implemented. No verification bypass should be added casually.

## 8. Trust and technical limits

- The returned marker is client-reported. A modified client can fabricate the value, fake a response, or include the key independently of the resource pack. This cannot cryptographically prove which pack/assets are installed or enabled.
- A legitimate client with no companion, missing key, override, blocked custom payload or timeout fails verification and stays in the hub on a Velocity network.
- The HMAC protects the backend-to-proxy report against unauthenticated message forgery when the secret and backend network are secured. It does **not** make the player's marker response genuine.
- Do not characterize this as anti-cheat, secure attestation, or proof against a determined client modification. Its utility is automatic compatibility enforcement for the supported, owner-controlled modpack.
- Only the one ACCS key and its returned value are processed; no device data or client mod list is collected. State is connection-scoped and discarded on disconnect.
- No sign, book, command-suggestion or other translation-resolution trick is used. The client companion reads Minecraft's active language table after receiving a normal custom payload.

## 9. Build and verification record

Build environment is Java 21, Gradle 9.6.1, Minecraft 1.21.1, Yarn `1.21.1+build.3`, Fabric Loom 1.10.5, Fabric Loader 0.16.14, Fabric API `0.116.6+1.21.1`, Paper API `1.21.1-R0.1-SNAPSHOT`, and Velocity API `3.4.0-SNAPSHOT`.

Last recorded successful command (2026-12-03):

```powershell
gradle.bat :common:verificationTest :fabric:remapJar :paper:jar :velocity:build --offline
```

The common verification assertions passed, then all three modules compiled and packaged. Artifacts were:

- `fabric/build/libs/[ACCS] ResourcePack Fabric 1.0.0.jar`
- `paper/build/libs/[ACCS] ResourcePack Paper 1.0.0.jar`
- `velocity/build/libs/[ACCS] ResourcePack Velocity 1.0.0.jar`

The common assertions cover version classification, automatic marker success without consent, legacy consent guards, stale responses, session invalidation/disconnect, input validation, HMAC round-trip/tamper rejection, and bounded marker protocol behavior. This build record is historical; no build was rerun while preparing this handoff.

No actual Fabric client, standalone server, Paper server, Velocity proxy, or live backend integration was run. Thus API compilation and common assertions do not prove resource reload timing, plugin-message ordering, proxy forwarding, or in-game pack behavior. No JAR was copied to ChatGPT Sync or installed on a server. Existing `docs/DEVELOPMENT.md`, `docs/VELOCITY.md`, `docs/FEASIBILITY.md`, `docs/TESTING.md`, `docs/TROUBLESHOOTING.md`, and `CHANGELOG.md` include some stale statements (for example, Paper compile failure or marker provider disabled); reconcile them against source and the 2026-12-03 successful build before treating them as current.

## 10. Known unfinished work / next steps

1. Run a controlled Minecraft 1.21.1 client/modpack test matrix: correct marker, wrong marker, missing key, higher-priority override, companion missing, blocked response, timeout, reconnect, and pack update plus manual reverification.
2. Run Paper + Velocity integration: ensure connection token is received before the scheduled check report, valid status reaches Velocity, invalid/tampered/untrusted backend messages are rejected, old connection IDs are rejected, and transfers to protected servers fail closed.
3. Verify automatic hub-to-main transfer, `/play`, `/hub`, disconnect/reconnect, backend-down behavior, initial route, and direct-backend firewalling.
4. Decide whether standalone Fabric gameplay gating is required. It is not currently implemented; the Velocity gate covers proxied protected backends only.
5. Reconcile stale docs and remove/deprecate the leftover consent and disabled-provider abstractions/tests so they cannot imply that runtime consent is required.
6. Finish configurable messages, command toggles, granular permissions, admin/status controls, config validation/migrations, and reload behavior if still required.
7. Test optional vanilla pack delivery separately, including correct HTTPS URL/hash and success/failure status semantics.
8. Only after runtime validation, create production-ready artifacts, inspect their contents/names, then follow the ACCS ChatGPT Sync collection procedure. Do not install to a live server or restart it without separate authorization.

## 11. Relevant project documents

- `README.md`: short overview and marker example.
- `PROJECT_STATUS.md`: implementation and build record (some statements need synchronization with current record).
- `docs/ARCHITECTURE.md`: runtime design.
- `docs/CONFIGURATION.md`, `docs/COMMANDS.md`, `docs/PERMISSIONS.md`: operator reference.
- `docs/INSTALLATION.md`, `docs/TESTING.md`, `docs/TROUBLESHOOTING.md`: setup and test limitations.
- `docs/SECURITY.md`: privacy/trust limits.
- `docs/FEASIBILITY.md`: exploration history for sign-based translation probing; implementation continuation at the end describes the selected cooperative client companion. Do not mistake older exploratory proposal/disposition text for current runtime behavior.
- `examples/resourcepack/`: example marker resource pack.
- `common/src/test/java/net/accs/resourcepack/common/VerificationCoreTest.java`: executable common verification assertions.
