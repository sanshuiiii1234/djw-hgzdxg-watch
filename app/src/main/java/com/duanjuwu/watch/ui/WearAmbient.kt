package com.duanjuwu.watch.ui

import android.app.Activity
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

    fun install(activity: Activity, callback: Callback) {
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
    }
}
