package work.lclpnet.lobby.activity

import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.future.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.fabricmc.fabric.api.networking.v1.PlayerLookup
import net.minecraft.ChatFormatting
import net.minecraft.commands.CommandPermissionLevels
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.ItemLore
import net.minecraft.world.item.component.TooltipDisplay
import net.minecraft.world.level.gamerules.GameRules
import org.slf4j.Logger
import work.lclpnet.activity.Activity
import work.lclpnet.activity.ComponentActivity
import work.lclpnet.activity.component.ComponentBundle
import work.lclpnet.activity.component.builtin.BuiltinComponents
import work.lclpnet.activity.manager.ActivityManager
import work.lclpnet.game.GameApiInit
import work.lclpnet.game.api.Game
import work.lclpnet.game.api.GameFactory
import work.lclpnet.game.api.start.GameStartArgs
import work.lclpnet.game.api.start.GameStartScope
import work.lclpnet.game.api.start.ItemReservationManager
import work.lclpnet.game.api.start.ItemReservationManager.Reservation
import work.lclpnet.game.impl.prot.MutableProtectionConfig
import work.lclpnet.game.impl.prot.ProtectionTypes
import work.lclpnet.game.util.ProtectorComponent
import work.lclpnet.game.util.ProtectorUtils
import work.lclpnet.game.util.ResetWorldModifier
import work.lclpnet.kibu.hook.HookRegistrar
import work.lclpnet.kibu.hook.player.PlayerConnectionHooks
import work.lclpnet.kibu.inv.item.ItemStackUtil
import work.lclpnet.kibu.inv.prompt.OptionPrompt
import work.lclpnet.kibu.inv.type.RestrictedInventory
import work.lclpnet.kibu.translate.Translations
import work.lclpnet.kibu.translate.util.ModTranslations
import work.lclpnet.lobby.LobbyMod
import work.lclpnet.lobby.api.LobbyManager
import work.lclpnet.lobby.cmd.EndCommand
import work.lclpnet.lobby.cmd.SetGameCommand
import work.lclpnet.lobby.decor.GeyserManager
import work.lclpnet.lobby.decor.KingOfLadder
import work.lclpnet.lobby.decor.greet.GreetingDisplay
import work.lclpnet.lobby.decor.jnr.JumpAndRun
import work.lclpnet.lobby.decor.maze.LobbyMazeCreator
import work.lclpnet.lobby.decor.seat.DefaultSeatProvider
import work.lclpnet.lobby.decor.seat.SeatHandler
import work.lclpnet.lobby.decor.ttt.TicTacToeManager
import work.lclpnet.lobby.event.JumpAndRunListener
import work.lclpnet.lobby.event.KingOfLadderListener
import work.lclpnet.lobby.event.LobbyListener
import work.lclpnet.lobby.event.TicTacToeListener
import work.lclpnet.lobby.game.FinishableGameEnvironment
import work.lclpnet.lobby.game.GameIconLoader
import work.lclpnet.lobby.game.LobbyGameStartOptions
import work.lclpnet.lobby.game.start.*
import work.lclpnet.lobby.service.SyncActivityManager
import work.lclpnet.lobby.util.LobbyGameContext
import work.lclpnet.lobby.util.LobbyPlayerStateManager
import work.lclpnet.lobby.util.ServerIconOverride
import work.lclpnet.pal.service.FormattingService
import work.lclpnet.translations.DefaultLanguageTranslator
import work.lclpnet.translations.loader.MultiTranslationLoader
import java.lang.Runnable
import java.util.*

/**
 * The lobby activity which is active during the lobby phase (i.e. when no game is active).
 */
class LobbyActivity(
    server: MinecraftServer,
    logger: Logger,
    private val lobbyManager: LobbyManager,
    private val translations: Translations,
    private val rootActivityManager: ActivityManager,
) : ComponentActivity(server, logger) {

    private val childActivity: ActivityManager = SyncActivityManager()
    private val configurator = LobbyGameConfigurator()
    private val gameIconLoader = GameIconLoader(logger)
    private val playerStateManager = LobbyPlayerStateManager()
    private val itemReservationManager = ScopedItemReservationManager()
    private val openGameSelectors = mutableMapOf<UUID, GameSelectorView>()
    private val gameRestoreListener = Runnable(::onGameRestored)

    private val scope = CoroutineScope(
        SupervisorJob()
            + server.asCoroutineDispatcher()
            + CoroutineExceptionHandler { _, err -> logger.error("Error while changing game", err) }
    )

    private lateinit var worldModifier: ResetWorldModifier

    private var gameStarter: GameStarter? = null
    private var kingOfLadder: KingOfLadder? = null
    private var ticTacToeManager: TicTacToeManager? = null

    private var gameItemReservationManager: ScopedItemReservationManager? = null
    private var gameSelectedActivity: Activity? = null
    private var gameChangerSlot: Reservation? = null

    /** The currently running game change, if any. */
    private var changeJob: Job? = null

    /** The game that [changeJob] is changing to. */
    private var changeTarget: Game? = null

    override fun registerComponents(components: ComponentBundle) {
        components
            .add(BuiltinComponents.HOOKS)
            .add(BuiltinComponents.SCHEDULER)
            .add(BuiltinComponents.COMMANDS)
            .add(BuiltinComponents.BOSS_BAR)
            .add(ProtectorComponent.KEY)
    }

    override fun start() {
        super.start()

        updateMotd(null)

        configurator.setActivity(this)

        val hooks = component(BuiltinComponents.HOOKS).hooks()
        val scheduler = component(BuiltinComponents.SCHEDULER).scheduler()
        val commands = component(BuiltinComponents.COMMANDS).commands()

        playerStateManager.init(hooks)

        val server = getServer()
        val level = lobbyManager.getLobbyLevel()
        val config = lobbyManager.getWorldConfig()

        val gameRules = level.gameRules
        gameRules.set(GameRules.SHOW_ADVANCEMENT_MESSAGES, false, server)

        for (player in PlayerLookup.all(server)) {
            lobbyManager.sendToLobby(player)
        }

        val worldModifier = ResetWorldModifier(level, hooks).also { this.worldModifier = it }

        hooks.registerHooks(LobbyListener(lobbyManager, scheduler, config))

        // generate maze
        LobbyMazeCreator(
            lobbyManager,
            logger,
            worldModifier,
            level,
        ).create()

        // init king of the ladder
        if (config.kingOfLadderGoal != null) {
            val kingOfLadder = KingOfLadder(level, config, translations).also { this.kingOfLadder = it }

            hooks.registerHooks(KingOfLadderListener(kingOfLadder))

            scheduler.interval(6) { ->
                kingOfLadder.tick()
            }
        }

        // init geysers
        if (config.geysers != null) {
            val geyserManager = GeyserManager(level, config)

            scheduler.interval(1) { ->
                geyserManager.tick()
            }
        }

        // jump and run
        if (config.jumpAndRunStart != null) {
            val jumpAndRun = JumpAndRun(level, config, worldModifier, scheduler, translations)
            hooks.registerHooks(JumpAndRunListener(jumpAndRun))
        }

        // init seat handler
        SeatHandler(worldModifier, DefaultSeatProvider.getInstance(), hooks).init()

        // tic-tac-toe
        val ticTacToeManager = TicTacToeManager(
            config,
            translations,
            scheduler,
            level,
            worldModifier
        ).also { this.ticTacToeManager = it }

        hooks.registerHooks(TicTacToeListener(ticTacToeManager))

        // protector
        component(ProtectorComponent.KEY).configure {
            configureProtection(it)
        }

        // game stuff
        val gameManager = lobbyManager.getGameManager()

        SetGameCommand(
            gameManager,
            { game -> requestChangeGame(game) },
            logger,
            translations,
        ).register(commands)

        requestChangeGame(gameManager.currentGame)

        gameManager.addStateChangeListener(gameRestoreListener)

        GreetingDisplay(config, worldModifier, level).show()

        level.waypointManager.breakAllConnections()

        initPlayerItems(hooks, level)
    }

    private fun updateMotd(game: Game?) {
        val config = lobbyManager.config

        if (!config.manageServerMotd) return

        if (game == null) {
            server.motd = config.motdIdle
            return
        }

        val lang = config.motdTranslationLanguage
        val titleKey = game.config.titleKey()

        val gameTitle = translations.translate(lang, titleKey)

        if (gameTitle == titleKey) {
            server.motd = config.motdIdle
            return
        }

        val motd = config.motdActiveGame

        server.motd = if ("%s" in motd) {
            motd.format(gameTitle)
        } else {
            motd
        }
    }

    private fun initPlayerItems(hooks: HookRegistrar, level: ServerLevel) {
        gameChangerSlot = itemReservationManager.reserve(8)

        PlayerConnectionHooks.JOIN.registerWith(hooks) { player ->
            giveItems(player)
        }

        PlayerLookup.level(level).forEach { player ->
            giveItems(player)
        }
    }

    private fun giveItems(player: ServerPlayer) {
        val state = playerStateManager.getOrCreate(player)

        val source = player.level().server.getProfilePermissions(player.nameAndId())

        if (!CommandPermissionLevels.LEVEL_GAMEMASTERS.check(source)) return

        val gameChangerSlot = gameChangerSlot ?: return
        val gameSlot = gameChangerSlot.slot

        player.inventory.setItem(gameSlot, getGameSelectorStack(player))

        state.setInteractable(gameSlot) { player ->
            openGameSelector(player)
        }
    }

    private fun getGameSelectorStack(player: ServerPlayer): ItemStack = ItemStack(Items.COMPASS).apply {
        set(
            DataComponents.ITEM_NAME,
            translations.translateText(player, "lobby.item.select_game")
                .withStyle(ChatFormatting.GOLD)
        )
    }

    private fun openGameSelector(player: ServerPlayer) {
        val games = lobbyManager.getGameManager().games.toList()
        val title = translations.translateText(player, "lobby.item.select_game")
        val currentGame = lobbyManager.getGameManager().currentGame

        val handle = OptionPrompt.openHandle(
            player,
            title,
            games,
        ) { game ->
            buildGameSelectorIcon(player, game, selected = game == currentGame)
        }

        val uuid = player.uuid

        synchronized(openGameSelectors) {
            openGameSelectors.put(uuid, GameSelectorView(player, handle.inventory(), games))
        }

        handle.future().whenComplete { selected, _ ->
            synchronized(openGameSelectors) {
                openGameSelectors.remove(uuid)
            }

            selected.ifPresent { game ->
                server.execute {
                    requestChangeGame(game)
                }
            }
        }
    }

    private fun buildGameSelectorIcon(player: ServerPlayer, game: Game, selected: Boolean): ItemStack {
        val icon = game.config.icon().copy()

        icon.set(
            DataComponents.ITEM_NAME, translations
                .translateText(player, game.config.titleKey())
                .withStyle(ChatFormatting.GREEN)
        )

        if (selected) {
            icon.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true)

            val existingLore = icon.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()
            val newLore = existingLore.toMutableList()

            if (existingLore.isNotEmpty()) {
                newLore.add(Component.empty())
            }

            newLore.add(translations.translateText(player, "mg-api.voting.selected").withStyle(ChatFormatting.AQUA))

            ItemStackUtil.setLore(icon, newLore)

            icon.set(
                DataComponents.TOOLTIP_DISPLAY,
                TooltipDisplay.DEFAULT.withHidden(DataComponents.ENCHANTMENTS, true)
            )
        }

        return icon
    }

    private fun refreshOpenGameSelectors() {
        val currentGame = lobbyManager.getGameManager().currentGame

        val views = synchronized(openGameSelectors) {
            if (openGameSelectors.isEmpty()) return

            openGameSelectors.values.toList()
        }

        for ((val viewer = player, val inventory, val games) in views) {
            var i = 0

            for (game in games) {
                inventory.setItem(i++, buildGameSelectorIcon(viewer, game, game == currentGame))
            }
        }
    }

    private data class GameSelectorView(
        val player: ServerPlayer,
        val inventory: RestrictedInventory,
        val games: List<Game>,
    )

    /**
     * Callback method that tries to change the game to the last played.
     * May be called from any thread.
     */
    private fun onGameRestored() = server.execute {
        // a game is already selected or about to be selected
        if (gameStarter != null || changeJob?.isActive == true) return@execute

        val game = lobbyManager.getGameManager().currentGame ?: chooseRandomGame()

        if (game == null) {
            logger.warn("Failed to auto-start: There are no games.")
            return@execute
        }

        requestChangeGame(game)
    }

    private fun chooseRandomGame(): Game? {
        return lobbyManager.getGameManager().games.randomOrNull()
    }

    /**
     * Requests a change to the given game.
     * If another change is still in progress, it is cancelled in favor of this one.
     */
    private fun requestChangeGame(game: Game?) {
        check(server.isSameThread) { "changeGame must be called on the server thread" }

        // when currently changing to the same game, abort
        if (changeJob?.isActive == true && changeTarget === game) return

        val previous = changeJob
        changeTarget = game

        changeJob = scope.launch {
            previous?.cancelAndJoin()

            changeGame(game)
        }
    }

    private suspend fun changeGame(game: Game?) {
        lobbyManager.getGameManager().setCurrentGame(game)

        refreshOpenGameSelectors()

        if (game == null) return

        // load phase: may be cancelled by a newer change request, thus must not have side effects
        val [factory, translations, serverIcon] = withContext(Dispatchers.IO) {
            val factory = game.createFactory()
            val translations = async { createGameTranslations(factory) }
            val icon = gameIconLoader.load(game.config)

            Triple(factory, translations.await(), icon)
        }

        // commit phase: back on the server thread (coroutine scope default dispatcher)
        // therefore, the commit is atomic and never runs after this activity was stopped.
        activateGame(game, factory, translations)

        if (lobbyManager.config.manageServerIcon) {
            ServerIconOverride.set(server, serverIcon)
        }

        updateMotd(game)
    }

    /**
     * Activates a game.
     * Called on the server thread.
     */
    private fun activateGame(game: Game, factory: GameFactory, translations: Translations) {
        val args = LobbyArgs(childActivity, configurator)
        val startScope = StartScope(server)

        gameItemReservationManager?.free()

        // the game start args will receive a subscope of the item reservations that is automatically freed when destroyed
        val itemManager = itemReservationManager.createSubScope()
        gameItemReservationManager = itemManager

        val waitingManager = createWaitingManager(game, translations)
        val startArgs = GameStartArgs(waitingManager, itemManager)

        val environment = FinishableGameEnvironment(
            server,
            logger,
            game.config,
            translations,
            rootActivityManager,
        )

        val starter = GameStarter(
            args,
            environment,
            condition = {
                game.canBePlayed(startScope)
            },
            onStart = {
                EndCommand(environment.finisher).register(environment.commandStack)
                factory.createInstance(environment).start()
            },
            startingActivityFactory = { gameStarter ->
                createGameStartingActivity(
                    game,
                    gameStarter,
                    translations,
                    waitingManager,
                    itemManager
                )
            }
        )

        val startingActivity = factory.createGameSelectedActivity(startArgs)

        gameStarter?.destroy()
        gameStarter = starter

        gameSelectedActivity?.stop()
        gameSelectedActivity = null

        game.configureStatusManager(starter)
        starter.start()

        playerStateManager.reset()

        for (player in PlayerLookup.all(server)) {
            player.inventory.clearContent()
            giveItems(player)
        }

        gameSelectedActivity = startingActivity
        startingActivity?.start()
    }

    private fun createGameStartingActivity(
        game: Game,
        starter: GameStarter,
        translations: Translations,
        waitingManager: LobbyGameStartOptions,
        itemManager: ItemReservationManager,
    ): GameStartingActivity {

        val startItemManager = GameStartItemManager(
            lobbyManager.getLobbyLevel(),
            itemManager,
            playerStateManager,
            translations
        ) {
            starter.finish()
        }

        return GameStartingActivity(
            server,
            logger,
            game,
            starter,
            translations,
            waitingManager,
            startItemManager,
        )
    }

    private fun createWaitingManager(game: Game, translations: Translations): LobbyGameStartOptions {
        val context = LobbyGameContext(server, game.config, translations)

        return LobbyGameStartOptions(context)
    }

    private suspend fun createGameTranslations(factory: GameFactory): Translations {
        val gameTranslationLoader = factory.createTranslationLoader()
            // game factory doesn't provide game translations, use lobby translations
            ?: return translations

        // the game provides a translation loader, load translations union
        val gameApiTranslationLoader = ModTranslations.assetTranslationLoader(GameApiInit.MOD_ID, logger)
        val lobbyTranslationLoader = ModTranslations.assetTranslationLoader(LobbyMod.ID, logger)

        val loader = MultiTranslationLoader()
        loader.addLoader(gameApiTranslationLoader)
        loader.addLoader(lobbyTranslationLoader)
        loader.addLoader(gameTranslationLoader)

        val translator = DefaultLanguageTranslator(loader)

        translator.reload().await()

        return Translations(translator)
    }

    override fun stop() {
        scope.cancel()

        super.stop()

        configurator.setActivity(null)

        worldModifier.undo()
        kingOfLadder?.reset()
        ticTacToeManager?.reset()
        childActivity.stop()
        gameSelectedActivity?.stop()

        for (player in PlayerLookup.all(server)) {
            player.inventory.clearContent()
        }

        val gameManager = lobbyManager.getGameManager()
        gameManager.removeStateChangeListener(gameRestoreListener)
    }

    private fun configureProtection(cfg: MutableProtectionConfig) {
        cfg.disallowAll()

        ProtectionTypes.USE_BLOCK.allow(cfg) { entity, pos ->
            entity is ServerPlayer
                && (ticTacToeManager?.isTableCenter(pos) ?: false)
                && (ticTacToeManager?.isPlaying(entity) ?: false)
        }

        ProtectorUtils.allowCreativeOperatorBypass(cfg)
    }

    private data class StartScope(val server: MinecraftServer) : GameStartScope {
        override val playerCount: Int get() = PlayerLookup.all(server).size
    }
}
