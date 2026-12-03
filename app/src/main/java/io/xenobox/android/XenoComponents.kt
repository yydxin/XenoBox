package io.xenobox.android

import android.app.Activity
import android.app.Application
import android.os.Bundle
import io.xenobox.android.data.AppearanceRepository
import io.xenobox.android.data.NetworkRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class XenoComponents private constructor(application: Application) : Application.ActivityLifecycleCallbacks {
    val appearance = AppearanceRepository(application)
    val network = NetworkRepository(application)
    private val started = mutableSetOf<Activity>()
    private val mutableVisible = MutableStateFlow(false)
    val visible = mutableVisible.asStateFlow()

    init {
        application.registerActivityLifecycleCallbacks(this)
    }

    override fun onActivityStarted(activity: Activity) {
        started.add(activity)
        mutableVisible.value = true
    }

    override fun onActivityStopped(activity: Activity) {
        started.remove(activity)
        mutableVisible.value = started.isNotEmpty()
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit

    companion object {
        private var instance: XenoComponents? = null
        fun get(application: Application) = instance ?: XenoComponents(application).also { instance = it }
    }
}
