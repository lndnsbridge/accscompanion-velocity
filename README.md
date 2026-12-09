# [ACCS] ResourcePack

Server-side resource pack compatibility workflow for Minecraft Java 1.21.1. This project is a development build, not a production-ready release.

The normal verification flow uses an optional client companion for the custom ACCS modpack:

- **Translation marker:** on join, the ACCS client companion automatically reads only `accs.resourcepack.version` from Minecraft's active language table and returns its value. Players are informed which key is checked. No pack is sent during normal joins.
- **Optional recovery:** `/resourcepack delivery` can still request Minecraft's standard server pack when a player needs it. It is not used by normal verification or joining.

On a Velocity network, the hub remains unrestricted. Access to configured protected servers fails closed until the proxy receives an authenticated successful marker status from the trusted Paper hub. Verification state is connection-scoped and cleared on disconnect.

## Modules

- `common`: version validation, connection session registry, marker-check protocol, and authenticated backend protocol.
- `fabric`: server commands plus client companion entrypoint for the marker request/response and optional pack delivery.
- `paper`: automatic hub check, manual reverification/recovery commands, optional standard pack delivery, and authenticated report to Velocity.
- `velocity`: hub routing, protected-server enforcement, `/play`, `/hub`, `/resourcepack`, and trusted backend message validation.

## Current implementation limits

The client response is cooperative evidence, not tamper-proof attestation; a modified client can spoof it. All three modules compile and package, but live Minecraft integration is still pending; see [Testing](docs/TESTING.md) and [Project status](PROJECT_STATUS.md).

## Resource marker

Place this entry in the ACCS pack at `assets/accs/lang/en_us.json`:

```json
{
  "accs.resourcepack.version": "1.0.0"
}
```

The sample pack metadata uses resource pack format 34 for Minecraft 1.21.1, as stated in [Mojang's Java 1.21 release notes](https://www.minecraft.net/en-us/article/minecraft-java-edition-1-21).

## Build

Use Java 21 and the included Gradle Wrapper. The module-specific offline commands and dependency limits are in [Development](docs/DEVELOPMENT.md).

## Safety and privacy

The client check reads and reports only the ACCS marker automatically on join. It does not enumerate mods, collect device information, or bypass client privacy protections. The client-reported marker is cooperative compatibility evidence, not cryptographic attestation; a modified client can spoof it.
