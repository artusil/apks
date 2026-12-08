# VSS and Vulkan: initial investigation

Input: `vss-0.2.12-neoforge-1.21.1.jar`, mod id `vss`, license MIT. Its own metadata describes it as Voxy Server Side: it provides server-side chunk column synchronization for Voxy clients; it is already a NeoForge 1.21.1 mod, not the Voxy renderer. An inspection of class constants found no references to `org/lwjgl/vulkan` and direct OpenGL references in three classes: two Voxy compatibility mixins and the far-player renderer. VSS is not a replacement for Voxy and converting VSS by itself cannot make Voxy's OpenGL LOD renderer work on Vulkan.

No Voxy JAR was found in this checkout. A real port needs the exact client Voxy JAR/source, its rendering and compatibility APIs, and GPU testing. There is no VSS Vulkan port or runtime verification yet. Do not replace or disable these classes on speculation: that could remove far-player rendering or break synchronization. The user's VSS JAR remains unchanged.
