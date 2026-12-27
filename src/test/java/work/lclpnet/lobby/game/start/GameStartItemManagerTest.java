package work.lclpnet.lobby.game.start;

import net.minecraft.server.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.server.level.ServerLevel;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import work.lclpnet.kibu.hook.HookRegistrar;
import work.lclpnet.kibu.translate.Translations;
import work.lclpnet.lobby.util.LobbyPlayerStateManager;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class GameStartItemManagerTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void startSlotIsReusedAfterAbortedCountdowns() {
        var lobbyScope = new ScopedItemReservationManager();
        lobbyScope.reserve(8);

        var gameScope = lobbyScope.createSubScope();

        for (int i = 0; i < 3; i++) {
            var manager = createManager(gameScope);
            manager.initGameStartItem(mock(HookRegistrar.class));

            assertNull(gameScope.tryReserve(0), "start item should occupy the first slot");

            manager.destroy();

            var first = gameScope.tryReserve(0);
            assertNotNull(first, "first slot should be free after the countdown was aborted");
            first.free();

            var fallback = gameScope.tryReserve(7);
            assertNotNull(fallback, "fallback slot should not be used");
            fallback.free();
        }
    }

    @Test
    void destroyDoesNotFreeSlotOfNewGameScope() {
        var lobbyScope = new ScopedItemReservationManager();
        var oldScope = lobbyScope.createSubScope();

        var manager = createManager(oldScope);
        manager.initGameStartItem(mock(HookRegistrar.class));

        // another game is selected, before the old countdown is stopped
        oldScope.free();
        assertNotNull(lobbyScope.createSubScope().tryReserve(0));

        manager.destroy();

        assertNull(lobbyScope.tryReserve(0));
    }

    private static GameStartItemManager createManager(ScopedItemReservationManager reservations) {
        return new GameStartItemManager(
                mock(ServerLevel.class),
                reservations,
                new LobbyPlayerStateManager(),
                mock(Translations.class),
                () -> {}
        );
    }
}
