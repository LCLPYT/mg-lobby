package work.lclpnet.lobby.activity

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
import org.jetbrains.annotations.Blocking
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
import work.lclpnet.lobby.game.LobbyGameStartOptions
import work.lclpnet.lobby.game.start.*
import work.lclpnet.lobby.service.SyncActivityManager
import work.lclpnet.lobby.util.LobbyGameContext
import work.lclpnet.lobby.util.LobbyPlayerStateManager
import work.lclpnet.translations.DefaultLanguageTranslator
import work.lclpnet.translations.loader.MultiTranslationLoader
import java.util.*
import java.util.concurrent.CompletableFuture
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.Volatile

class LobbyActivity(
    server: MinecraftServer,
    logger: Logger,
    private val lobbyManager: LobbyManager,
    private val translations: Translations,
    private val rootActivityManager: ActivityManager,
) : ComponentActivity(server, logger) {

    private val childActivity: ActivityManager = SyncActivityManager()
    private val configurator = LobbyGameConfigurator()
    private val gameLock = ReentrantLock()
    private val playerStateManager = LobbyPlayerStateManager()
    private val itemReservationManager = ScopedItemReservationManager()
    private val openGameSelectors = mutableMapOf<UUID, GameSelectorView>()
    private val gameRestoreListener = Runnable(::onGameRestored)

    private var gameStarter: GameStarter? = null
    private var worldModifier: ResetWorldModifier? = null
    private var kingOfLadder: KingOfLadder? = null
    private var ticTacToeManager: TicTacToeManager? = null

    @Volatile
    private var gameItemReservationManager: ScopedItemReservationManager? = null
    private var gameSelectedActivity: Activity? = null

    @Volatile
    private var changeInProgress = false

    @Volatile
    private var changingToGame: Game? = null
    private var gameChangerSlot: Reservation? = null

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
            { game -> changeGame(game) },
            logger,
            translations,
        ).register(commands)

        changeGame(gameManager.currentGame)

        gameManager.addStateChangeListener(gameRestoreListener)

        GreetingDisplay(config, worldModifier, level).show()

        level.waypointManager.breakAllConnections()

        initPlayerItems(hooks, level)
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
                    changeGame(game)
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

    @JvmRecord
    private data class GameSelectorView(
        val player: ServerPlayer,
        val inventory: RestrictedInventory,
        val games: List<Game>,
    )

    /**
     * Callback method that tries to change the game to the last played.
     */
    private fun onGameRestored() {
        if (gameStarter != null) return

        var game = lobbyManager.getGameManager().currentGame

        if (game == null) {
            game = chooseRandomGame()

            if (game == null) {
                logger.warn("Failed to auto-start: There are no games.")
                return
            }
        }

        val nextGame = game

        server.execute {
            changeGame(nextGame)
        }
    }

    private fun chooseRandomGame(): Game? {
        return lobbyManager.getGameManager().games.randomOrNull()
    }

    private fun changeGame(game: Game?) {
        // when currently changing to the same game, abort
        synchronized(this) {
            if (changeInProgress && changingToGame === game) return
            changingToGame = game
            changeInProgress = true
        }

        // dispatch game change process in another thread to prevent server thread blocking
        Thread.startVirtualThread {
            // ensure atomic
            gameLock.lock()
            try {
                changeAtomicAsync(game)
            } catch (err: Throwable) {
                logger.error("Error while changing game", err)
            } finally {
                gameLock.unlock()
            }
        }
    }

    @Blocking
    private fun changeAtomicAsync(game: Game?) {
        lobbyManager.getGameManager().setCurrentGame(game)

        server.execute {
            refreshOpenGameSelectors()
        }

        if (game == null) return

        val args = LobbyArgs(childActivity, configurator)
        val scope = StartScope(server)

        gameItemReservationManager?.free()

        // the game start args will receive a subscope of the item reservations that is automatically freed when destroyed
        val itemManager = itemReservationManager.createSubScope()
        gameItemReservationManager = itemManager

        val factory = game.createFactory()

        val translations = createGameTranslations(factory).join()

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
                game.canBePlayed(scope)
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

        // make sure to activate the game on the server thread
        server.submit {
            activateGameOnServerThread(game, starter, factory, startArgs)
        }.join()

        synchronized(this) {
            changingToGame = null
            changeInProgress = false
        }
    }

    private fun activateGameOnServerThread(
        game: Game,
        starter: GameStarter,
        factory: GameFactory,
        startArgs: GameStartArgs,
    ) {
        val startingActivity = factory.createGameSelectedActivity(startArgs)

        synchronized(this) {
            gameStarter?.destroy()
            gameStarter = starter

            gameSelectedActivity?.stop()
            gameSelectedActivity = null

            game.configureStatusManager(starter)
            starter.start()
        }

        playerStateManager.reset()

        for (player in PlayerLookup.all(server)) {
            player.inventory.clearContent()
            giveItems(player)
        }

        synchronized(this) {
            gameSelectedActivity = startingActivity
            startingActivity?.start()
        }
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

    private fun createGameTranslations(factory: GameFactory): CompletableFuture<Translations> {
        val gameTranslationLoader = factory.createTranslationLoader()
            // game factory doesn't provide game translations, use lobby translations
            ?: return CompletableFuture.completedFuture(this.translations)

        // the game provides a translation loader, load translations union
        val gameApiTranslationLoader = ModTranslations.assetTranslationLoader(GameApiInit.MOD_ID, logger)
        val lobbyTranslationLoader = ModTranslations.assetTranslationLoader(LobbyMod.ID, logger)

        val loader = MultiTranslationLoader()
        loader.addLoader(gameApiTranslationLoader)
        loader.addLoader(lobbyTranslationLoader)
        loader.addLoader(gameTranslationLoader)

        val translator = DefaultLanguageTranslator(loader)

        // make sure the translations are loaded
        return translator.reload().thenApply { _ -> Translations(translator) }
    }

    override fun stop() {
        super.stop()

        configurator.setActivity(null)

        worldModifier!!.undo()
        kingOfLadder?.reset()
        ticTacToeManager?.reset()
        childActivity.stop()
        gameSelectedActivity?.stop()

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
