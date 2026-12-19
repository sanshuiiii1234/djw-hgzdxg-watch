package com.duanjuwu.watch.ui

import android.app.Activity
import android.util.Log
import androidx.lifecycle.LifecycleOwner
import androidx.wear.ambient.AmbientLifecycleObserver

/**
 * WearOS 环境模式（AOD）保护。
 *
 * 手表进入 AOD 时屏幕仍以低亮度常亮，播放器若继续刷新视频帧会烧屏且耗电。
 * 用 LifecycleObserver 接入，不需要改 Activity 继承关系；非 Wear 设备上不会回调。
 */
internal object WearAmbient {
    interface Callback {
        fun onEnterAmbient()
        fun onExitAmbient()
    }

    /**
     * 仅当设备真的带有 Wear 共享库时才接入环境模式。
     *
     * androidx.wear 1.3 的 AmbientLifecycleObserver 在构造时会调用
     * SharedLibraryVersion.verifySharedLibraryPresent()，找不到共享库直接抛
     * IllegalStateException。像 OPPO Watch 2 这类非 Wear OS 手表虽然报告了
     * android.hardware.type.watch，但没有 com.google.android.wearable 共享库，
     * 结果所有页面一创建就崩溃。这里先探测、再兜底捕获，失败时静默降级为无 AOD 保护。
     */
    fun install(activity: Activity, callback: Callback) {
        if (!hasWearableSharedLibrary()) return
        runCatching {
            val observer = AmbientLifecycleObserver(
                activity,
                object : AmbientLifecycleObserver.AmbientLifecycleCallback {
                    override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
                        callback.onEnterAmbient()
                    }

                    override fun onUpdateAmbient() = Unit

                    override fun onExitAmbient() {
                        callback.onExitAmbient()
                    }
                },
            )
            (activity as LifecycleOwner).lifecycle.addObserver(observer)
        }.onFailure {
            Log.w("WearAmbient", "ambient observer unavailable: ${it.message}")
        }
    }

    /** 探测 com.google.android.wearable 共享库是否可用（Wear OS 才有）。 */
    private fun hasWearableSharedLibrary(): Boolean = runCatching {
        // 与 androidx.wear 内部 verifySharedLibraryPresent 使用同一个探测类；
        // 共享库由系统按 <uses-library> 注入，能找到才算真正可用。
        Class.forName("com.google.android.wearable.compat.WearableActivityController")
        true
    }.getOrDefault(false)
}
