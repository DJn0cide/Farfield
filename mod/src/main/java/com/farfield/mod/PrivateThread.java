package com.farfield.mod;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;

/**
 * The thread PrivateChunks works on. Features of some mods ask the real world for a chunk (is there a village?) instead of the region they are given. From here that
 * would load chunks, and wait for the server's thread: for ever when that one waits, too. So they get the private chunk (ServerChunkCacheMixin).
 */
public final class PrivateThread extends Thread {
    PrivateChunks makes;

    PrivateThread(Runnable work, String name) { super(work, name); }

    /** Is this thread making chunks of that level right now? */
    public static boolean makes(ServerLevel level) {
        return Thread.currentThread() instanceof PrivateThread t && t.makes != null && t.makes.of(level);
    }

    /** A chunk farther out than the private ones is an error: the square stays guessed land. */
    public static ChunkAccess chunk(int x, int z) { return ((PrivateThread) Thread.currentThread()).makes.chunk(x, z); }
}
