// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.addCallback
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.duanjuwu.watch.R
import com.duanjuwu.watch.data.AppRelease
import com.duanjuwu.watch.data.AppReleases
import com.duanjuwu.watch.databinding.ActivityReleaseHistoryBinding

/**
 * 应用内历史版本列表：读 [AppReleases] 的本地记录，不依赖网络。
 * 点开后在 [ReleaseNotesActivity] 展示该版说明。
 */
class ReleaseHistoryActivity : WatchDisplayActivity() {
    private lateinit var binding: ActivityReleaseHistoryBinding
    private val adapter = ReleaseHistoryAdapter(
        onClick = { release ->
            startActivity(
                Intent(this, ReleaseNotesActivity::class.java).apply {
                    putExtra(ReleaseNotesActivity.EXTRA_TITLE, release.displayTitle)
                    putExtra(ReleaseNotesActivity.EXTRA_BODY, release.body)
                },
            )
        },
        onRollback = { release -> UpdateActivity.startForRollback(this, release) },
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityReleaseHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
        WatchUi.applySafePadding(binding.releaseHistoryRoot, topChrome = binding.releaseHistoryToolbar)
        WatchToolbarClock(this, binding.toolbarClock)

        // 系统返回键 / 手势与左上角返回键保持一致
        onBackPressedDispatcher.addCallback(this) { finish() }
        binding.backButton.setOnClickListener { finish() }
        binding.releaseHistoryList.layoutManager = LinearLayoutManager(this)
        binding.releaseHistoryList.adapter = adapter
        binding.releaseHistoryProgress.visibility = View.GONE
        val releases = AppReleases.ALL
        adapter.submit(releases)
        if (releases.isEmpty()) {
            binding.releaseHistoryEmpty.visibility = View.VISIBLE
            binding.releaseHistoryEmpty.text = getString(R.string.about_notes_empty)
        } else {
            binding.releaseHistoryEmpty.visibility = View.GONE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
    }

    override fun onResume() {
        super.onResume()
        if (recreateForDisplaySizeChange()) return
        if (WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
        WatchUi.applySafePadding(binding.releaseHistoryRoot, topChrome = binding.releaseHistoryToolbar)
    }

    private class ReleaseHistoryAdapter(
        private val onClick: (AppRelease) -> Unit,
        private val onRollback: (AppRelease) -> Unit,
    ) : RecyclerView.Adapter<ReleaseHistoryAdapter.Holder>() {
        private var rows: List<AppRelease> = emptyList()

        fun submit(items: List<AppRelease>) {
            rows = items
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_release_history, parent, false)
            return Holder(view)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            holder.bind(rows[position], position == 0, onClick, onRollback)
        }

        override fun getItemCount(): Int = rows.size

        class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val title: TextView = itemView.findViewById(R.id.releaseTitle)
            private val meta: TextView = itemView.findViewById(R.id.releaseMeta)
            private val rollbackButton: TextView = itemView.findViewById(R.id.releaseRollbackButton)

            fun bind(
                release: AppRelease,
                isLatest: Boolean,
                onClick: (AppRelease) -> Unit,
                onRollback: (AppRelease) -> Unit,
            ) {
                title.text = release.displayTitle
                val tag = if (isLatest) {
                    itemView.context.getString(R.string.release_latest_tag)
                } else {
                    release.headline
                }
                meta.text = itemView.context.getString(
                    R.string.release_meta_line,
                    release.date,
                    tag,
                )
                itemView.setOnClickListener { onClick(release) }
                // 当前版本回退到自身没有意义，隐藏按钮；历史版本显示回退入口。
                if (isLatest) {
                    rollbackButton.visibility = View.GONE
                } else {
                    rollbackButton.visibility = View.VISIBLE
                    // 子 View 自己消费点击，避免整行的 onClick 抢占跳到日志详情。
                    rollbackButton.setOnClickListener { onRollback(release) }
                }
            }
        }
    }

}
