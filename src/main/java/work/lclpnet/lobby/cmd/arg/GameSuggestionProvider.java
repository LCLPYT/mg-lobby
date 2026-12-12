package work.lclpnet.lobby.cmd.arg;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.server.MinecraftServer;
import work.lclpnet.lobby.game.GameManager;

import java.util.concurrent.CompletableFuture;

public class GameSuggestionProvider implements ServerOnlyCustomSuggestion {

    private final GameManager gameManager;

    public GameSuggestionProvider(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    @Override
    public CompletableFuture<Suggestions> generate(MinecraftServer server, CommandContext<? extends SuggestionContext> context, SuggestionsBuilder builder) {
        var candidates = gameManager.getGames().stream().map(game -> game.getConfig().identifier());

        SuggestionContext.suggest(candidates, builder);
        builder.suggest(GameManager.EMPTY_GAME_ID);

        return builder.buildFuture();
    }
}
