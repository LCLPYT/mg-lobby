package work.lclpnet.game.impl;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jspecify.annotations.NonNull;
import work.lclpnet.game.api.GameConfig;

import java.io.InputStream;
import java.util.function.Supplier;

public record MinecraftGameConfig(
        @NotNull String identifier,
        @NotNull ItemStackTemplate iconTemplate,
        Supplier<@Nullable InputStream> iconImageProvider
) implements GameConfig {

    public MinecraftGameConfig(
        @NotNull String identifier,
        @NotNull ItemStackTemplate iconTemplate
    ) {
        this(identifier, iconTemplate, null);
    }

    @Override
    public @NonNull ItemStack icon() {
        return iconTemplate.create();
    }

    @Override
    public @Nullable InputStream openIconImage() {
        return iconImageProvider.get();
    }
}
