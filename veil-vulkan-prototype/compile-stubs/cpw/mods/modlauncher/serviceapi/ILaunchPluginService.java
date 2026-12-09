package cpw.mods.modlauncher.serviceapi;

import java.util.EnumSet;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;

/** Compile-only declaration of ModLauncher 11.0.5's launch plugin SPI. Not shipped. */
public interface ILaunchPluginService {
    String name();
    EnumSet<Phase> handlesClass(Type classType, boolean isEmpty);
    int processClassWithFlags(Phase phase, ClassNode classNode, Type classType, String reason);
    enum Phase { BEFORE, AFTER }
    final class ComputeFlags {
        public static final int NO_REWRITE = 0;
        public static final int SIMPLE_REWRITE = 1;
        private ComputeFlags() {}
    }
}
