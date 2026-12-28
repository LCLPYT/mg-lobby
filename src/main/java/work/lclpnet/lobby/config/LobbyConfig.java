package work.lclpnet.lobby.config;

import org.json.JSONObject;
import work.lclpnet.config.json.JsonConfig;
import work.lclpnet.config.json.JsonConfigFactory;

import java.util.Optional;

public class LobbyConfig implements JsonConfig {

    public static final String DEFAULT_LOBBY_LEVEL_NAME = "lobby";
    public String lobbyLevelName = "lobby";
    public String lobbyWorldAsset = "lobby/end";
    public boolean disableSpawnProtection = true;
    public boolean manageServerIcon = true;
    public boolean manageServerMotd = true;
    public String motdTranslationLanguage = "en_us";
    public String motdIdle = "§2§lmg-lobby Minigames";
    public String motdActiveGame = "§2§lmg-lobby Minigames\n§aPlaying §b%s";

    public LobbyConfig() {}

    public LobbyConfig(JSONObject obj) {
        if (obj.has("lobby_level_name")) {
            this.lobbyLevelName = obj.getString("lobby_level_name");
        }

        if (obj.has("lobby_world_asset")) {
            this.lobbyWorldAsset = obj.getString("lobby_world_asset");
        }

        if (obj.has("disable_spawn_protection")) {
            this.disableSpawnProtection = obj.getBoolean("disable_spawn_protection");
        }

        if (obj.has("manage_server_icon")) {
            this.manageServerIcon = obj.getBoolean("manage_server_icon");
        }

        if (obj.has("manage_server_motd")) {
            this.manageServerMotd = obj.getBoolean("manage_server_motd");
        }

        if (obj.has("motd_translation_language")) {
            this.motdTranslationLanguage = obj.getString("motd_translation_language");
        }

        if (obj.has("motd_idle")) {
            this.motdIdle = obj.getString("motd_idle");
        }

        if (obj.has("motd_active_game")) {
            this.motdActiveGame = obj.getString("motd_active_game");
        }
    }

    @Override
    public JSONObject toJson() {
        JSONObject json = new JSONObject();

        json.put("lobby_world_asset", lobbyWorldAsset);
        json.put("lobby_level_name", lobbyLevelName);
        json.put("disable_spawn_protection", disableSpawnProtection);
        json.put("manage_server_icon", manageServerIcon);
        json.put("manage_server_motd", manageServerMotd);
        json.put("motd_translation_language", motdTranslationLanguage);
        json.put("motd_idle", motdIdle);
        json.put("motd_active_game", motdActiveGame);

        return json;
    }

    public String getSafeLobbyLevelName() {
        return Optional.ofNullable(lobbyLevelName).orElse(DEFAULT_LOBBY_LEVEL_NAME);
    }

    public static final JsonConfigFactory<LobbyConfig> FACTORY = new JsonConfigFactory<>() {
        @Override
        public LobbyConfig createDefaultConfig() {
            return new LobbyConfig();
        }

        @Override
        public LobbyConfig createConfig(JSONObject json) {
            return new LobbyConfig(json);
        }
    };
}
