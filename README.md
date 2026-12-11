# ACCS Companion

ACCS Companion is the server-to-client communication layer for ACCS, a CRAZY cobblemon server. It lets ACCS send authoritative player state to a compatible Fabric client and coordinate features that need both server and client behavior.

## What Companion does

Companion currently provides:

- server-authoritative VirtualCC balance synchronization and client-side balance rendering;
- server-authoritative keep-inventory status rendered as a client potion effect;
- mandatory resource pack downloading, integrity checking, activation, and version verification;
- connection checks before protected ACCS backend access.

The client can display received state and manage the published resource pack. The ACCS pack stays enabled for the entire modpack session and is restored automatically if it is removed from Minecraft's enabled pack list. The client cannot change a player's balance, keep-inventory setting, permissions, or required resource pack version.

## Why Companion has three platforms

### Fabric

The Fabric project produces one Minecraft 1.21.1 mod JAR for Fabric servers and Fabric clients. On a server it sends authoritative state and starts the resource pack handshake. On a client it receives state, renders Companion features, installs and keeps the current ACCS resource pack enabled, and reports the active marker.

### Paper

The Paper project runs on the ACCS hub. It starts the client resource pack flow, verifies the loaded marker, and reports the verified result to Velocity.

### Velocity

The Velocity project runs at the network boundary. It routes the Companion handshake between the Paper hub and client, tracks the required resource pack version, and keeps unverified players out of protected backend servers.

## Resource pack flow

1. The publishing service accepts a resource pack ZIP and version string.
2. On Minecraft startup, Companion Client reads `config/ACCS/companion-client.properties` and requests the current manifest.
3. If the manifest's verified ZIP is already in Minecraft's `resourcepacks` folder, Companion enables it. Otherwise, Companion downloads it into that folder, verifies its size, SHA-256, structure, and version marker, then enables it.
4. Companion saves the pack in Minecraft's enabled resource pack options and reloads resources immediately when the active version changes.
5. During the whole game session, Companion restores the pack if it is unchecked or its ZIP is removed. Disconnecting from a server does not disable it.
6. When an ACCS server sends a manifest offer, the client repeats the same check so a newly published version is installed before it reports ready.
7. Companion Server verifies the active `accs.resourcepack.version` marker.

For first-launch installation, the ACCS modpack must ship `config/ACCS/companion-client.properties` with `resource-pack-manifest-url` set to the uploader's public manifest URL. After a successful server-provided offer, Companion can remember that URL for later launches.

## Building

Java 21 is required. Use the included Gradle wrapper:

```powershell
.\gradlew.bat build
```

For the Fabric runtime JAR:

```powershell
.\gradlew.bat remapJar
```

Paper and Velocity build from their own platform repositories. Generated build output is excluded from these clean source repositories.

## Current scope

Companion is currently developed for ACCS. The long-term plan is to release it as a reusable client-to-server protocol foundation, but its public protocol and compatibility guarantees are not finalized yet.
