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
        decor?.post {
            if (decor == null) return@post
            if (PersonalGlassMode.glassEnabled) {
                decor.applyGlassStyle(12f, R.drawable.bg_alert_dialog)
                clearOpaquePanelBackgrounds(decor)
                // 2.22.9-beta：弹窗内的文字/图标/按钮此前从未走白化链路（用户反馈
                // 「黄色没变白」的一部分），这里对弹窗视图树补一次强制白色半透明前景；
                // 列表行由 ensureListContrast 处理，这里覆盖标题/按钮/自定义 View 等。
                GlassForeground.applyFrosted(decor, true, 1f)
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
            }
            WatchMotion.popIn(decor, fromScale = 0.92f, durationMs = WatchMotion.sheetEnterDuration())
        }
        return dialog
    }

    /**
     * 玻璃弹窗：递归清掉 decorView 内部「容器」的实色背景，让 decorView 的玻璃透出后面画面。
     * 只处理 ViewGroup（实色面板一定是容器），且不碰 decorView 自身（它已是玻璃）与
     * TextView/ImageView 等叶子（保留各自文字/图标色）。ListView 行背景是 selector，不受影响。
     *
     * 2.22.8-beta 修复「弹窗仍实心」：旧实现只清 ColorDrawable，但 MaterialComponents 的
     * 内容面板背景来自 ?attr/colorBackground（@color/bg_elevated 经主题包装后常是
     * GradientDrawable / InsetDrawable / LayerDrawable），一律漏掉 → 弹窗实心黑盖住玻璃。
     * 现在改用 [isOpaquePanelBackground] 判定任意实色 Drawable，包裹层递归拆开判断。
     */
    private fun clearOpaquePanelBackgrounds(view: View) {
        if (view !is ViewGroup) return
        val bg = view.background
        if (bg != null && isOpaquePanelBackground(bg)) {
            view.background = null
        }
        for (i in 0 until view.childCount) {
            clearOpaquePanelBackgrounds(view.getChildAt(i))
        }
    }

    /**
     * 判断一个 Drawable 是否是「盖住玻璃的实色面板背景」。纯逻辑、可 JVM 单测的部分抽到
     * [opaquePanelAlpha]：取该 Drawable 在默认状态下的实色填充 alpha，0 表示不该清。
     *
     * 保守策略：只清已知类型的非透明填充；selector（StateListDrawable / RippleDrawable）
     * 是列表行/按钮的点击态，保留；玻璃自身更是保留。
     */
    private fun isOpaquePanelBackground(d: android.graphics.drawable.Drawable): Boolean {
        if (d is LiquidGlassDrawable) return false
        if (d is android.graphics.drawable.StateListDrawable ||
            d is android.graphics.drawable.RippleDrawable
        ) return false
        return opaquePanelAlpha(d) > 0
    }

    /**
     * 取 Drawable 默认态的实色填充 alpha（0..255），供 [isOpaquePanelBackground] 使用。
     * 递归拆 Inset/Layer；ColorDrawable 取 color alpha；GradientDrawable 视为不透明实色
     * （弹窗面板的 shape solid）；其余未知类型保守返回 0（不清，避免误伤）。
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
