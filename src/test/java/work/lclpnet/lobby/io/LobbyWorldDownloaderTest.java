package work.lclpnet.lobby.io;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import work.lclpnet.kibu.jnbt.CompoundTag;
import work.lclpnet.kibu.jnbt.Tag;
import work.lclpnet.kibu.jnbt.io.NbtIOHelper;
import work.lclpnet.lobby.config.ConfigAccess;
import work.lclpnet.lobby.config.LobbyConfig;
import work.lclpnet.lobby.config.LobbyWorldConfig;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class LobbyWorldDownloaderTest {

    private static final String LOBBY_ASSET = "lobby/test";
    private static final Path TEST_ARCHIVE = Path.of("src", "test", "resources", "directory.tar.gz");
    private static final Logger logger = LoggerFactory.getLogger(LobbyWorldDownloaderTest.class);

    @TempDir
    Path tmp;

    private Path repoDir;
    private Path assetsConfig;
    private Path lobbyDir;

    @BeforeAll
    public static void setup() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setupRepo() throws IOException {
        repoDir = Files.createDirectory(tmp.resolve("repo"));
        lobbyDir = tmp.resolve("lobby");
        assetsConfig = tmp.resolve("config").resolve("assets.yml");

        Files.createDirectories(assetsConfig.getParent());
        Files.writeString(assetsConfig, """
            version: 1
            repositories:
              - id: test
                uri: "%s"
            """.formatted(repoDir.toAbsolutePath()), StandardCharsets.UTF_8);
    }

    @Test
    void testRenewLobbyEmpty() throws IOException {
        publishLobby(LOBBY_ASSET, "world.tar.gz", Files.readAllBytes(TEST_ARCHIVE));
        assertFalse(Files.exists(lobbyDir));

        downloader(LOBBY_ASSET).renewWorld();

        assertIsTestContent(lobbyDir);
    }

    @Test
    void testRenewLobbyExisting() throws IOException {
        publishLobby(LOBBY_ASSET, "world.tar.gz", Files.readAllBytes(TEST_ARCHIVE));
        Path nestedDir = populateJunk();

        downloader(LOBBY_ASSET).renewWorld();

        // the junk content was replaced
        assertFalse(Files.exists(nestedDir));
        assertIsTestContent(lobbyDir);
    }

    @Test
    void testRenewLobbyKeepsExistingWhenAssetMissing() throws IOException {
        publishLobby(LOBBY_ASSET, "world.tar.gz", Files.readAllBytes(TEST_ARCHIVE));
        populateJunk();

        downloader("lobby/missing").renewWorld();

        assertIsJunkContent(lobbyDir);
    }

    @Test
    void testRenewLobbyKeepsExistingWhenArchiveInvalid() throws IOException {
        publishLobby(LOBBY_ASSET, "world.tar.gz", "not an archive".getBytes(StandardCharsets.UTF_8));
        populateJunk();

        downloader(LOBBY_ASSET).renewWorld();

        assertIsJunkContent(lobbyDir);
    }

    @Test
    void testRenewLobbyKeepsExistingWhenRepoUnreachable() throws IOException {
        Files.writeString(assetsConfig, """
            version: 1
            repositories:
              - id: test
                uri: "%s"
            """.formatted(tmp.resolve("does_not_exist").toAbsolutePath()), StandardCharsets.UTF_8);
        populateJunk();

        downloader(LOBBY_ASSET).renewWorld();

        assertIsJunkContent(lobbyDir);
    }

    @Test
    void testRenewLobbyPatchesWorld() throws IOException {
        CompoundTag data = new CompoundTag();
        data.putString("LevelName", "Original Name");
        data.putInt("DataVersion", 1234);

        CompoundTag root = new CompoundTag();
        root.put("Data", data);

        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("world/level.dat", NbtIOHelper.toArray(root));
        entries.put("world/level.dat_old", new byte[] {1});
        entries.put("world/session.lock", new byte[] {1});
        entries.put("world/icon.png", new byte[] {1});
        entries.put("world/players/data/someone.dat", new byte[] {1});
        entries.put("world/region/r.0.0.mca", "region".getBytes(StandardCharsets.UTF_8));

        publishLobby(LOBBY_ASSET, "world.zip", zip(entries));

        downloader(LOBBY_ASSET).renewWorld();

        assertFalse(Files.exists(lobbyDir.resolve("level.dat_old")));
        assertFalse(Files.exists(lobbyDir.resolve("session.lock")));
        assertFalse(Files.exists(lobbyDir.resolve("icon.png")));
        assertFalse(Files.exists(lobbyDir.resolve("players")));
        assertFalse(Files.exists(lobbyDir.resolve("level.dat.tmp")));
        assertEquals("region", Files.readString(lobbyDir.resolve("region").resolve("r.0.0.mca")));

        Tag parsed;
        try (InputStream in = Files.newInputStream(lobbyDir.resolve("level.dat"))) {
            parsed = NbtIOHelper.read(in).tag();
        }

        CompoundTag patchedData = assertInstanceOf(CompoundTag.class, parsed).getCompound("Data");
        assertEquals(lobbyDir.getFileName().toString(), patchedData.getString("LevelName"));
        assertEquals(1234, patchedData.getInt("DataVersion"));
    }

    private LobbyWorldDownloader downloader(String lobbyAsset) {
        return new LobbyWorldDownloader(lobbyDir, assetsConfig, configAccess(lobbyAsset), logger);
    }

    /**
     * Publish version 1 of a lobby map asset in the local test repository.
     */
    private void publishLobby(String asset, String sourceName, byte[] archive) throws IOException {
        Path assetDir = repoDir.resolve(asset);
        Path versionDir = Files.createDirectories(assetDir.resolve("@1"));

        Files.writeString(assetDir.resolve("asset.yml"), """
            versions:
              - id: 1
            """, StandardCharsets.UTF_8);

        Files.writeString(versionDir.resolve("map.yml"), """
            name: Test Lobby
            source: %s
            """.formatted(sourceName), StandardCharsets.UTF_8);

        Files.write(versionDir.resolve(sourceName), archive);
    }

    /**
     * Populate the lobby dir with some junk.
     * @return The nested junk directory.
     */
    private Path populateJunk() throws IOException {
        Path nestedDir = Files.createDirectories(lobbyDir.resolve("test"));
        Files.writeString(lobbyDir.resolve("test.txt"), "Hello World", StandardCharsets.UTF_8);
        Files.writeString(nestedDir.resolve("foo.txt"), "Foo bar baz", StandardCharsets.UTF_8);
        return nestedDir;
    }

    private static void assertIsJunkContent(Path dir) throws IOException {
        assertEquals("Hello World", Files.readString(dir.resolve("test.txt")));
        assertEquals("Foo bar baz", Files.readString(dir.resolve("test").resolve("foo.txt")));

        try (var files = Files.walk(dir)) {
            assertEquals(4, files.count());
        }
    }

    public static void assertIsTestContent(Path dst) throws IOException {
        List<Path> checks = List.of(
                dst.resolve("bar.json"),
                dst.resolve("foo.txt"),
                dst.resolve("nested"),
                dst.resolve("nested").resolve("baz.yml"),
                dst.resolve("nested").resolve("further_nested"),
                dst.resolve("nested").resolve("further_nested").resolve("hello_world.md")
        );

        checks.forEach(path -> assertTrue(Files.exists(path), () -> "Missing " + path));

        try (var files = Files.walk(dst)) {
            assertEquals(7, files.count());
        }
    }

    private static byte[] zip(Map<String, byte[]> entries) throws IOException {
        var out = new ByteArrayOutputStream();

        try (var zip = new ZipOutputStream(out)) {
            for (var entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue());
                zip.closeEntry();
            }
        }

        return out.toByteArray();
    }

    private static ConfigAccess configAccess(String lobbyAsset) {
        return new ConfigAccess() {
            @NotNull
            @Override
            public LobbyConfig getConfig() {
                LobbyConfig lobbyConfig = new LobbyConfig();
                lobbyConfig.lobbyWorldAsset = lobbyAsset;
                return lobbyConfig;
            }

            @NotNull
            @Override
            public LobbyWorldConfig getWorldConfig() {
                throw new AssertionError();
            }
        };
    }
}
