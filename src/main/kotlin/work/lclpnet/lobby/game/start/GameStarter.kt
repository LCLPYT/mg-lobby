package work.lclpnet.lobby.game.start

import net.fabricmc.fabric.api.networking.v1.PlayerLookup
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import work.lclpnet.activity.component.builtin.BuiltinComponents
import work.lclpnet.game.api.GameContext
import work.lclpnet.game.api.GameEnvironment
import work.lclpnet.game.api.start.GameStatusManager
import work.lclpnet.kibu.access.entity.ServerPlayerAccess
import work.lclpnet.kibu.hook.player.PlayerConnectionHooks
import work.lclpnet.kibu.hook.player.PlayerSpawnLocationCallback
import work.lclpnet.kibu.scheduler.Ticks
import work.lclpnet.kibu.translate.bossbar.BossBarProvider
import work.lclpnet.kibu.translate.bossbar.TranslatedBossBar
import work.lclpnet.kibu.translate.util.Partial
import work.lclpnet.lobby.LobbyMod
import work.lclpnet.lobby.activity.GameStartingActivity
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicBoolean
import java.util.function.BooleanSupplier
import java.util.function.Consumer
import java.util.function.UnaryOperator

class GameStarter(
    private val args: LobbyArgs,
    private val environment: GameEnvironment,
    private val condition: BooleanSupplier,
    private val onStart: Runnable,
    private val startingActivityPartial: Partial<GameStartingActivity?, GameStarter?>
) : GameStatusManager {

    private val gameStarting = AtomicBoolean(false)
    private val gameStarted = AtomicBoolean(false)
    private val conditionCheckInterval = Ticks.seconds(20)
    private var cannotStartMessage: ((ServerPlayer) -> Component)? = null
    private var bossBar: TranslatedBossBar? = null

    var isPaused: Boolean = false

    val isStarted: Boolean
        get() = gameStarted.get()

    override val context: GameContext
        get() = environment

    override fun setCannotStartMessage(messageFunction: ((ServerPlayer) -> Component)?) {
        this.cannotStartMessage = messageFunction
    }

    fun start() {
        val hooks = environment.hookStack
        hooks.push()

        PlayerSpawnLocationCallback.HOOK.registerWith(hooks) {
            if (it.isJoin) {
                updateGameStatus()
            }
        }

        PlayerConnectionHooks.QUIT.registerWith(hooks) {
            updateGameStatus()
        }

        updateGameStatus().thenRun {
            afterStatusUpdated()
        }

        val scheduler = environment.schedulerStack
        scheduler.push()

        val action = PeriodicConditionBroadcast(
            gameStarting,
            gameStarted,
            conditionCheckInterval,
        ) {
            periodicCheck()
        }

        scheduler.interval(action, 1, conditionCheckInterval.toLong())
    }

    fun finish() {
        gameStarting.set(false)

        if (gameStarted.get()) return

        gameStarted.set(true)

        hideBossBar()

        unload()

        onStart.run()
    }

    fun unload() {
        environment.hookStack.pop()
        environment.schedulerStack.pop()
    }

    fun destroy() {
        abortGameStart()
        hideBossBar()

        unload()
    }

    private fun periodicCheck() {
        updateGameStatus().thenRun { afterStatusUpdated() }
    }

    private fun afterStatusUpdated() {
        val cannotStartMessage = cannotStartMessage ?: return

        if (gameStarting.get() || gameStarted.get()) return

        for (player in PlayerLookup.all(environment.server)) {
            val text = cannotStartMessage(player)
            player.sendSystemMessage(text)

            ServerPlayerAccess.playSoundToPlayer(player, SoundEvents.CHICKEN_EGG, SoundSource.NEUTRAL, 0.4f, 1f)
        }
    }

    private fun updateGameStatus(): CompletableFuture<Void> = environment.server.submit {
        if (condition.asBoolean) {
            initGameStart()
        } else {
            abortGameStart()
            showBossBar()
        }
    }

    private fun initGameStart() {
        if (gameStarting.get()) return

        hideBossBar()

        val activity = startingActivityPartial.with(this)

        args.startChildActivity(activity)

        gameStarting.set(true)
    }

    private fun abortGameStart() {
        args.stopChildActivity()

        gameStarting.set(false)
    }

    private fun showBossBar() {
        if (bossBar == null) return

        bossBar!!.setVisible(true)

        PlayerLookup.all(environment.server)
            .forEach(Consumer { player: ServerPlayer? -> bossBar!!.addPlayer(player!!) })
    }

    private fun hideBossBar() {
        if (bossBar == null) return

        bossBar!!.setVisible(false)

        PlayerLookup.all(environment.server)
            .forEach(Consumer { player: ServerPlayer? -> bossBar!!.removePlayer(player!!) })
    }

    fun configureConditionBossBar(
        bossBarFactory: (BossBarProvider) -> TranslatedBossBar,
        action: (TranslatedBossBar) -> Unit,
    ) {
        hideBossBar()
        bossBar = null

        args.configureLobby { lobbyActivity ->
            val bossBars = lobbyActivity.component(BuiltinComponents.BOSS_BAR)
            val bossBar = bossBarFactory(bossBars).also { this.bossBar = it }
            bossBar.setVisible(false)
            bossBars.showOnJoin(bossBar)
            action(bossBar)
        }
    }

    override fun setCannotStartBossBarValue(value: Any?) {
        val translations = environment.translations
        val barId = LobbyMod.identifier("waiting_condition")

        configureConditionBossBar(
            bossBarFactory = { bossBarProvider ->
                translations.translateBossBar(
                    barId,
                    "lobby.game.waiting_boss_bar",
                    translations.translateText(environment.gameConfig.titleKey())
                        .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
                        .withStyle { it.withItalic(false) },
                    value,
                ).with(bossBarProvider)
            },
            action = { bar ->
                bar.formatted(ChatFormatting.YELLOW, ChatFormatting.ITALIC)
            },
        )
    }
}
