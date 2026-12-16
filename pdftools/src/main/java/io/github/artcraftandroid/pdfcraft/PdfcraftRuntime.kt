package io.github.artcraftandroid.pdfcraft

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import io.github.artcraftandroid.pdfcraft.engine.Engine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/**
 * What pdfcraft kept in its Application class: the engine, loaded once per process on a background
 * thread. PurePdf only loads it when a tool is opened, so the reader never pays for it.
 */
object PdfcraftRuntime : ComponentCallbacks2 {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var started = false

    val engine: Deferred<Result<Engine>> by lazy { scope.async { runCatching { Engine.open() } } }

    /** The activity the tools run in, which Read aloud's notification goes back to. */
    var host: Class<out Activity> = ToolHostActivity::class.java
        private set

    fun start(activity: Activity) {
        host = activity.javaClass
        if (started) return
        started = true
        initText(activity)
        (activity.applicationContext as Application).registerComponentCallbacks(this)
        engine.start()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN && engine.isCompleted) {
            engine.getCompleted().getOrNull()?.trimMemory()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) = Unit

    @Deprecated("Deprecated in Android")
    override fun onLowMemory() = Unit
}

/** The tools' own FileProvider (a class of its own: a manifest may name each provider class once). */
class ToolsFileProvider : androidx.core.content.FileProvider()

