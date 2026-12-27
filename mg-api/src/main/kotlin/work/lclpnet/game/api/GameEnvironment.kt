package work.lclpnet.game.api

import work.lclpnet.activity.Activity
import work.lclpnet.kibu.cmd.impl.CommandStack
import work.lclpnet.kibu.hook.HookStack
import work.lclpnet.kibu.scheduler.util.SchedulerStack

interface GameEnvironment : GameContext {

    val hookStack: HookStack

    val commandStack: CommandStack

    val schedulerStack: SchedulerStack

    val worldFacade: LevelFacade

    val finisher: GameFinisher

    fun whenDone(action: Runnable)

    /**
     * Switches the current root activity.
     * Only one root activity may be active at a time.
     * Switching the activity will destroy the previous activity, e.g. the lobby activity or any other currently active activity.
     * @param activity The activity to make the new root activity.
     */
    fun switchRootActivity(activity: Activity)
}
