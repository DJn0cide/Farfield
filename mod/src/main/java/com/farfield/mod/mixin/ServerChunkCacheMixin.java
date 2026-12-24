package com.farfield.mod.mixin;

import com.farfield.mod.BlockChanges;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Every change a player could see comes by here, on the server's thread. */
@Mixin(ServerChunkCache.class)
abstract class ServerChunkCacheMixin {
    @Shadow @Final ServerLevel level;

    @Inject(method = "blockChanged", at = @At("HEAD"))
    private void farfield$note(BlockPos pos, CallbackInfo ci) { BlockChanges.note(level, pos); }
}
