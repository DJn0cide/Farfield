package com.farfield.mod.mixin;

import com.farfield.mod.BlockChanges;
import com.farfield.mod.PrivateThread;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Every change a player could see comes by here, on the server's thread; and who makes chunks apart from the world gets those. */
@Mixin(ServerChunkCache.class)
abstract class ServerChunkCacheMixin {
    @Shadow @Final ServerLevel level;

    @Inject(method = "blockChanged", at = @At("HEAD"))
    private void farfield$note(BlockPos pos, CallbackInfo ci) { BlockChanges.note(level, pos); }

    @Inject(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;", at = @At("HEAD"), cancellable = true)
    private void farfield$private(int x, int z, ChunkStatus status, boolean load, CallbackInfoReturnable<ChunkAccess> cir) {
        if (PrivateThread.makes(level)) cir.setReturnValue(PrivateThread.chunk(x, z));
    }
}
