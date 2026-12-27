package work.lclpnet.lobby.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import work.lclpnet.lobby.util.ServerIconOverride;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin implements ServerIconOverride {

    @Unique
    private ServerStatus.@Nullable Favicon iconOverride = null;

    @Shadow
    public abstract void invalidateStatus();

    @Override
    public void mglobby$setIconOverride(ServerStatus.@Nullable Favicon icon) {
        iconOverride = icon;
        invalidateStatus();
    }

    @ModifyExpressionValue(
            method = "buildServerStatus",
            at = @At(
                value = "FIELD",
                target = "Lnet/minecraft/server/MinecraftServer;statusIcon:Lnet/minecraft/network/protocol/status/ServerStatus$Favicon;",
                opcode = Opcodes.GETFIELD
            )
    )
    private ServerStatus.Favicon mglobby$overrideStatusIcon(ServerStatus.Favicon original) {
        return iconOverride != null ? iconOverride : original;
    }
}
