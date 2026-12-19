// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.transform.RoundedCornersTransformation
import com.duanjuwu.watch.HongguoWatchApp
import com.duanjuwu.watch.R
import com.duanjuwu.watch.data.CoverUrls
import com.duanjuwu.watch.data.redfruit.RedfruitCloudLibrary
import com.duanjuwu.watch.data.redfruit.RedfruitReservation
import com.duanjuwu.watch.data.redfruit.RedfruitReservationTab
import com.duanjuwu.watch.databinding.ActivityReservationsBinding
import com.duanjuwu.watch.databinding.ItemReservationBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 新剧预约（圆表 / 方表全适配）。
 *
 * 三段视图对齐官方「我的 → 预约」与「新剧可预约广场」协议：
 * - 广场：官方可预约新剧（`NewSubscribable(2)` / 降级 `EditorCanSubscribe(8)`）
 * - 待上线：我的待上线预约（`MySubscribedClient(13), is_online=false`）
 * - 已上线：我的已上线预约（`MySubscribedClient(13), is_online=true`）
 *
 * 不含上线提醒通知（该能力后续单独接入）；本页专注预约动作的闭环。
 * 未登录明确引导登录，不假装已同步。
 */
class ReservationsActivity : WatchDisplayActivity() {
    private enum class Tab { DISCOVER, COMING, ONLINE }

    private data class ReservationItemUi(
        val seriesId: String,
        val subscribeItemId: String,
        val title: String,
        val cover: String,
        val description: String,
        val meta: String,
        val online: Boolean,
        val subscribed: Boolean,
        val itemType: Int,
        val busy: Boolean = false,
    )

    private sealed class ListEntry {
        data class Row(val item: ReservationItemUi) : ListEntry()
        data class Footer(val loading: Boolean) : ListEntry()
    }

    private lateinit var binding: ActivityReservationsBinding
    private val container get() = (application as HongguoWatchApp).container
    private var currentTab = Tab.DISCOVER
    private var loadJob: Job? = null
    private var items: List<ReservationItemUi> = emptyList()
    private var hasMore = false
    private var nextOffset = 0
    private var sessionId = ""
    private var loadingMore = false
    private var discoverUsesEditorFallback = false
    private val busyIds = mutableSetOf<String>()

    private val adapter = ReservationAdapter(
        onRowClick = ::openItemDetail,
        onActionClick = ::onItemActionClicked,
        onLongClick = ::onItemLongClicked,
        onLoadMore = ::loadMore,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityReservationsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
        applyChrome()
        WatchToolbarClock(this, binding.toolbarClock)

        currentTab = savedInstanceState?.getString(STATE_TAB)?.let { saved ->
            Tab.entries.firstOrNull { it.name == saved }
        } ?: intent.getStringExtra(EXTRA_INITIAL_TAB)?.let { extra ->
            Tab.entries.firstOrNull { it.name == extra }
        } ?: Tab.DISCOVER

        binding.reservationList.layoutManager = LinearLayoutManager(this)
        binding.reservationList.adapter = adapter
        binding.reservationList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0 || !hasMore || loadingMore) return
                if (!recyclerView.canScrollVertically(1)) loadMore()
            }
        })

        binding.backButton.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.tabDiscover.setOnClickListener { selectTab(Tab.DISCOVER) }
        binding.tabComing.setOnClickListener { selectTab(Tab.COMING) }
        binding.tabOnline.setOnClickListener { selectTab(Tab.ONLINE) }
        binding.swipeRefresh.setColorSchemeResources(R.color.accent)
        binding.swipeRefresh.setDistanceToTriggerSync(WatchUi.dp(this, 104f))
        binding.swipeRefresh.setOnRefreshListener { reload(fromSwipe = true) }
        binding.emptyAction.setOnClickListener { onEmptyAction() }

        highlightTabs()
        reload(fromSwipe = false)
    }

    override fun onResume() {
        super.onResume()
        if (WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
        // 全局前景白化会在 onResume 重跑并覆盖分段条文字/背景，这里在白化之后重放高亮。
        highlightTabs()
        reload(fromSwipe = false)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_TAB, currentTab.name)
    }

    private fun applyChrome() {
        WatchUi.applySafePadding(binding.reservationsRoot, topChrome = binding.reservationsTopChrome)
    }

    private fun selectTab(tab: Tab) {
        if (currentTab == tab && items.isNotEmpty()) return
        currentTab = tab
        highlightTabs()
        reload(fromSwipe = false)
    }

    private fun highlightTabs() {
        val glass = PersonalGlassMode.glassEnabled
        val active: Int
        val idle: Int
        val activeBg: Int
        val idleBg: Int
        if (glass) {
            // 玻璃模式：选中灰白半透明胶囊、未选中透明，文字白化，跟随首页分段一致，避免黑底与变黄。
            active = GlassForeground.frostedColor(0xFFFFFFFF.toInt())
            idle = GlassForeground.frostedColor(0xFF9A9A9A.toInt())
            activeBg = R.drawable.bg_top_tab_active_glass
            idleBg = R.drawable.bg_top_tab_idle
            binding.segmentBar.setBackgroundResource(R.drawable.bg_segment_bar_glass)
        } else {
            active = ContextCompat.getColor(this, R.color.text_primary)
            idle = ContextCompat.getColor(this, R.color.text_secondary)
            activeBg = R.drawable.bg_top_tab_active
            idleBg = R.drawable.bg_top_tab_idle
            binding.segmentBar.setBackgroundResource(R.drawable.bg_mine_seg_bar)
        }
        fun style(view: TextView, selected: Boolean) {
            view.setBackgroundResource(if (selected) activeBg else idleBg)
            view.setTextColor(if (selected) active else idle)
            view.paint.isFakeBoldText = selected
            view.invalidate()
        }
        style(binding.tabDiscover, currentTab == Tab.DISCOVER)
        style(binding.tabComing, currentTab == Tab.COMING)
        style(binding.tabOnline, currentTab == Tab.ONLINE)
    }

    /** 玻璃外观异步落地后可能覆盖分段条样式，重放一次高亮（见 WatchDisplayActivity.onGlassApplied）。 */
    override fun onGlassApplied() {
        super.onGlassApplied()
        if (::binding.isInitialized) highlightTabs()
    }

    private fun onEmptyAction() {
        if (!container.redfruitAccount.hasCloudSession()) {
            startActivity(Intent(this, AccountSyncActivity::class.java))
        } else {
            reload(fromSwipe = false)
        }
    }

    private fun reload(fromSwipe: Boolean) {
        loadJob?.cancel()
        loadingMore = false
        hasMore = false
        nextOffset = 0
        sessionId = ""
        discoverUsesEditorFallback = false
        val tab = currentTab
        if (!fromSwipe) {
            binding.loading.isVisible = items.isEmpty()
            binding.emptyContainer.isVisible = false
        }
        loadJob = lifecycleScope.launch {
            try {
                if (!container.redfruitAccount.hasCloudSession()) {
                    renderGuest()
                    return@launch
                }
                val result = loadPage(tab, offset = 0)
                items = result.first
                hasMore = result.second
                renderItems()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Exception) {
                if (items.isNotEmpty()) {
                    Toast.makeText(this@ReservationsActivity, R.string.reservations_load_failed, Toast.LENGTH_SHORT).show()
                } else {
                    renderError(err.message)
                }
            } finally {
                binding.swipeRefresh.isRefreshing = false
                binding.loading.isVisible = false
            }
        }
    }

    /** 返回 [条目, 是否还有下一页]。 */
    private suspend fun loadPage(tab: Tab, offset: Int): Pair<List<ReservationItemUi>, Boolean> {
        return when (tab) {
            Tab.DISCOVER -> {
                val (loadedTab, page) = container.redfruitAccount.discoverReservations(
                    offset = offset,
                    sessionId = sessionId,
                    useEditorFallback = discoverUsesEditorFallback,
                ) ?: return emptyList<ReservationItemUi>() to false
                discoverUsesEditorFallback = loadedTab == RedfruitReservationTab.EDITOR_DISCOVER
                sessionId = page.sessionId
                nextOffset = page.nextOffset
                page.items.map { it.toUi(forceOnline = false) } to page.hasMore
            }
            Tab.COMING -> {
                val page = container.redfruitAccount.libraryReservationPage(
                    tab = RedfruitReservationTab.COMING,
                    offset = offset,
                    sessionId = sessionId,
                ) ?: return emptyList<ReservationItemUi>() to false
                sessionId = page.sessionId
                nextOffset = page.nextOffset
                page.items.map { it.toUi(forceOnline = false) } to page.hasMore
            }
            Tab.ONLINE -> {
                val page = container.redfruitAccount.libraryReservationPage(
                    tab = RedfruitReservationTab.ONLINE,
                    offset = offset,
                    sessionId = sessionId,
                ) ?: return emptyList<ReservationItemUi>() to false
                sessionId = page.sessionId
                nextOffset = page.nextOffset
                page.items.map { it.toUi(forceOnline = true) } to page.hasMore
            }
        }
    }

    private fun loadMore() {
        if (loadingMore || !hasMore) return
        loadingMore = true
        adapter.submitList(buildEntries())
        lifecycleScope.launch {
            try {
                val result = loadPage(currentTab, offset = nextOffset)
                items = items + result.first
                hasMore = result.second
                renderItems()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Exception) {
                Toast.makeText(this@ReservationsActivity, R.string.reservations_load_failed, Toast.LENGTH_SHORT).show()
            } finally {
                loadingMore = false
            }
        }
    }

    private fun renderGuest() {
        items = emptyList()
        adapter.submitList(emptyList())
        binding.emptyContainer.isVisible = true
        binding.emptyText.text = when (currentTab) {
            Tab.DISCOVER -> getString(R.string.reservations_discover_need_login)
            Tab.COMING -> getString(R.string.reservations_empty_coming_guest)
            Tab.ONLINE -> getString(R.string.reservations_empty_online)
        }
        binding.emptyAction.isVisible = true
        binding.emptyAction.text = getString(R.string.reservations_login_action)
    }

    private fun renderError(message: String?) {
        items = emptyList()
        adapter.submitList(emptyList())
        binding.emptyContainer.isVisible = true
        binding.emptyText.text = message?.takeIf { it.isNotBlank() }
            ?: getString(R.string.reservations_load_failed)
        binding.emptyAction.isVisible = true
        binding.emptyAction.text = getString(R.string.reservations_retry_action)
    }

    private fun renderItems() {
        adapter.submitList(buildEntries())
        binding.emptyContainer.isVisible = items.isEmpty()
        if (items.isEmpty()) {
            binding.emptyText.text = when (currentTab) {
                Tab.DISCOVER -> getString(R.string.reservations_empty_discover)
                Tab.COMING -> getString(R.string.reservations_empty_coming_guest)
                Tab.ONLINE -> getString(R.string.reservations_empty_online)
            }
            binding.emptyAction.isVisible = false
        }
    }

    private fun buildEntries(): List<ListEntry> {
        val rows = items.map { ListEntry.Row(it) }
        return if (hasMore) rows + ListEntry.Footer(loading = loadingMore) else rows
    }

    private fun RedfruitReservation.toUi(forceOnline: Boolean): ReservationItemUi {
        val online = forceOnline || online == true
        val subscribed = hasSubscribed
        return ReservationItemUi(
            seriesId = seriesId,
            subscribeItemId = subscribeItemId.ifBlank { seriesId },
            title = seriesTitle.ifBlank { "剧集 $seriesId" },
            cover = cover,
            description = description,
            meta = buildCardMeta(online, episodeCount, expectedText, expectedPublishTimeSec, hotText, subInfo),
            online = online,
            subscribed = subscribed,
            itemType = itemType,
        )
    }

    private fun buildCardMeta(
        online: Boolean,
        episodeCount: Int,
        expectedText: String,
        expectedPublishSec: Long,
        hotText: String,
        subInfo: String,
    ): String {
        val parts = LinkedHashSet<String>()
        if (online) {
            parts += if (episodeCount > 0) "已上线 · 全${episodeCount}集" else "已上线"
            if (hotText.isNotBlank()) parts += hotText else if (subInfo.isNotBlank()) parts += subInfo
        } else {
            val timeText = expectedText.trim().ifBlank { formatExpectedPublishTime(expectedPublishSec) }
            if (timeText.isNotBlank()) parts += timeText
            if (hotText.isNotBlank() && hotText != timeText) parts += hotText
            else if (subInfo.isNotBlank() && subInfo != timeText) parts += subInfo
            if (parts.isEmpty()) parts += getString(R.string.reservation_pending)
        }
        return parts.take(2).joinToString(" · ")
    }

    private fun formatExpectedPublishTime(seconds: Long): String {
        if (seconds <= 0L) return ""
        val millis = seconds * 1_000L
        val date = java.util.Date(millis)
        val fmt = java.text.SimpleDateFormat("M月d日上线", java.util.Locale.CHINA)
        return runCatching { fmt.format(date) }.getOrDefault("")
    }

    private fun openItemDetail(item: ReservationItemUi) {
        startActivity(
            Intent(this, DetailActivity::class.java).apply {
                putExtra(DetailActivity.EXTRA_SERIES_ID, item.seriesId)
                putExtra(DetailActivity.EXTRA_SERIES_TITLE, item.title)
                putExtra(DetailActivity.EXTRA_COVER, item.cover)
                putExtra(DetailActivity.EXTRA_INTRO, item.description)
                putExtra(DetailActivity.EXTRA_EXPLICITLY_UPCOMING, !item.online)
                putExtra(DetailActivity.EXTRA_SUBSCRIBE_ITEM_ID, item.subscribeItemId)
                putExtra(DetailActivity.EXTRA_SUBSCRIBE_ITEM_TYPE, item.itemType)
                putExtra(DetailActivity.EXTRA_RESERVED, item.subscribed)
                putExtra(DetailActivity.EXTRA_UPCOMING_HINT, item.meta)
            },
        )
    }

    private fun onItemActionClicked(item: ReservationItemUi) {
        if (item.seriesId in busyIds) return
        if (item.online) {
            openItemDetail(item)
            return
        }
        if (item.subscribed) {
            AlertDialog.Builder(this, R.style.Theme_HongguoWatch_AlertDialog)
                .setTitle(R.string.reservations_cancel_confirm_title)
                .setMessage(getString(R.string.reservations_cancel_confirm_body, item.title))
                .setPositiveButton(R.string.reservations_action_subscribe) { _, _ -> performSetReservation(item, subscribe = false) }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        } else {
            performSetReservation(item, subscribe = true)
        }
    }

    private fun onItemLongClicked(item: ReservationItemUi): Boolean {
        if (!item.online || item.seriesId in busyIds) return false
        AlertDialog.Builder(this, R.style.Theme_HongguoWatch_AlertDialog)
            .setTitle(R.string.reservations_title)
            .setMessage(getString(R.string.reservations_long_press_hint))
            .setPositiveButton(R.string.reservations_delete_success) { _, _ -> performDelete(item) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        return true
    }

    private fun performSetReservation(item: ReservationItemUi, subscribe: Boolean) {
        busyIds += item.seriesId
        items = items.map { if (it.seriesId == item.seriesId) it.copy(busy = true) else it }
        adapter.submitList(buildEntries())
        lifecycleScope.launch {
            try {
                container.redfruitAccount.setReservation(
                    seriesId = item.subscribeItemId.ifBlank { item.seriesId },
                    subscribe = subscribe,
                    itemType = item.itemType,
                )
                if (subscribe) {
                    items = items.map {
                        if (it.seriesId == item.seriesId) it.copy(subscribed = true, busy = false) else it
                    }
                    Toast.makeText(this@ReservationsActivity, R.string.reservations_subscribe_success, Toast.LENGTH_SHORT).show()
                } else {
                    items = items.filterNot { it.seriesId == item.seriesId }
                    Toast.makeText(this@ReservationsActivity, R.string.reservations_cancel_success, Toast.LENGTH_SHORT).show()
                }
                adapter.submitList(buildEntries())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Exception) {
                items = items.map { if (it.seriesId == item.seriesId) it.copy(busy = false) else it }
                adapter.submitList(buildEntries())
                Toast.makeText(
                    this@ReservationsActivity,
                    getString(R.string.reservations_op_failed, err.message.orEmpty()),
                    Toast.LENGTH_SHORT,
                ).show()
            } finally {
                busyIds -= item.seriesId
            }
        }
    }

    private fun performDelete(item: ReservationItemUi) {
        busyIds += item.seriesId
        lifecycleScope.launch {
            try {
                container.redfruitAccount.deleteReservations(
                    itemIds = listOf(item.subscribeItemId.ifBlank { item.seriesId }),
                    isOnline = true,
                )
                items = items.filterNot { it.seriesId == item.seriesId }
                adapter.submitList(buildEntries())
                Toast.makeText(this@ReservationsActivity, R.string.reservations_delete_success, Toast.LENGTH_SHORT).show()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Exception) {
                Toast.makeText(
                    this@ReservationsActivity,
                    getString(R.string.reservations_op_failed, err.message.orEmpty()),
                    Toast.LENGTH_SHORT,
                ).show()
            } finally {
                busyIds -= item.seriesId
            }
        }
    }

    private class ReservationAdapter(
        private val onRowClick: (ReservationItemUi) -> Unit,
        private val onActionClick: (ReservationItemUi) -> Unit,
        private val onLongClick: (ReservationItemUi) -> Boolean,
        private val onLoadMore: () -> Unit,
    ) : ListAdapter<ListEntry, RecyclerView.ViewHolder>(Diff()) {

        override fun getItemViewType(position: Int): Int = when (getItem(position)) {
            is ListEntry.Row -> 0
            is ListEntry.Footer -> 1
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            return if (viewType == 0) {
                RowHolder(ItemReservationBinding.inflate(LayoutInflater.from(parent.context), parent, false))
            } else {
                val view = LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_loading_footer, parent, false)
                FooterHolder(view)
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val entry = getItem(position)) {
                is ListEntry.Row -> (holder as RowHolder).bind(entry.item)
                is ListEntry.Footer -> {
                    (holder as FooterHolder).bind(entry.loading)
                    if (!entry.loading) onLoadMore()
                }
            }
        }

        private inner class RowHolder(private val binding: ItemReservationBinding) : RecyclerView.ViewHolder(binding.root) {
            fun bind(item: ReservationItemUi) {
                binding.title.text = item.title
                binding.meta.text = item.meta
                binding.description.text = item.description
                binding.description.isVisible = item.description.isNotBlank()
                binding.cover.load(CoverUrls.normalize(item.cover)) {
                    transformations(RoundedCornersTransformation(WatchUi.dp(itemView.context, 6f).toFloat()))
                }
                binding.actionButton.text = when {
                    item.busy -> itemView.context.getString(R.string.reservations_action_working)
                    item.online -> itemView.context.getString(R.string.reservations_action_watch)
                    item.subscribed -> itemView.context.getString(R.string.reservations_action_subscribed)
                    else -> itemView.context.getString(R.string.reservations_action_subscribe)
                }
                binding.root.setOnClickListener { onRowClick(item) }
                binding.root.setOnLongClickListener { onLongClick(item) }
                binding.actionButton.setOnClickListener { onActionClick(item) }
            }
        }

        private class FooterHolder(view: View) : RecyclerView.ViewHolder(view) {
            fun bind(loading: Boolean) {
                itemView.findViewById<View>(R.id.loadingFooterProgress)?.isVisible = loading
                itemView.findViewById<TextView>(R.id.loadingFooterText)?.text =
                    itemView.context.getString(if (loading) R.string.reservations_loading_more else R.string.reservations_load_more)
            }
        }

        private class Diff : DiffUtil.ItemCallback<ListEntry>() {
            override fun areItemsTheSame(oldItem: ListEntry, newItem: ListEntry): Boolean =
                if (oldItem is ListEntry.Row && newItem is ListEntry.Row) oldItem.item.seriesId == newItem.item.seriesId
                else oldItem == newItem

            override fun areContentsTheSame(oldItem: ListEntry, newItem: ListEntry): Boolean = oldItem == newItem
        }
    }

    companion object {
        private const val STATE_TAB = "tab"
        const val EXTRA_INITIAL_TAB = "initial_tab"
    }
}
