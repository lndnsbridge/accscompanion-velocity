# ACCS Companion

ACCS Companion is the server-to-client communication layer for ACCS, a CRAZY cobblemon server. It lets ACCS send authoritative player state to a compatible Fabric client and coordinate features that need both server and client behavior.

## What Companion does

Companion currently provides:

- server-authoritative VirtualCC balance synchronization and client-side balance rendering;
- server-authoritative keep-inventory status rendered as a client potion effect;
- automatic resource pack publication, download, integrity checking, loading, and version verification;
- connection checks before protected ACCS backend access.

The client can display received state and load the published resource pack. It cannot change a player's balance, keep-inventory setting, permissions, or required resource pack version.

## Why Companion has three platforms

### Fabric

The Fabric project produces one Minecraft 1.21.1 mod JAR for Fabric servers and Fabric clients. On a server it sends authoritative state and starts the resource pack handshake. On a client it receives state, renders Companion features, downloads verified resource pack updates, enables the pack, and reports the active marker.

### Paper

The Paper project runs on the ACCS hub. It starts the client resource pack flow, verifies the loaded marker, and reports the verified result to Velocity.

### Velocity

The Velocity project runs at the network boundary. It routes the Companion handshake between the Paper hub and client, tracks the required resource pack version, and keeps unverified players out of protected backend servers.

## Resource pack flow

1. The publishing service accepts a resource pack ZIP and version.
2. Companion Server reads the signed metadata values from the public manifest.
3. Companion Client downloads the ZIP from the manifest URL and verifies its size and SHA-256.
4. The client enables the pack and reloads Minecraft resources.
5. Companion Server verifies the active `accs.resourcepack.version` marker.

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
