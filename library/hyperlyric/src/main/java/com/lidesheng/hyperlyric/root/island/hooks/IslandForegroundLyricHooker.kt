package com.lidesheng.hyperlyric.root.island.hooks

import android.os.Handler
import android.os.Looper
import com.lidesheng.hyperlyric.root.island.host.IslandProbeUtils
import com.lidesheng.hyperlyric.root.managedHook
import com.lidesheng.hyperlyric.root.utils.HookLogger
import io.github.libxposed.api.XposedInterface.Chain
import io.github.libxposed.api.XposedInterface.Hooker
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Method
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Keeps media islands - and therefore HyperLyric's injected lyric views - available while the
 * owning music app is in the foreground.
 *
 * HyperOS normally moves a media island into DynamicIslandState.AppExpanded as soon as its
 * package becomes the full-screen foreground activity. AppExpanded islands are not rendered,
 * which is why the lyric island only pops out after switching the music app to the background.
 */
internal object IslandForegroundLyricHooker {
    private const val TAG = "IslandForegroundLyricHooker"
    private const val WINDOW_VIEW_CLASS =
        "miui.systemui.dynamicisland.window.DynamicIslandWindowView"
    private const val CONTENT_VIEW_CLASS =
        "miui.systemui.dynamicisland.window.content.DynamicIslandContentView"
    private const val RESTORE_DELAY_MS = 32L

    private val loggedForegroundBypass = AtomicBoolean(false)
    private val loggedAppEnterBypass = AtomicBoolean(false)

    fun hook(module: XposedModule, classLoader: ClassLoader) {
        val windowViewClass = classLoader.loadClass(WINDOW_VIEW_CLASS)
        var installed = 0

        findMethod(windowViewClass, "shouldEnterAppOrMiniWindow") { method ->
            method.parameterTypes.size == 4 &&
                method.parameterTypes[0] == Boolean::class.javaPrimitiveType &&
                method.parameterTypes[1].name == CONTENT_VIEW_CLASS &&
                method.parameterTypes[2] == String::class.java &&
                method.parameterTypes[3] == Boolean::class.javaPrimitiveType
        }?.let { method ->
            method.isAccessible = true
            module.managedHook(
                executable = method,
                capability = "island.foreground_lyric.should_enter_app",
                hooker = ShouldEnterAppHook(),
            )
            installed++
        } ?: HookLogger.w(TAG, "未找到原生前台应用判断接口: shouldEnterAppOrMiniWindow")

        findMethod(windowViewClass, "appEnter") { method ->
            method.parameterTypes.size == 1 &&
                method.parameterTypes[0].name == CONTENT_VIEW_CLASS
        }?.let { method ->
            method.isAccessible = true
            module.managedHook(
                executable = method,
                capability = "island.foreground_lyric.app_enter",
                hooker = AppEnterHook(),
            )
            installed++
        } ?: HookLogger.w(TAG, "未找到原生前台应用进入接口: appEnter")

        // If the music app was already foregrounded before lyrics were ready (or before this
        // hook was installed), the native island can already sit in AppExpanded. Native updates
        // keep arriving while lyrics change, so use those updates as a recovery trigger.
        findMethod(windowViewClass, "updateDynamicIslandView") { method ->
            method.parameterTypes.size == 3 &&
                method.parameterTypes[0].name.endsWith(".DynamicIslandData") &&
                method.parameterTypes[1] == Boolean::class.javaPrimitiveType &&
                method.parameterTypes[2] == Boolean::class.javaPrimitiveType
        }?.let { method ->
            method.isAccessible = true
            module.managedHook(
                executable = method,
                capability = "island.foreground_lyric.update_restore",
                hooker = UpdateRestoreHook(),
            )
            installed++
        }

        if (installed == 0) {
            HookLogger.w(TAG, "音乐应用前台显示歌词岛 Hook 未安装")
        } else {
            HookLogger.d(TAG, "音乐应用前台显示歌词岛 Hook 已安装: count=$installed")
        }
    }

    private fun findMethod(
        type: Class<*>,
        name: String,
        matches: (Method) -> Boolean,
    ): Method? {
        var current: Class<*>? = type
        while (current != null) {
            current.declaredMethods.firstOrNull { it.name == name && matches(it) }?.let { return it }
            current = current.superclass
        }
        return null
    }

    private class ShouldEnterAppHook : Hooker {
        override fun intercept(chain: Chain): Any? {
            val inFullScreenApp = chain.args.getOrNull(0) as? Boolean ?: false
            val inMiniWindow = chain.args.getOrNull(3) as? Boolean ?: false
            val contentView = chain.args.getOrNull(1)
            if (inFullScreenApp && !inMiniWindow && isForegroundLyricIsland(contentView)) {
                if (loggedForegroundBypass.compareAndSet(false, true)) {
                    HookLogger.d(TAG, "音乐应用处于前台，保留歌词媒体岛的正常显示")
                }
                // Return false so the caller keeps going through native AddDynamicIslandView
                // instead of moving the media island into the invisible AppExpanded state.
                return false
            }
            return chain.proceed()
        }
    }

    private class AppEnterHook : Hooker {
        override fun intercept(chain: Chain): Any? {
            val contentView = chain.args.getOrNull(0)
            if (isForegroundLyricIsland(contentView)) {
                if (loggedAppEnterBypass.compareAndSet(false, true)) {
                    HookLogger.d(TAG, "忽略音乐应用进入前台时的歌词媒体岛隐藏事件")
                }
                // Other native paths (launcher app-open animation, safeguards, etc.) dispatch
                // EnterApp directly. Swallow only those that target the media island.
                return null
            }
            return chain.proceed()
        }
    }

    private class UpdateRestoreHook : Hooker {
        override fun intercept(chain: Chain): Any? {
            val result = chain.proceed()
            val windowView = chain.thisObject ?: return result
            val data = chain.args.getOrNull(0)
            if (isEligibleData(data)) {
                scheduleRestore(windowView, data)
            }
            return result
        }
    }

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val pendingRestores = WeakHashMap<Any, String>()
    private val appExitMethods = mutableMapOf<Class<*>, Method>()

    private fun scheduleRestore(windowView: Any, data: Any?) {
        val key = callNoArg(data, "getKey") as? String ?: return
        synchronized(pendingRestores) { pendingRestores[windowView] = key }
        mainHandler.postDelayed({
            val pendingKey = synchronized(pendingRestores) {
                if (pendingRestores[windowView] == key) pendingRestores.remove(windowView) else null
            } ?: return@postDelayed
            runCatching { restoreIfAppExpanded(windowView, pendingKey) }
                .onFailure { error ->
                    HookLogger.w(TAG, "恢复前台歌词岛失败: keyHash=${pendingKey.hashCode()}", error)
                }
        }, RESTORE_DELAY_MS)
    }

    private fun restoreIfAppExpanded(windowView: Any, key: String) {
        val contentView = callMethod(windowView, "getViewFromList", String::class.java, key) ?: return
        val stateName = callNoArg(contentView, "getState")?.javaClass?.simpleName ?: return
        if (stateName != "AppExpanded" && stateName != "SubAppExpanded") return
        val data = IslandProbeUtils.getCurrentIslandData(contentView)
        if (!isEligibleData(data)) return
        val appExit = synchronized(appExitMethods) {
            appExitMethods[windowView.javaClass] ?: windowView.javaClass.methods.firstOrNull { method ->
                method.name == "appExit" &&
                    method.parameterTypes.size == 1 &&
                    method.parameterTypes[0].isInstance(contentView)
            }?.apply { isAccessible = true }?.also { appExitMethods[windowView.javaClass] = it }
        } ?: return
        appExit.invoke(windowView, contentView)
        HookLogger.d(TAG, "已将前台歌词媒体岛从 AppExpanded 恢复到正常显示: keyHash=${key.hashCode()}")
    }

    private fun isForegroundLyricIsland(contentView: Any?): Boolean {
        val data = IslandProbeUtils.getCurrentIslandData(contentView)
        return isEligibleData(data)
    }

    private fun isEligibleData(data: Any?): Boolean {
        if (data == null) return false
        if (!IslandProbeUtils.isSuperIslandEnabled()) return false
        return IslandProbeUtils.isMediaIsland(data)
    }

    private fun callNoArg(target: Any?, name: String): Any? {
        target ?: return null
        return runCatching {
            target.javaClass.methods.firstOrNull {
                it.name == name && it.parameterTypes.isEmpty()
            }?.apply { isAccessible = true }?.invoke(target)
        }.getOrNull()
    }

    private fun callMethod(target: Any, name: String, parameterType: Class<*>, argument: Any): Any? {
        return runCatching {
            target.javaClass.methods.firstOrNull {
                it.name == name &&
                    it.parameterTypes.size == 1 &&
                    it.parameterTypes[0] == parameterType
            }?.apply { isAccessible = true }?.invoke(target, argument)
        }.getOrNull()
    }
}
