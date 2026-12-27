package work.lclpnet.lobby.util;

import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.Nullable;

/**
 * Implemented by {@link MinecraftServer} via mixin.
 * Overrides the server icon without touching the icon configured by the server owner (server-icon.png).
 */
public interface ServerIconOverride {

    void mglobby$setIconOverride(@Nullable ServerStatus.Favicon icon);

    /**
     * Overrides the server icon that is displayed in the server list. Must be called on the server thread.
     * @param server The server.
     * @param icon The icon, or null to use the default server icon.
     */
    static void set(MinecraftServer server, @Nullable ServerStatus.Favicon icon) {
        ((ServerIconOverride) server).mglobby$setIconOverride(icon);
    }
}
