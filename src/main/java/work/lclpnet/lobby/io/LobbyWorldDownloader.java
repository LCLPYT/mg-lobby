package work.lclpnet.lobby.io;

import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import work.lclpnet.gaco.asset.AssetService;
import work.lclpnet.gaco.asset.AssetServiceFactory;
import work.lclpnet.gaco.asset.CommonAssets;
import work.lclpnet.gaco.asset.config.AssetRepoConfig;
import work.lclpnet.gaco.asset.config.AssetRepoConfigParser;
import work.lclpnet.gaco.asset.config.ConfigLoadResult;
import work.lclpnet.game.map.FetchMapResult;
import work.lclpnet.game.map.GameMap;
import work.lclpnet.game.map.MapService;
import work.lclpnet.game.map.PullMapResult;
import work.lclpnet.game.util.AssetEnvKt;
import work.lclpnet.kibu.jnbt.CompoundTag;
import work.lclpnet.kibu.jnbt.NBTConstants;
import work.lclpnet.kibu.jnbt.Tag;
import work.lclpnet.kibu.jnbt.io.NbtIOHelper;
import work.lclpnet.lobby.config.ConfigAccess;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import static work.lclpnet.game.util.FilesKt.deleteRecursivelyIfExists;

public class LobbyWorldDownloader {

    private final Path lobbyDir;
    private final Path assetsConfigPath;
    private final ConfigAccess configAccess;
    private final Logger logger;

    public LobbyWorldDownloader(ConfigAccess configAccess, Logger logger) {
        this(Path.of(configAccess.getConfig().getSafeLobbyLevelName()), configAccess, logger);
    }

    public LobbyWorldDownloader(Path lobbyDir, ConfigAccess configAccess, Logger logger) {
        this(lobbyDir, defaultAssetsConfigPath(), configAccess, logger);
    }

    /**
     * @param lobbyDir The directory to download the lobby world into.
     * @param assetsConfigPath Path to the asset repository config.
     * If it does not exist, the bundled default config is copied there.
     */
    public LobbyWorldDownloader(Path lobbyDir, Path assetsConfigPath, ConfigAccess configAccess, Logger logger) {
        this.lobbyDir = lobbyDir;
        this.assetsConfigPath = assetsConfigPath;
        this.configAccess = configAccess;
        this.logger = logger;
    }

    private static Path defaultAssetsConfigPath() {
        return FabricLoader.getInstance().getConfigDir()
            .resolve("mg-lobby")
            .resolve("assets.yml");
    }

    public void renewWorld() {
        if (!pullWorld()) {
            logger.warn("Could not pull latest lobby");
            // TODO bundle fallback lobby and copy it
        }

        try {
            patchWorld();
        } catch (IOException e) {
            throw new RuntimeException("Failed to patch lobby", e);
        }
    }

    private boolean pullWorld() {
        Path cfgPath = assetsConfigPath;

        if (!ensureAssetsConfigExists(cfgPath)) return false;

        AssetRepoConfig cfg = readAssetRepoConfig(cfgPath);

        if (cfg == null) return false;

        var factory = new AssetServiceFactory(logger, AssetServiceFactory.getSharedCacheDir(CommonAssets.MAPS));

        var dependencyVersions = AssetEnvKt.commonProvides();
        var lobbyWorldAsset = configAccess.getConfig().lobbyWorldAsset;

        try (
            AssetService assetService = factory.create(cfg, dependencyVersions);
            var mapService = new MapService(assetService, logger)
        ) {
            FetchMapResult fetchResult = mapService.fetchMapAsync(lobbyWorldAsset).join();
            final GameMap map;

            if (fetchResult instanceof FetchMapResult.Success success) {
                map = success.getMap();
            } else {
                logger.error("Failed to fetch map {}: {}", lobbyWorldAsset, fetchResult);
                return false;
            }

            PullMapResult pullResult = mapService.pullMapAsync(map, lobbyDir).join();

            if (!(pullResult instanceof PullMapResult.Success)) {
                logger.error("Failed to pull map {} to {}: {}", map.getId(), lobbyDir, pullResult);
                return false;
            }
        } catch (RuntimeException e) {
            // e.g. invalid config values, CompletionException from join() or exceptions while closing the services
            logger.error("Failed to pull lobby world {}", lobbyWorldAsset, e);
            return false;
        }

        return true;
    }

    private @Nullable AssetRepoConfig readAssetRepoConfig(Path cfgPath) {
        final String yml;

        try {
            yml = Files.readString(cfgPath, StandardCharsets.UTF_8);
        } catch (IOException e) {
            logger.error("Failed to read assets config {}", cfgPath, e);
            return null;
        }

        var parser = new AssetRepoConfigParser(logger);
        var parseResult = parser.load(yml);

        final AssetRepoConfig cfg;

        switch (parseResult) {
            case ConfigLoadResult.Success success -> {
                cfg = success.getConfig();
            }

            case ConfigLoadResult.Failure failure -> {
                logger.error("Failed to parse asset config {} {}", cfgPath, failure.getError());
                return null;
            }

            default -> throw new IllegalStateException("Unexpected value: " + parseResult);
        }

        return cfg;
    }

    /**
     * Make sure the assets config exists at {@code cfgPath}, copying the bundled default if it is missing.
     * @return {@code true} if the config exists afterward, {@code false} if it could not be set up.
     */
    private boolean ensureAssetsConfigExists(Path cfgPath) {
        if (Files.exists(cfgPath)) {
            return true;
        }

        try {
            Files.createDirectories(cfgPath.getParent());
        } catch (IOException e) {
            logger.error("Failed to create directory: {}", cfgPath.getParent(), e);
            return false;
        }

        InputStream in = getClass().getResourceAsStream("/assets.yml");

        if (in == null) {
            logger.error("Failed to setup default assets.yml: Resource /assets.yml not found");
            return false;
        }

        try (in; var out = Files.newOutputStream(cfgPath)) {
            in.transferTo(out);
        } catch (IOException e) {
            logger.error("Error while setting up default assets.yml", e);

            try {
                Files.delete(cfgPath);
            } catch (IOException _) {}

            return false;
        }

        return true;
    }

    private void patchWorld() throws IOException {
        deleteRecursivelyIfExists(lobbyDir.resolve("players"));
        deleteRecursivelyIfExists(lobbyDir.resolve("icon.png"));
        deleteRecursivelyIfExists(lobbyDir.resolve("level.dat_old"));
        deleteRecursivelyIfExists(lobbyDir.resolve("session.lock"));

        Path levelDataPath = lobbyDir.resolve("level.dat");
        if (Files.isRegularFile(levelDataPath)) {
            patchLevelDat(levelDataPath);
        }
    }

    private void patchLevelDat(Path levelDataPath) throws IOException {
        Tag parsed;
        try (var in = Files.newInputStream(levelDataPath)) {
            parsed = NbtIOHelper.read(in).tag();
        }

        if (!(parsed instanceof CompoundTag root)) return;

        if (!root.contains("Data", NBTConstants.TYPE_COMPOUND)) return;

        CompoundTag data = root.getCompound("Data");
        data.putString("LevelName", lobbyDir.getFileName().toString());

        Path tmpPath = levelDataPath.resolveSibling(levelDataPath.getFileName() + ".tmp");

        try {
            try (var out = Files.newOutputStream(tmpPath)) {
                NbtIOHelper.write(root, out);
            }

            Files.move(tmpPath, levelDataPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(tmpPath);
        }
    }
}
