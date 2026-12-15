package com.duanjuwu.watch.ui

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.GridLayout
import android.widget.TextView
import com.duanjuwu.watch.R
import com.duanjuwu.watch.databinding.DialogHistoryFilterBinding

/**
 * 历史筛选全屏面板。
 *
 * #75 仍用 BottomSheetBehavior：真机首开 measure 失败，拖一下才正常，且底栏盖芯片。
 * 改为与 [DisplaySettingsActivity] 相同的结构 + [WatchUi.applySafePadding]：
 * root → topChrome → Scroll(weight=1) → bottomChrome，首开即正确、芯片不会钻到清空/确定下面。
 */
object HistoryFilterSheet {
    fun show(
        context: Context,
        initial: HistoryFilterPolicy.Criteria,
        onApply: (HistoryFilterPolicy.Criteria) -> Unit,
    ): Dialog {
        val dialog = Dialog(context, R.style.Theme_HongguoWatch_FilterPanel)
        val binding = DialogHistoryFilterBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(binding.root)
        // 关闭走自绘退场动画：先不让系统直接 cancel
        dialog.setCancelable(false)
        dialog.setCanceledOnTouchOutside(false)

        var draft = initial
        var closing = false

        fun close() {
            if (closing) return
            closing = true
            WatchMotion.exit(
                binding.historyFilterRoot,
                to = WatchMotion.Slide.DOWN,
                distanceDp = 14f,
                durationMs = 170L,
            ) { dialog.dismiss() }
        }

        fun bindDuration() {
            fillChips(
                grid = binding.historyFilterDurationGrid,
                labels = listOf(
                    R.string.history_filter_all to HistoryFilterPolicy.DurationMin.ALL,
                    R.string.history_filter_dur_over_5s to HistoryFilterPolicy.DurationMin.OVER_5_SEC,
                    R.string.history_filter_dur_over_1m to HistoryFilterPolicy.DurationMin.OVER_1_MIN,
                    R.string.history_filter_dur_over_5m to HistoryFilterPolicy.DurationMin.OVER_5_MIN,
                    R.string.history_filter_dur_over_15m to HistoryFilterPolicy.DurationMin.OVER_15_MIN,
                    R.string.history_filter_dur_over_30m to HistoryFilterPolicy.DurationMin.OVER_30_MIN,
                ),
                selected = draft.duration,
                onSelect = { draft = draft.copy(duration = it); bindDuration() },
            )
        }

        fun bindEpisodes() {
            fillChips(
                grid = binding.historyFilterEpisodesGrid,
                labels = listOf(
                    R.string.history_filter_all to HistoryFilterPolicy.EpisodesMin.ALL,
                    R.string.history_filter_ep_over_1 to HistoryFilterPolicy.EpisodesMin.OVER_1,
                    R.string.history_filter_ep_over_3 to HistoryFilterPolicy.EpisodesMin.OVER_3,
                    R.string.history_filter_ep_over_10 to HistoryFilterPolicy.EpisodesMin.OVER_10,
                    R.string.history_filter_ep_over_20 to HistoryFilterPolicy.EpisodesMin.OVER_20,
                    R.string.history_filter_ep_over_50 to HistoryFilterPolicy.EpisodesMin.OVER_50,
                ),
                selected = draft.episodes,
                onSelect = { draft = draft.copy(episodes = it); bindEpisodes() },
            )
        }

        fun bindTime() {
            fillChips(
                grid = binding.historyFilterTimeGrid,
                labels = listOf(
                    R.string.history_filter_all to HistoryFilterPolicy.TimeRange.ALL,
                    R.string.history_filter_time_today to HistoryFilterPolicy.TimeRange.TODAY,
                    R.string.history_filter_time_yesterday to HistoryFilterPolicy.TimeRange.YESTERDAY,
                    R.string.history_filter_time_1m to HistoryFilterPolicy.TimeRange.WITHIN_1_MONTH,
                    R.string.history_filter_time_3m to HistoryFilterPolicy.TimeRange.WITHIN_3_MONTHS,
                    R.string.history_filter_time_earlier to HistoryFilterPolicy.TimeRange.EARLIER,
                ),
                selected = draft.time,
                onSelect = { draft = draft.copy(time = it); bindTime() },
            )
        }

        fun bindComplete() {
            fillChips(
                grid = binding.historyFilterCompleteGrid,
                labels = listOf(
                    R.string.history_filter_all to HistoryFilterPolicy.CompleteState.ALL,
                    R.string.history_filter_complete_yes to HistoryFilterPolicy.CompleteState.COMPLETED,
                    R.string.history_filter_complete_no to HistoryFilterPolicy.CompleteState.NOT_COMPLETED,
                ),
                selected = draft.complete,
                onSelect = { draft = draft.copy(complete = it); bindComplete() },
            )
        }

        bindDuration()
        bindEpisodes()
        bindTime()
        bindComplete()

        binding.historyFilterDismiss.setOnClickListener { close() }
        binding.historyFilterClear.setOnClickListener {
            draft = HistoryFilterPolicy.Criteria()
            bindDuration()
            bindEpisodes()
            bindTime()
            bindComplete()
        }
        binding.historyFilterConfirm.setOnClickListener {
            onApply(draft)
            close()
        }
        // 全屏面板只能用返回键关闭：接管后同样走退场动画
        dialog.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                close()
                true
            } else {
                false
            }
        }

        dialog.setOnShowListener {
            dialog.window?.setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
            )
            // 2.22.15-beta：筛选面板适配玻璃。此前它是独立 Dialog（Theme_FilterPanel），
            // 从没走 WatchAlertDialogs 的统一玻璃入口，所以全是实心黑块 + 金黄描边选中。
            // 这里按统一弹窗同一套：window 背景透明 + 关 dim + 面板挂「加实玻璃」（约 70%
            // 不透明，透出背景但正文清晰），再清掉整棵树的实色背景、文字/图标走灰化。
            if (PersonalGlassMode.glassEnabled) {
                dialog.window?.let { window ->
                    window.setBackgroundDrawable(
                        android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT),
                    )
                    window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                    window.setDimAmount(0f)
                }
                applyFilterGlass(binding.historyFilterRoot)
            }
            // 与设置页同一套：顶栏 + 底栏交给 WatchUi 大圆角安全边（勿另起 inset）
            WatchUi.applySafePadding(
                binding.historyFilterRoot,
                topChrome = binding.historyFilterHeader,
                bottomChrome = binding.historyFilterActions,
            )
            val host = context as? Activity
            if (host != null && WatchUi.isCompactWatch(host)) {
                WatchUi.applyImmersive(host)
            }
            binding.historyFilterRoot.requestApplyInsets()
            // 面板从下方轻浮上来，而不是整页"啪"地盖住列表
            WatchMotion.enter(
                binding.historyFilterRoot,
                from = WatchMotion.Slide.UP,
                distanceDp = 18f,
                durationMs = 240L,
                startAlpha = 0.35f,
            )
        }
        dialog.show()
        return dialog
    }

    /** 玻璃风格下给筛选面板整棵树挂玻璃并去金黄（同步 + 布局后 + 延迟兜底三次）。 */
    private fun applyFilterGlass(root: android.view.View) {
        fun apply() {
            // 面板底：加实玻璃（alphaBoost=100，约 70% 不透明），与走统一入口的弹窗一致。
            root.applyGlassStyle(
                14f,
                R.drawable.bg_alert_dialog,
                alphaBoost = 100,
            )
            root.clearOpaqueBackgrounds()
            // chip / 确定 / 清空 / 关闭按钮：金黄/深灰实心块整体换成灰白玻璃块。
            root.applyGlassChips(
                listOf(
                    R.drawable.bg_history_filter_chip,
                    R.drawable.bg_history_filter_confirm,
                    R.drawable.bg_history_filter_clear,
                    R.drawable.bg_control_button,
                ),
                8f,
            )
            // 文字/图标走灰化：金黄选中字 → 灰，其余 → 白色半透明。
            GlassForeground.applyFrosted(root, true, 1f)
        }
        apply()
        root.post { apply() }
        root.postDelayed({ apply() }, 240L)
    }

    private fun <T> fillChips(
        grid: GridLayout,
        labels: List<Pair<Int, T>>,
        selected: T,
        onSelect: (T) -> Unit,
    ) {
        grid.removeAllViews()
        val ctx = grid.context
        val padH = dp(ctx, 6f)
        val padV = dp(ctx, 5f)
        val glass = PersonalGlassMode.glassEnabled
        // 2.22.15-beta：玻璃风格下去金黄——选中字用亮白、未选字用灰白，选中态靠玻璃块
        // highlight + 加粗表达（不再靠金黄描边 + 金黄字）。
        val selectedColor = if (glass) {
            GlassForeground.frostedColor(0xFFFFFFFF.toInt())
        } else {
            ctx.getColor(R.color.accent)
        }
        val idleColor = if (glass) {
            GlassForeground.frostedColor(0xFF9A9A9A.toInt())
        } else {
            ctx.getColor(R.color.text_secondary)
        }
        labels.forEach { (labelRes, value) ->
            val chip = TextView(ctx).apply {
                text = ctx.getString(labelRes)
                gravity = Gravity.CENTER
                setPadding(padH, padV, padH, padV)
                setBackgroundResource(R.drawable.bg_history_filter_chip)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                isSelected = value == selected
                setTextColor(if (isSelected) selectedColor else idleColor)
                paint.isFakeBoldText = isSelected
                // 点击筛选会重建 chip；这里同步挂玻璃块，确保每次重建都不露金黄实心。
                if (glass) applyGlassAccentBlock(8f)
                setOnClickListener { onSelect(value) }
            }
            val lp = GridLayout.LayoutParams().apply {
                width = 0
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(ctx, 2f), dp(ctx, 2f), dp(ctx, 2f), dp(ctx, 2f))
            }
            grid.addView(chip, lp)
        }
    }

    private fun dp(context: Context, value: Float): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            context.resources.displayMetrics,
        ).toInt()
}
