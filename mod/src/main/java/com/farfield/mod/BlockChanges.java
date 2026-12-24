package com.farfield.mod;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** For the mixin, which may not see the rest. */
public final class BlockChanges {
    /** Set only while a world runs. */
    static volatile boolean wanted;
    private BlockChanges() {}
    public static void note(ServerLevel level, BlockPos pos) { if (wanted) RealLand.blockChanged(level, pos); }
}
