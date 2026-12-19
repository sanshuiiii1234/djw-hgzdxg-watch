// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

import android.content.Context
import android.content.SharedPreferences
import java.io.File

/**
 * 容错读取 SharedPreferences。
 *
 * 升级中途被杀、存储空间写满或旧版本遗留，都可能把 `shared_prefs` 下的 XML 文件 写坏；
 * 一旦损坏，`getSharedPreferences` 会持续抛 RuntimeException，**同一份坏文件会让当前版本
 * 和降级回去的旧版本都在启动/初始化阶段崩溃**（只有卸载重装才能恢复）。
 * 这里捕获异常、删除损坏文件并重建空偏好；仍失败就退到独立备用文件名，保证功能可用。
 */
fun Context.safeSharedPreferences(name: String): SharedPreferences {
    val app = applicationContext
    return try {
        app.getSharedPreferences(name, Context.MODE_PRIVATE)
    } catch (_: Throwable) {
        runCatching {
            val dir = File(app.dataDir, "shared_prefs")
            File(dir, "$name.xml").delete()
            File(dir, "$name.xml.bak").delete()
        }
        runCatching { app.getSharedPreferences(name, Context.MODE_PRIVATE) }
            .getOrElse { app.getSharedPreferences("${name}_fallback", Context.MODE_PRIVATE) }
    }
}
