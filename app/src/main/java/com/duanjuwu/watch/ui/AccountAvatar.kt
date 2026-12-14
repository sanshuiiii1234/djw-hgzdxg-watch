package com.duanjuwu.watch.ui

import android.widget.ImageView
import coil.load
import coil.transform.CircleCropTransformation
import com.duanjuwu.watch.R

/** 登录态用账号头像替换品牌占位；失败或未登录回落纯金镂空三角 [R.drawable.brand_triangle]。 */
internal fun ImageView.bindAccountAvatar(avatarUrl: String?) {
    val url = avatarUrl?.trim().orEmpty()
    val pad = (resources.displayMetrics.density * 7f).toInt()
    if (url.isEmpty()) {
        // 占位三角四周留白，避免顶到圆环边缘
        setPadding(pad, pad, pad, pad)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        setImageResource(R.drawable.brand_triangle)
        return
    }
    setPadding(0, 0, 0, 0)
    scaleType = ImageView.ScaleType.CENTER_CROP
    load(url) {
        placeholder(R.drawable.brand_triangle)
        error(R.drawable.brand_triangle)
        transformations(CircleCropTransformation())
    }
}
