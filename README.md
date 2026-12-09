# ACCS Companion

ACCS Companion is the server-to-client linking layer for ACCS Minecraft systems. It gives ACCS a reliable connection between the server and a compatible Fabric client so features that need coordinated server and client behavior can be implemented cleanly.

Companion is part of the ACCS project. ACCS remains responsible for server features and authoritative game state. Companion carries the information the client needs to present those features locally while keeping decisions and protected data on the server.

## What Companion does

Companion currently provides the connection used by ACCS features such as:

- VirtualCC balance synchronization from the server to the client.
- Client-side rendering of the VirtualCC balance.
- Server-authoritative keep-inventory status rendered by the client.
- Resource-pack compatibility checks and version handshakes.
- Communication used to protect ACCS backend servers behind the Velocity proxy.

The client receives state from the server. It does not have authority to change a player's balance, keep-inventory state, or server permissions.

## Why Companion is split across three platforms

Companion is distributed across Fabric, Paper, and Velocity because each platform has a different job in the ACCS network.

### Fabric

The Fabric platform contains the combined Companion mod. It is used on Fabric backend servers, where ACCS systems and authoritative state run, and on Fabric clients, where Companion receives server state and renders client-side features.

The Fabric client and server communicate through Companion custom network payloads and the resource-pack handshake protocol.

### Paper

The Paper platform provides the ACCS hub-side integration. It handles Paper server responsibilities for resource-pack compatibility, player status, and the client connection flow.

### Velocity

The Velocity platform provides the proxy-side integration. It is responsible for connection routing and compatibility checks before players are allowed to reach protected ACCS backend servers.

## Current scope

Companion is currently an ACCS-specific implementation developed alongside ACCS VirtualCC and the ACCS resource-pack system. Its protocol, payload identifiers, configuration, and platform integrations may change during development.

Companion is not yet released as a general-purpose public protocol foundation. The long-term goal is to make the server-to-client connection layer reusable so other developers can build compatible systems with it. That broader protocol design and public release will happen later.

## Building

The project requires Java 21.

Use the included Gradle wrapper:

```powershell
.\\gradlew.bat build
```

For the Fabric mod JAR:

```powershell
.\\gradlew.bat remapJar
```

Paper and Velocity are built from their respective platform projects. Generated build outputs are not part of the clean source snapshots.

## Relationship to ACCS

ACCS is the feature and server system. Companion is the connection and client-presentation layer that lets ACCS extend those features to a compatible client.

```
ACCS server systems
        |
        v
Companion server communication
        |
        v
Companion client presentation
```

