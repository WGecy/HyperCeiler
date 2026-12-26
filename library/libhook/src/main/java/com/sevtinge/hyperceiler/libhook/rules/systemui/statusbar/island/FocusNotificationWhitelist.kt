/*
 * This file is part of HyperCeiler.
 *
 * HyperCeiler is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * Copyright (C) 2023-2026 HyperCeiler Contributions
 */
package com.sevtinge.hyperceiler.libhook.rules.systemui.statusbar.island

import android.os.Bundle
import com.sevtinge.hyperceiler.common.log.XposedLog
import com.sevtinge.hyperceiler.libhook.utils.api.DeviceHelper.System.isMoreHyperOSVersion
import io.github.lingqiqi5211.ezhooktool.core.findMethod
import io.github.lingqiqi5211.ezhooktool.core.loadClass
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.createHook
import io.github.lingqiqi5211.ezhooktool.xposed.dsl.getObjectField

/**
 * 解除焦点通知白名单限制（原 FocusNotifLyric.initLoader 中与歌词无关的通用能力）。
 *
 * 超级岛歌词本身已迁移到 HyperLyric 引擎，不再依赖自定义焦点通知；
 * 这里仅保留“允许全部应用发送焦点通知 / 自定义焦点通知”的白名单解锁。
 */
object FocusNotificationWhitelist {
    private const val TAG = "FocusNotificationWhitelist"

    fun initLoader(classLoader: ClassLoader) {
        runCatching {
            loadClass("miui.systemui.notification.NotificationSettingsManager", classLoader).findMethod { name("canShowFocus") }.createHook {
                // 允许全部应用发送焦点通知
                returnConstant(true)
            }
        }.onFailure {
            XposedLog.e(TAG, "canShowFocus failed, ${it.message}")
        }
        runCatching {
            loadClass("miui.systemui.notification.NotificationSettingsManager", classLoader).findMethod { name("canCustomFocus") }.createHook {
                // 允许全部应用发送自定义焦点通知
                returnConstant(true)
            }
        }.onFailure {
            XposedLog.e(TAG, "canCustomFocus failed, ${it.message}")
        }

        if (!isMoreHyperOSVersion(3f)) return
        runCatching {
            loadClass($$"miui.systemui.notification.auth.AuthManager$AuthServiceCallback$onAuthResult$1", classLoader).findMethod { name("invokeSuspend") }.createHook {
                before { param ->
                    val obj = param.thisObject
                    // 访问字段 $authBundle
                    val bundle = obj.getObjectField("\$authBundle") as Bundle
                    XposedLog.d(TAG, "authBundle result_code:${bundle.getInt("result_code", 114514)}")
                    bundle.putInt("result_code", 0)
                }
            }
        }.onFailure {
            XposedLog.e(TAG, "invokeSuspend failed, ${it.message}")
        }
    }
}
