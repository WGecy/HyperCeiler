package com.lidesheng.hyperlyric.hook

import android.app.Application
import android.content.SharedPreferences
import com.lidesheng.hyperlyric.common.RootConstants
import com.lidesheng.hyperlyric.common.UIConstants
import com.lidesheng.hyperlyric.root.HookRuntimeContext
import com.lidesheng.hyperlyric.root.SystemUiEnhancementGate
import com.lidesheng.hyperlyric.root.utils.HookLogger
import io.github.libxposed.api.XposedModule
import java.util.Collections
import java.util.WeakHashMap

private const val TAG = "HyperLyricHookEntry"

/**
 * HyperCeiler integration entry for the vendored HyperLyric Super Island engine.
 *
 * Upstream 8.2 implements this as its own [XposedModule] (registered through HyperLyric's
 * java_init.list). A single APK only has one libxposed module entry, so this adapter keeps the
 * exact upstream installation pipeline while executing on HyperCeiler's [XposedModule] instance.
 * Preferences are supplied by HyperCeiler's adapter (see HyperLyricPrefsAdapter) instead of
 * HyperLyric's separate remote preference group.
 */
class HyperLyricHookEntry(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences,
) {
    companion object {
        @JvmStatic
        var instance: HyperLyricHookEntry? = null
            private set
    }

    private var systemUiClassLoader: ClassLoader? = null
    private var systemUiLoaded = false

    @Volatile
    private var lyricHooksInstalled = false
    private val knownPluginClassLoaders: MutableSet<ClassLoader> = Collections.synchronizedSet(
        Collections.newSetFromMap(WeakHashMap())
    )

    val prefs: SharedPreferences
        get() = prefsProvider()

    private val runtimeController: SystemUiRuntimeController by lazy {
        SystemUiRuntimeController(
            module = module,
            prefsProvider = { prefs },
            ensureLyricHooksInstalled = ::ensureLyricHooksInstalledIfNeeded
        )
    }

    /** Called from HyperCeiler's onModuleLoaded, before any target package is ready. */
    fun onModuleLoaded() {
        instance = this
        HookLogger.module = module
        HookRuntimeRegistry.activate(module)
        HookRuntimeContext.attach(module, { prefs }, HookRuntimeRegistry)
        HookLogger.i(
            TAG,
            "模块加载完成: ${com.lidesheng.hyperlyric.BuildConfig.VERSION_CODE}-${com.lidesheng.hyperlyric.BuildConfig.VERSION_NAME}"
        )
    }

    /** True once SystemUI hooks from this generation were installed; hot reload then needs a process restart. */
    fun hasHookedSystemUi(): Boolean = systemUiLoaded

    /** Called from HyperCeiler's onPackageReady for SystemUI and the SystemUI plugin package. */
    fun onPackageLoaded(packageName: String, defaultClassLoader: ClassLoader) {
        val processName = runCatching { Application.getProcessName() }.getOrNull() ?: ""
        if (processName.contains(":")) return

        when (packageName) {
            "com.android.systemui" -> {
                systemUiClassLoader = defaultClassLoader
                systemUiLoaded = true
                // 1. 媒体卡片与动态类加载器监听独立于歌词总开关，始终按自身配置安装
                SystemUiHookInstaller.installMediaCardHooks(module, defaultClassLoader, prefs)
                SystemUiHookInstaller.installClassLoaderHook(
                    module = module,
                    prefs = prefs,
                    hotReload = false,
                    onPluginClassLoader = ::recordPluginClassLoader
                )
                // 2. 歌词/超级岛相关 Hook 受歌词总开关门控
                if (SystemUiEnhancementGate.isLyricEnabled(prefs)) {
                    runtimeController.activeMode = prefs.getInt(
                        RootConstants.KEY_HOOK_LYRIC_MODE,
                        RootConstants.DEFAULT_HOOK_LYRIC_MODE
                    )
                    SystemUiHookInstaller.installLyricHooks(
                        module = module,
                        classLoader = defaultClassLoader,
                        prefs = prefs,
                        hotReload = false,
                        onApplicationCreate = ::handleApplicationCreate
                    )
                    lyricHooksInstalled = true
                } else {
                    runtimeController.ensureGatePrefListener()
                    HookLogger.i(TAG, "歌词总开关已关闭，跳过歌词功能注入")
                }
            }

            "miui.systemui.plugin" -> {
                recordPluginClassLoader(defaultClassLoader)
                SystemUiHookInstaller.installPluginMediaCardHooks(module, defaultClassLoader)
                if (SystemUiEnhancementGate.isLyricEnabled(prefs)) {
                    SystemUiHookInstaller.installPluginLyricHooks(module, defaultClassLoader)
                }
            }
        }
    }

    private fun recordPluginClassLoader(loader: ClassLoader) {
        if (!loader.javaClass.name.contains("BootClassLoader")) {
            knownPluginClassLoaders.add(loader)
        }
    }

    private fun handleApplicationCreate(app: Application) {
        if (!runtimeController.isInitializedFor(app)) {
            runtimeController.initialize(app, hotReload = false)
        }
    }

    private fun ensureLyricHooksInstalledIfNeeded() {
        if (!lyricHooksInstalled) {
            systemUiClassLoader?.let { cl ->
                SystemUiHookInstaller.installLyricHooks(
                    module = module,
                    classLoader = cl,
                    prefs = prefs,
                    hotReload = false,
                    onApplicationCreate = ::handleApplicationCreate
                )
                lyricHooksInstalled = true
            }
        }
        val plugins = synchronized(knownPluginClassLoaders) { knownPluginClassLoaders.toList() }
        plugins.forEach { pcl ->
            SystemUiHookInstaller.installPluginLyricHooks(module, pcl)
        }
    }
}
