// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.app.Activity
import android.content.Context
import android.util.SparseBooleanArray
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.AbsListView
import android.widget.ListAdapter
import android.widget.ListView
import android.widget.TextView
import android.widget.WrapperListAdapter
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import com.duanjuwu.watch.R

/**
 * 手表深色弹窗：统一 Builder / 近全宽展示，并在列表适配器层强制浅色字，
 * 避免个别 ROM 忽略 theme 的 textColorAlertDialogListItem（黑底黑字）。
 *
 * 包装 adapter 时必须保留 ListView 的单选/多选勾选态，否则设置项打开后右侧空圈。
 */
object WatchAlertDialogs {
    /**
     * 弹窗玻璃的底色加实量：把页面卡片的通透底色（约 30% 不透明）抬到约 70%，
     * 兼顾「仍是玻璃、能透出背景」与「正文清晰可读」。
     */
    private const val DIALOG_ALPHA_BOOST = 100

    fun builder(context: Context): AlertDialog.Builder =
        AlertDialog.Builder(context, R.style.Theme_HongguoWatch_AlertDialog)

    /**
     * 展示手表弹窗：近全宽、深色底、按钮非全大写，并对 list/single/multi 列表项钉白字。
     * 不覆盖调用方已设置的 [AlertDialog.setOnShowListener]。
     */
    fun show(activity: Activity, dialog: AlertDialog): AlertDialog {
        dialog.show()
        dialog.window?.let { window ->
            window.setLayout(
                WatchUi.dialogContentWidthPx(activity),
                WindowManager.LayoutParams.WRAP_CONTENT,
            )
            // 2.22.5-beta：玻璃风格下 window 背景置透明，真正的玻璃挂到 decorView；
            // 并在布局完成后递归清掉内部容器自带的实色背景（?attr/colorBackground），
            // 否则 MaterialComponents 的内容面板会盖在玻璃之上，弹窗仍是实心黑。
            if (PersonalGlassMode.glassEnabled) {
                window.setBackgroundDrawable(
                    android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT),
                )
                // 2.22.11-beta：关掉系统 dim。AlertDialog 默认带 FLAG_DIM_BEHIND，
                // 会把弹窗背后的照片整体压暗约 60%——玻璃本身已经是半透明遮罩，
                // 再叠一层 dim 后透出来的就是一片暗色，看起来「玻璃没生效、还是黑的」。
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                window.setDimAmount(0f)
            } else {
                window.setBackgroundDrawableResource(R.drawable.bg_alert_dialog)
            }
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isAllCaps = false
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.isAllCaps = false
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.isAllCaps = false
        ensureListContrast(dialog)
        dialog.listView?.post { ensureListContrast(dialog) }
        // 弹窗从略小放大淡入，和页内卡片 / 面板的手感统一
        val decor = dialog.window?.decorView
        // 2.22.11-beta：玻璃挂载与清实色面板改为「同步先跑 + 布局后 + 延迟兜底」三次施加。
        // 原先只靠 decor.post，实测部分 ROM 上 post 落在首帧绘制之后，用户看到的第一帧
        // 仍是实心黑面板（反馈「点开后还是黑的」）。
        fun applyDialogGlass() {
            if (decor == null) return
            if (PersonalGlassMode.glassEnabled) {
                // 2.22.13-beta：弹窗玻璃加实。用户反馈「弹窗提示太过透明、不好看清」——
                // 页面卡片用的通透玻璃（底色 alpha 约 30%）承载正文时对比度不够。
                // alphaBoost=100 把底色抬到约 70% 不透明：仍能隐约透出背景，
                // 但文字清晰可读。对所有走本入口的弹窗统一生效。
                decor.applyGlassStyle(12f, R.drawable.bg_alert_dialog, alphaBoost = DIALOG_ALPHA_BOOST)
                clearOpaquePanelBackgrounds(decor)
                // 2.22.9-beta：弹窗内的文字/图标/按钮此前从未走白化链路（用户反馈
                // 「黄色没变白」的一部分），这里对弹窗视图树补一次强制白色半透明前景；
                // 列表行由 ensureListContrast 处理，这里覆盖标题/按钮/自定义 View 等。
                GlassForeground.applyFrosted(decor, true, 1f)
                GlassForeground.applyRippleFeedback(decor, true)
                // 2.22.24-beta：弹窗内滚动列表的边缘发光同样改半透明白。
                GlassForeground.applyEdgeGlowFeedback(decor, true)
                // 2.22.25-beta：弹窗内若含转圈加载圈同样改白。
                GlassForeground.applyProgressFeedback(decor, true)
                // 2.22.13-beta：弹窗里的滑块 / 开关 / 单选圈同样去金黄，改灰色半透明。
                GlassForeground.applyAccentControls(decor, true)
                // 弹窗内的金黄实心块/按钮（如筛选确认）同样整体替换成半透明白玻璃。
                decor.applyGlassChips(
                    listOf(
                        R.drawable.bg_play_now,
                        R.drawable.bg_history_filter_confirm,
                        R.drawable.bg_history_filter_chip,
                    ),
                    8f,
                )
                // 标题/列表项在 ensureListContrast 里被钉成 text_primary（不透明白），
                // 这里再补一次 frosted 覆盖，确保统一半透明。
                dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.let { GlassForeground.applyFrosted(it, true, 1f) }
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.let { GlassForeground.applyFrosted(it, true, 1f) }
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.let { GlassForeground.applyFrosted(it, true, 1f) }
                // 2.22.12-beta：ListView 滚动 / 数据变化时新 inflate 出来的行同样要清实色背景。
                dialog.listView?.let { list ->
                    val listener = object : ViewGroup.OnHierarchyChangeListener {
                        override fun onChildViewAdded(parent: View?, child: View?) {
                            child?.let { clearOpaquePanelBackgrounds(it) }
                        }

                        override fun onChildViewRemoved(parent: View?, child: View?) = Unit
                    }
                    if (list.getTag(R.id.tag_chip_list_hooked) != true) {
                        list.setTag(R.id.tag_chip_list_hooked, true)
                        list.setOnHierarchyChangeListener(listener)
                    }
                }
            }
        }
        applyDialogGlass()
        decor?.post {
            applyDialogGlass()
            WatchMotion.popIn(decor, fromScale = 0.92f, durationMs = WatchMotion.sheetEnterDuration())
        }
        decor?.postDelayed({ applyDialogGlass() }, 240L)
        return dialog
    }

    /**
     * 玻璃弹窗：递归清掉 decorView 整棵视图树里「所有」的实色背景，让 decorView 的玻璃透出后面画面。
     *
     * 2.22.12-beta 根因修复：此前只处理 ViewGroup（`if (view !is ViewGroup) return`），
     * 但弹窗主题 `Theme.HongguoWatch.AlertDialog` 里有 `android:background=@color/bg_elevated`，
     * **这个主题属性会让树里每一个没有显式背景的叶子 View（标题 TextView、列表行 TextView 等）
     * 也拿到一份实心黑底**——所以用户截图里弹窗标题与列表项仍是一块块黑（2.22.10/2.22.11
     * 连续两版「弹窗还是黑的」的真凶）。现在叶子也一起清。
     *
     * 2.22.10-beta 根因修复：旧实现靠 `opaquePanelAlpha` 逐类型判定，但内容面板背景是
     * **MaterialShapeDrawable**，落在 `else -> 0` 保守分支 → 从未被清掉。现在玻璃风格下改为
     * **白名单保留**：只保留 selector / ripple（点击反馈）与自己的玻璃，其余一律清空。
     */
    private fun clearOpaquePanelBackgrounds(view: View) {
        val bg = view.background
        if (bg != null && shouldClearPanelBackground(bg)) {
            view.background = null
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                clearOpaquePanelBackgrounds(view.getChildAt(i))
            }
        }
    }

    /**
     * 玻璃风格下这个容器背景是否该清掉。
     *
     * 白名单保留（返回 false）：
     *  - 自己的玻璃 Drawable（decorView 上的玻璃、清过的块）；
     *  - selector / ripple：列表行与按钮的点击反馈，清掉会丢失按压态。
     * 其余一律清掉（返回 true）——包括 MaterialShapeDrawable、GradientDrawable、
     * ColorDrawable、Inset/Layer 包装的实色面板。
     */
    private fun shouldClearPanelBackground(d: android.graphics.drawable.Drawable): Boolean {
        if (d is LiquidGlassDrawable || d is GlassAccentDrawable) return false
        if (d is android.graphics.drawable.StateListDrawable ||
            d is android.graphics.drawable.RippleDrawable
        ) return false
        return true
    }

    /**
     * 取 Drawable 默认态的实色填充 alpha（0..255），供历史实现使用。
     *
     * 2.22.10-beta 起 [clearOpaquePanelBackgrounds] 已改为白名单保留策略，不再依赖本函数；
     * 保留它是因为单测覆盖了这里的纯逻辑，且 Gradle 仍需要该符号可解析。
     */
    internal fun opaquePanelAlpha(d: android.graphics.drawable.Drawable?): Int {
        if (d == null) return 0
        return when (d) {
            is android.graphics.drawable.ColorDrawable -> (d.color ushr 24) and 0xFF
            is android.graphics.drawable.InsetDrawable -> opaquePanelAlpha(d.drawable)
            is android.graphics.drawable.LayerDrawable -> {
                var maxAlpha = 0
                for (i in 0 until d.numberOfLayers) {
                    maxAlpha = maxOf(maxAlpha, opaquePanelAlpha(d.getDrawable(i)))
                }
                maxAlpha
            }
            is android.graphics.drawable.GradientDrawable -> 0xFF // shape solid 面板
            else -> 0
        }
    }

    /** 包装 ListView adapter，保证每一行 text1 / TextView 为浅色，并保留勾选。 */
    fun ensureListContrast(dialog: AlertDialog) {
        val listView = dialog.listView ?: return
        val baseColor = ContextCompat.getColor(dialog.context, R.color.text_primary)
        // 2.22.9-beta：玻璃风格下列表项文字也统一成白色半透明（此前被钉成不透明白，
        // 与页面其它前景不一致、且 listView.post 会晚于 decor 白化把它染回不透明）。
        val color = if (PersonalGlassMode.glassEnabled) {
            GlassForeground.frostedColor(baseColor)
        } else {
            baseColor
        }
        val current = listView.adapter ?: return
        if (current is HighContrastListAdapter) {
            tintVisible(listView, color)
            return
        }
        val base = if (current is WrapperListAdapter) {
            current.wrappedAdapter ?: current
        } else {
            current
        }
        val snapshot = ChoiceSnapshot.capture(listView)
        listView.adapter = HighContrastListAdapter(base, color)
        snapshot.restore(listView)
        tintVisible(listView, color)
    }

    private fun tintVisible(listView: ViewGroup, color: Int) {
        for (index in 0 until listView.childCount) {
            tintRow(listView.getChildAt(index), color)
        }
    }

    private fun tintRow(row: View?, color: Int) {
        if (row == null) return
        (row as? TextView)?.setTextColor(color)
        row.findViewById<TextView>(android.R.id.text1)?.setTextColor(color)
    }

    /** 替换 adapter 前记下勾选，setAdapter 会清空 choice。 */
    internal data class ChoiceSnapshot(
        val choiceMode: Int,
        val checkedPosition: Int,
        val checkedPositions: IntArray,
    ) {
        fun restore(listView: ListView) {
            when (choiceMode) {
                AbsListView.CHOICE_MODE_SINGLE -> {
                    if (checkedPosition >= 0) listView.setItemChecked(checkedPosition, true)
                }
                AbsListView.CHOICE_MODE_MULTIPLE,
                AbsListView.CHOICE_MODE_MULTIPLE_MODAL,
                -> {
                    for (position in checkedPositions) {
                        listView.setItemChecked(position, true)
                    }
                }
            }
        }

        companion object {
            fun capture(listView: ListView): ChoiceSnapshot {
                val mode = listView.choiceMode
                val single = listView.checkedItemPosition
                val multi = checkedKeys(listView.checkedItemPositions)
                return ChoiceSnapshot(mode, single, multi)
            }

            private fun checkedKeys(positions: SparseBooleanArray?): IntArray {
                if (positions == null || positions.size() == 0) return IntArray(0)
                val out = ArrayList<Int>(positions.size())
                for (index in 0 until positions.size()) {
                    if (positions.valueAt(index)) out.add(positions.keyAt(index))
                }
                return out.toIntArray()
            }
        }

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is ChoiceSnapshot) return false
            return choiceMode == other.choiceMode &&
                checkedPosition == other.checkedPosition &&
                checkedPositions.contentEquals(other.checkedPositions)
        }

        override fun hashCode(): Int {
            var result = choiceMode
            result = 31 * result + checkedPosition
            result = 31 * result + checkedPositions.contentHashCode()
            return result
        }
    }

    private class HighContrastListAdapter(
        private val delegate: ListAdapter,
        private val textColor: Int,
    ) : ListAdapter by delegate {
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val view = delegate.getView(position, convertView, parent)
            tintRow(view, textColor)
            return view
        }
    }
}
