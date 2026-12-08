# VSS and Vulkan: initial investigation

Input: `vss-0.2.12-neoforge-1.21.1.jar`, mod id `vss`, license MIT. Its own metadata describes it as Voxy Server Side: it provides server-side chunk column synchronization for Voxy clients; it is already a NeoForge 1.21.1 mod, not the Voxy renderer. An inspection of class constants found no references to `org/lwjgl/vulkan` and direct OpenGL references in three classes: two Voxy compatibility mixins and the far-player renderer. VSS is not a replacement for Voxy and converting VSS by itself cannot make Voxy's OpenGL LOD renderer work on Vulkan.

No Voxy JAR was found in this checkout. A real port needs the exact client Voxy JAR/source, its rendering and compatibility APIs, and GPU testing. There is no VSS Vulkan port or runtime verification yet. Do not replace or disable these classes on speculation: that could remove far-player rendering or break synchronization. The user's VSS JAR remains unchanged.

## Voxy source located

Inspected `https://github.com/Warfactory-Official/voxy`, branch `multiversion`, commit `2ab1e04b66d801ffcdfa40d92fb1064ba7ce05bd`. Its project `LICENSE.md` states "All rights reserved. Do not redistribute." The NeoForge 1.21.1 metadata explicitly declares Sable incompatible; the source contains many direct OpenGL uses and Sodium integration. The upstream build therefore cannot simply be installed into this Vulkan/Sable assembly. The release artifact download redirects to a host not reachable in this environment; source was inspected locally only and is not redistributed here. No published fork for this specific assembly is claimed. The checked VSS JAR SHA-256 is `9d27cbef25961be8456346b11a6569338bde454327766f40a56aab81f99c1bc2`.
