package com.duanjuwu.watch.ui

import android.annotation.SuppressLint
import android.content.Context
import com.duanjuwu.watch.data.safeSharedPreferences
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.TypedValue
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.appcompat.app.AlertDialog
import android.content.res.ColorStateList
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.duanjuwu.watch.HongguoWatchApp
import com.duanjuwu.watch.R
import com.duanjuwu.watch.data.LibraryLayoutStyle
import com.duanjuwu.watch.data.ChaseUpdatePolicy
import com.duanjuwu.watch.data.RemoteUpdate
import com.duanjuwu.watch.data.SwipeCard
import com.duanjuwu.watch.data.SwipeFeed
import com.duanjuwu.watch.data.SwipeFeedLoader
import com.duanjuwu.watch.data.SwipeFeedTab
import com.duanjuwu.watch.data.SwipeRecommender
import com.duanjuwu.watch.data.SwipeTaste
import com.duanjuwu.watch.data.UpdateApkInstaller
import com.duanjuwu.watch.data.cache.VideoCacheEntry
import com.duanjuwu.watch.data.cache.VideoCacheManager
import com.duanjuwu.watch.data.cache.VideoCacheSeriesGroup
import com.duanjuwu.watch.data.db.FavoriteEntity
import com.duanjuwu.watch.data.db.WatchHistoryEntity
import com.duanjuwu.watch.data.model.HomeCategory
import com.duanjuwu.watch.data.model.Series
import com.duanjuwu.watch.data.model.SeriesSource
import com.duanjuwu.watch.data.redfruit.RedfruitAccountState
import com.duanjuwu.watch.databinding.ActivityMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

class MainActivity : WatchDisplayActivity() {

    /**
     * 底栏 4 个 Tab 不参与「金黄实心块 → 玻璃」替换。
     *
     * 2.22.13-beta：用户反馈「最下方胶囊取消独立玻璃，保留一整块玻璃」——tabBar 本身
     * 已经是一整块玻璃（[applyLiquidGlassSample] 里单独挂），选中胶囊再各自变成一块
     * 玻璃会显得碎。选中态改由文字/图标亮度 + 加粗表达（见 [highlightBottomTabs]）。
     */
    override val glassAccentExcludeIds: Set<Int> = setOf(
        R.id.tabHome,
        R.id.tabSwipe,
        R.id.tabSettings,
        R.id.tabSetup,
    )
    private lateinit var binding: ActivityMainBinding
    /** 顶栏 HH:mm（首页 / 库页共用 brandRow）。 */
    private lateinit var toolbarClock: WatchToolbarClock
    private lateinit var adapter: SeriesListAdapter
    private lateinit var offlineAdapter: OfflineCacheAdapter
    private var mode = Mode.HOME
    /** 清空重拉后，等首批真实内容提交时做一次入场浮现（追加续页不播）。 */
    private var listEnterPending = false

    /** 列表是否处于「滑动中暂停玻璃流光」状态；保证 hold/release 成对。 */
    private var listScrollHolding = false

    /** 一级页面正在"淡出到黑"的窗口期，用来拦截连点导致的转场打架。 */
    private var pageFading = false
    /** 底栏上次点亮的 Tab（0 首页 / 1 我的），用于只在真正切换时播放弹跳。 */
    private var lastBottomTabIndex = -1
    private var lastBackAt = 0L
    private var librarySegment = LibrarySegmentPolicy.Segment.FAVORITES
    private var homeNav = HomeNav.RECOMMEND
    private var lastQuery: String = ""
    private var categories: List<HomeCategory> =
        listOf(HomeCategory.recommend()) + HomeCategory.ranks()
    private var categoriesReady: Boolean = false
    private var selectedCategoryId: String = HomeCategory.ID_RECOMMEND
    private var categoryChipViews: List<TextView> = emptyList()
    private var visibleChipCategories: List<HomeCategory> = emptyList()
    private var lastDisplaySettings = WatchDisplaySettings()

    /** 「我的」页继续播放：本机最近一条优先，没有再用云端历史兜底。 */
    private var mineResumeItem: WatchHistoryEntity? = null
    /** 进程内首次 onResume：与 Application 冷启动清盘汇合后再决定是否 toast。 */
    private var startupApkCleanupDone = false
    private var firstResume = true

    /** 首页分类流分页状态（推荐 / 榜单 / 题材）。 */
    private val feedItems = mutableListOf<Series>()
    private var feedPage = 0
    private var feedOffset = 0
    private var feedSession = ""
    private var feedHasMore = false
    private var feedLoadingMore = false
    /** 续页页脚：LOADING / SLOW / FAILED；失败待点重试时禁止静默再预取。 */
    private var feedLoadMoreUi = HomeFeedLoadMoreUi.State.HIDDEN
    private var feedSlowHintJob: Job? = null
    private var feedGeneration = 0
    private var feedJob: Job? = null
    private var feedRankBase = 0
    /** 切 Tab / 底栏离开首页时保留，返回直接 restore，避免整页重刷。 */
    private val homeFeedMemory = mutableMapOf<String, HomeFeedMemory>()
    private var lastCloudFavoritesSignature: String? = null
    /**
     * 列表内容世代：切 Tab / 搜索 / 分类时递增。
     * 防止首页 feed 异步结果污染库（收藏/历史）adapter。
     */
    private var listGeneration = 0
    private var listJob: Job? = null
    /** 当前列表加载指示器；与 [ListLoadingPolicy] 对齐，避免双圈。 */
    private var listLoading = ListLoadingPolicy.Indicator.NONE
    /** 中心圈延迟显示；缓存/快路径命中前取消，避免半圈闪一下。 */
    private var centerLoadingDelayJob: Job? = null
    /** 搜索发现品类芯片：全部 / 短剧 / 漫剧 / 爱情 / 古装。 */
    private var searchChipId: String = SEARCH_CHIP_ALL
    private var hotBatchOffset: Int = 0
    private lateinit var librarySegmentGesture: GestureDetector
    /** 首页+库布局样式：列表 / 宫格（对齐）/ 瀑布流（错落）。 */
    private var libraryLayoutStyle = LibraryLayoutStyle.WATERFALL
    /** 兼容判断：是否列表模式。 */
    private val libraryLayoutList: Boolean
        get() = libraryLayoutStyle == LibraryLayoutStyle.LIST

    /** 离线三列模式下暂存分组，点海报钻入分集。 */
    private var offlineGroupsSnapshot: List<VideoCacheSeriesGroup> = emptyList()
    /** 收藏/历史/离线三列海报共用批量编辑；列表模式与离线钻入不启用。 */
    private var libraryEditMode = false
    private val librarySelectedIds = linkedSetOf<String>()
    private var libraryPosterSnapshot: List<HomeRow.Poster> = emptyList()
    /** 当前 UI 档位：决定布局资源之外的列数等密度参数。 */
    private val uiVariant: UiVariant by lazy { UiVariant.of(this) }
    /** 首页/瀑布列数：按设备档位自适应（大屏多列、手表/圆屏收窄）。 */
    private val homeSpan: Int get() = uiVariant.homePosterSpan
    private val flowSpan: Int get() = uiVariant.waterfallSpan
    /** 当前网格列数：首页档位列数，收藏 / 历史 / 搜索为瀑布档位列数。 */
    private var posterSpan = HOME_POSTER_SPAN
    /** 库内搜索（顶栏时钟左侧放大镜）。 */
    private var librarySearchOpen = false
    private var librarySearchQuery = ""
    /** 历史筛选条件（仅历史分段）。 */
    private var historyFilterCriteria = HistoryFilterPolicy.Criteria()

    private val container get() = (application as HongguoWatchApp).container
    private val repo get() = container.repository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        // 必须在 setContentView 之后：否则系统栏藏不住，底 Tab 会被挤扁
        if (WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
        toolbarClock = WatchToolbarClock(this, binding.toolbarClock)
        applyWatchChrome()
        applyLiquidGlassSample()
        // 仅进程冷启动盖开屏；配置变更 recreate / 回前台不闪。
        maybeShowColdStartSplash(savedInstanceState)

        adapter = SeriesListAdapter(
            onFavoriteClick = { series, currentlyFavorited ->
                toggleHistoryFavorite(series, currentlyFavorited)
            },
            onHotWordClick = { openSeries(it) },
            onDiscoveryClick = { openSeries(it) },
            onHeaderAction = {
                when {
                    mode == Mode.HOME -> refreshHotBatch()
                    mode == Mode.LIBRARY &&
                        librarySegmentSupportsBatchEdit() &&
                        !libraryLayoutList -> enterLibraryEditMode()
                }
            },
            onResumeClick = { resumeHistorySeries(it) },
            onItemLongClick = { series ->
                when {
                    mode == Mode.LIBRARY &&
                        librarySegment == LibrarySegmentPolicy.Segment.HISTORY &&
                        libraryLayoutList -> {
                        confirmDeleteHistoryItem(series)
                        true
                    }
                    mode == Mode.LIBRARY &&
                        librarySegmentSupportsBatchEdit() &&
                        !libraryLayoutList &&
                        !libraryEditMode -> {
                        enterLibraryEditMode(preselect = series.id)
                        true
                    }
                    else -> false
                }
            },
            onSelectionToggle = { series -> toggleLibrarySelection(series.id) },
            onLoadingFooterClick = { retryFeedLoadMore() },
        ) { series ->
            if (mode == Mode.LIBRARY && librarySegment == LibrarySegmentPolicy.Segment.OFFLINE) {
                val group = offlineGroupsSnapshot.firstOrNull { it.seriesId == series.id }
                if (group != null) {
                    openOfflineSeries(group)
                    return@SeriesListAdapter
                }
            }
            openSeries(series)
        }
        offlineAdapter = OfflineCacheAdapter(
            onOpenSeries = { openOfflineSeries(it) },
            onBackToSeries = { closeOfflineSeriesDrillIn() },
            onPlay = { playOfflineEntry(it) },
            onDeleteEpisode = { confirmDeleteOfflineEntry(it) },
            onDeleteSeries = { confirmDeleteOfflineSeries(it) },
            onClearAll = { confirmClearOfflineCache() },
        )
        binding.seriesList.layoutManager = LinearLayoutManager(this)
        binding.seriesList.adapter = adapter
        binding.seriesList.itemAnimator = null
        // 新内容（换 Tab / 换分类 / 换分段）首批提交时整块浮现；
        // onChanged 里判断行数，clear 成空表时只保留待播标记，等真数据到了再播。
        adapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onChanged() {
                if (!listEnterPending || adapter.contentItemCount() <= 0) return
                listEnterPending = false
                playListEnter()
            }
        })
        binding.seriesList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                // 列表滑动时暂停玻璃流光：滑动本身要整屏重绘，叠加逐帧玻璃会掉帧。
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    GlassTicker.release()
                } else if (!listScrollHolding) {
                    listScrollHolding = true
                    GlassTicker.hold()
                }
            }

            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0) return
                // 禁止在 scroll callback 里直接 notify（RecyclerView IllegalState）
                recyclerView.post { maybeLoadMoreFeed() }
            }
        })
        setupLibrarySegmentSwipe()

        binding.swipeRefresh.setColorSchemeResources(R.color.accent)
        binding.swipeRefresh.setProgressBackgroundColorSchemeResource(R.color.bg_elevated)

        // 系统返回键 / 返回手势：先退编辑态，再按页面层级回退，最后双击退出
        onBackPressedDispatcher.addCallback(this) { handleSystemBack() }

        binding.searchButton.setOnClickListener { runSearch() }
        binding.searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                runSearch()
                true
            } else {
                false
            }
        }
        binding.swipeRefresh.setOnRefreshListener {
            // 用户下拉：只用 SwipeRefresh 圈，立刻藏中心 ProgressBar
            applyListLoading(ListLoadingPolicy.Indicator.REFRESH)
            when (mode) {
                Mode.HOME -> when {
                    homeNav == HomeNav.SEARCH && lastQuery.isNotBlank() -> runSearch(fromSwipe = true)
                    homeNav == HomeNav.SEARCH -> showSearchDiscovery(fromSwipe = true)
                    else -> showHome(forceReload = true, fromSwipe = true)
                }
                Mode.LIBRARY -> showLibrary(fromSwipe = true)
                Mode.MINE -> Unit
            }
        }
        binding.navRecommend.setOnClickListener { selectHomeNav(HomeNav.RECOMMEND) }
        binding.navRank.setOnClickListener { selectHomeNav(HomeNav.RANK) }
        binding.navCategory.setOnClickListener { selectHomeNav(HomeNav.CATEGORY) }
        binding.navSearch.setOnClickListener { selectHomeNav(HomeNav.SEARCH) }
        binding.tabHome.setOnClickListener { showHome() }
        binding.tabSwipe.setOnClickListener { startSwipeMode() }
        // 短剧屋四 Tab：首页 / 刷剧 / 设置 / 我的。收藏·历史·离线集成在「我的」三宫格，入口见 mineGrid*
        // 转场由基类按目标页决定：设置平移，账号与同步缩放
        binding.tabSetup.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        binding.tabSettings.setOnClickListener { showMine() }
        binding.libraryBackButton.setOnClickListener { showMine() }
        binding.segmentFavorites.setOnClickListener {
            showLibrary(segment = LibrarySegmentPolicy.Segment.FAVORITES)
        }
        binding.segmentHistory.setOnClickListener {
            showLibrary(segment = LibrarySegmentPolicy.Segment.HISTORY)
        }
        binding.segmentOffline.setOnClickListener {
            showLibrary(segment = LibrarySegmentPolicy.Segment.OFFLINE)
        }
        binding.favoritesFilterAll.setOnClickListener {
            // 全部：停留在本页收藏列表
            styleFavoritesFilterChips(foldersSelected = false)
            if (mode == Mode.LIBRARY && librarySegment == LibrarySegmentPolicy.Segment.FAVORITES) {
                loadFavoritesList(fromSwipe = false)
            }
        }
        binding.favoritesFilterFolders.setOnClickListener {
            styleFavoritesFilterChips(foldersSelected = true)
            startActivity(Intent(this, FavoritesFoldersActivity::class.java))
        }
        binding.favoritesFilterEdit.setOnClickListener {
            if (!libraryLayoutList && librarySegmentSupportsBatchEdit()) {
                enterLibraryEditMode()
            }
        }
        binding.librarySelectAll.setOnClickListener { toggleSelectAllLibrary() }
        binding.libraryEditDone.setOnClickListener { exitLibraryEditMode(reload = true) }
        binding.libraryDeleteBar.setOnClickListener { confirmDeleteSelectedLibrary() }
        binding.librarySearchToggle.setOnClickListener { toggleLibrarySearch() }
        binding.librarySearchClear.setOnClickListener {
            binding.librarySearchInput.setText("")
            applyLibrarySearchQuery("")
            hideKeyboard()
        }
        binding.historyChipAll.setOnClickListener {
            historyFilterCriteria = HistoryFilterPolicy.Criteria()
            refreshHistoryFilterChips()
            if (mode == Mode.LIBRARY && librarySegment == LibrarySegmentPolicy.Segment.HISTORY) {
                loadHistoryList(fromSwipe = false)
            }
        }
        binding.historyChipEp10.setOnClickListener {
            historyFilterCriteria = historyFilterCriteria.copy(
                episodes = HistoryFilterPolicy.EpisodesMin.OVER_10,
            )
            refreshHistoryFilterChips()
            if (mode == Mode.LIBRARY && librarySegment == LibrarySegmentPolicy.Segment.HISTORY) {
                loadHistoryList(fromSwipe = false)
            }
        }
        binding.historyChipFilter.setOnClickListener { showHistoryFilterSheet() }
        binding.historyChipEdit.setOnClickListener {
            if (!libraryLayoutList && librarySegmentSupportsBatchEdit()) {
                enterLibraryEditMode()
            }
        }
        binding.librarySearchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                applyLibrarySearchQuery(binding.librarySearchInput.text?.toString().orEmpty())
                hideKeyboard()
                true
            } else {
                false
            }
        }
        // 头像只做展示，点击无反馈；账号与同步走下方独立入口
        binding.mineAccountEntry.setOnClickListener {
            startActivity(Intent(this, AccountSyncActivity::class.java))
        }
        // 短剧屋：设置入口已移到下方 tab，我的页不再有设置项
        // 短剧屋：我的页三宫格 —— 复用库页分段逻辑，不动选集/同步
        binding.mineGridFavorites.setOnClickListener {
            showLibrary(segment = LibrarySegmentPolicy.Segment.FAVORITES)
        }
        binding.mineGridHistory.setOnClickListener {
            showLibrary(segment = LibrarySegmentPolicy.Segment.HISTORY)
        }
        binding.mineGridOffline.setOnClickListener {
            showLibrary(segment = LibrarySegmentPolicy.Segment.OFFLINE)
        }
        binding.mineResumeCard.setOnClickListener { openMineResume() }
        binding.mineUpdateCard.setOnClickListener { UpdateActivity.start(this) }
        binding.mineReservationCard.setOnClickListener {
            startActivity(Intent(this, ReservationsActivity::class.java))
        }
        // 「我的」页各入口统一按压反馈，跟首页卡片手感一致
        listOf(
            binding.mineAccountEntry,
            binding.mineGridFavorites,
            binding.mineGridHistory,
            binding.mineGridOffline,
            binding.mineResumeCard,
            binding.mineUpdateCard,
            binding.mineReservationCard,
        ).forEach { it.attachPressFeedback() }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                container.redfruitAccount.status.collect { state ->
                    if (mode == Mode.MINE) renderMineAccount(state)
                    if (mode == Mode.LIBRARY &&
                        !state.favoritesLoading &&
                        state.favorites != null &&
                        librarySegment == LibrarySegmentPolicy.Segment.FAVORITES
                    ) {
                        val signature = state.favorites.hashCode().toString()
                        if (signature != lastCloudFavoritesSignature) {
                            lastCloudFavoritesSignature = signature
                            loadFavoritesList(fromSwipe = false)
                        }
                    }
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                if (isFinishing) return@repeatOnLifecycle
                showFirstRunNotice { }
            }
        }

        // 短剧屋 v1.7：首次启动先做布局迁移（覆盖安装老用户强制切到方案B三列海报），
        // 迁移完成再决定首屏，避免首屏在迁移前按旧列表模式渲染。
        lifecycleScope.launch {
            container.settings.migrateHomeLayoutToPosterOnce()
            if (isFinishing) return@launch
            if (savedInstanceState != null) {
                homeNav = HomeNav.entries.firstOrNull { it.name == savedInstanceState.getString(STATE_HOME_NAV) }
                    ?: HomeNav.RECOMMEND
                selectedCategoryId = savedInstanceState.getString(STATE_CATEGORY) ?: HomeCategory.ID_RECOMMEND
                librarySegment = LibrarySegmentPolicy.Segment.entries.firstOrNull {
                    it.name == savedInstanceState.getString(STATE_LIBRARY_SEGMENT)
                } ?: LibrarySegmentPolicy.Segment.FAVORITES
                mode = Mode.entries.firstOrNull {
                    it.name == savedInstanceState.getString(STATE_MODE)
                } ?: if (savedInstanceState.getBoolean(STATE_LIBRARY)) Mode.LIBRARY else Mode.HOME
                when (mode) {
                    Mode.MINE -> showMine()
                    Mode.LIBRARY -> showLibrary()
                    Mode.HOME -> when {
                        homeNav == HomeNav.SEARCH -> {
                            binding.searchInput.setText(savedInstanceState.getString(STATE_SEARCH).orEmpty())
                            runSearch()
                        }
                        else -> showHome()
                    }
                }
            } else if (intent.hasExtra(EXTRA_OPEN_LIBRARY_SEGMENT)) {
                showLibrary(segment = requestedLibrarySegment(intent))
            } else if (intent.getBooleanExtra(EXTRA_OPEN_LIBRARY_OFFLINE, false)) {
                showLibrary(segment = LibrarySegmentPolicy.Segment.OFFLINE)
            } else {
                // 任务栈被系统丢弃后再点图标：优先回到上次停的一级页面，
                // 而不是每次都从首页重新开始。超过 30 分钟按新一次使用处理。
                val snapshot = LastScreen.restore(this@MainActivity)
                val restored = snapshot?.let { item ->
                    Mode.entries.firstOrNull { it.name == item.mode }
                }
                if (snapshot != null && restored != null) {
                    librarySegment = LibrarySegmentPolicy.Segment.entries
                        .firstOrNull { it.name == snapshot.segment }
                        ?: LibrarySegmentPolicy.Segment.FAVORITES
                    mode = restored
                    when (restored) {
                        Mode.MINE -> showMine()
                        Mode.LIBRARY -> showLibrary()
                        Mode.HOME -> showHome()
                    }
                } else {
                    showHome()
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_MODE, mode.name)
        outState.putString(STATE_HOME_NAV, homeNav.name)
        outState.putString(STATE_CATEGORY, selectedCategoryId)
        outState.putBoolean(STATE_LIBRARY, mode == Mode.LIBRARY)
        outState.putString(STATE_LIBRARY_SEGMENT, librarySegment.name)
        outState.putString(STATE_SEARCH, lastQuery)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasExtra(EXTRA_OPEN_LIBRARY_SEGMENT)) {
            showLibrary(segment = requestedLibrarySegment(intent))
        } else if (intent.getBooleanExtra(EXTRA_OPEN_LIBRARY_OFFLINE, false)) {
            showLibrary(segment = LibrarySegmentPolicy.Segment.OFFLINE)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
    }

    override fun onPause() {
        // 只记录一级页面（首页 / 我的 / 收藏历史离线），用于任务栈被丢弃后的恢复
        LastScreen.save(this, mode.name, librarySegment.name)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        container.accountSync.onForeground()
        container.redfruitAccount.onForeground()
        if (recreateForDisplaySizeChange()) return
        applyLiquidGlassSample()
        if (WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
        // 从收藏夹页返回时恢复「全部」芯片（收藏夹是独立页入口）
        if (mode == Mode.LIBRARY && librarySegment == LibrarySegmentPolicy.Segment.FAVORITES) {
            styleFavoritesFilterChips(foldersSelected = false)
        }
        // 时间锁：额度用尽则锁住应用直至 PIN
        TimeLockGate.enforceIfBlocked(
            activity = this,
            timeLock = container.timeLock,
            finishIfCancel = false,
        )
        // 版本跃迁 / 安装后残留：首页恢复时再扫；仅当实际删掉更新包时 toast
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching {
                if (!startupApkCleanupDone) {
                    // 首次：无条件扫盘（与 Application 异步清盘经同一把锁汇合）
                    startupApkCleanupDone = true
                    UpdateApkInstaller.cleanupOnAppStart(this@MainActivity)
                } else {
                    UpdateApkInstaller.cleanupAfterVersionBumpIfNeeded(this@MainActivity)
                }
            }
            val shouldToast = UpdateApkInstaller.consumeDeletedToast(this@MainActivity)
            if (shouldToast) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        this@MainActivity,
                        R.string.update_apk_auto_deleted,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
        // 在线更新：每天最多静默检查一次，只写入待提示版本，不打断使用。
        // 按用户选中的更新通道检查：正式版通道只推正式版；测试版通道才检测 beta。
        lifecycleScope.launch(Dispatchers.IO) {
            if (RemoteUpdate.shouldAutoCheck(this@MainActivity)) {
                val channel = RemoteUpdate.channel(this@MainActivity)
                val result = runCatching {
                    RemoteUpdate.checkLatest(channel)
                }.getOrNull()
                when (result) {
                    is RemoteUpdate.CheckResult.Newer -> {
                        RemoteUpdate.markChecked(this@MainActivity)
                        RemoteUpdate.savePending(this@MainActivity, result.release)
                    }
                    is RemoteUpdate.CheckResult.UpToDate -> {
                        RemoteUpdate.markChecked(this@MainActivity)
                        RemoteUpdate.clearPending(this@MainActivity)
                    }
                    else -> Unit
                }
                withContext(Dispatchers.Main) { refreshMineUpdateCard() }
            }
        }
        if (WatchDisplaySettings.load(this) != lastDisplaySettings) {
            applyWatchChrome()
            if (mode == Mode.HOME) {
                applyHomeChrome()
                highlightHomeNav()
                if (homeNav == HomeNav.SEARCH) renderSearchChips() else renderSubChips()
            }
        }
        if (firstResume) {
            firstResume = false
            // 冷启动站内公告：拉一次 notice.json，有新公告且未读过则弹窗（含「去更新」入口）。
            // 延后一点，错开开屏/时间锁弹窗，避免首帧多个对话框叠在一起。
            lifecycleScope.launch {
                delay(900)
                if (isFinishing || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@launch
                val seen = container.settings.seenNoticeIdsNow()
                NoticePresenter.showNewNoticeIfAny(
                    activity = this@MainActivity,
                    seenIds = seen,
                    markSeen = { id -> container.settings.markNoticeSeen(id) },
                )
            }
            return
        }
        when (mode) {
            Mode.LIBRARY -> showLibrary()
            Mode.HOME -> refreshHomeLayoutIfNeeded()
            Mode.MINE -> showMine()
        }
    }

    /** 从设置返回时：布局样式变了则重刷首页内容布局。 */
    private fun refreshHomeLayoutIfNeeded() {
        lifecycleScope.launch {
            val style = container.settings.libraryLayoutStyleNow()
            if (mode != Mode.HOME || style == libraryLayoutStyle) return@launch
            libraryLayoutStyle = style
            when {
                homeNav == HomeNav.SEARCH && lastQuery.isNotBlank() -> runSearch()
                homeNav == HomeNav.SEARCH -> showSearchDiscovery()
                else -> showHome(forceReload = true)
            }
        }
    }

    /** 设置变化后重算首页边距。 */
    private fun applyWatchChrome() {
        lastDisplaySettings = WatchDisplaySettings.load(this)
        val round = WatchUi.useRoundLayout(this)
        val cornerSafe = WatchUi.needsCornerSafeInset(this)
        WatchUi.applySafePadding(
            binding.mainRoot,
            topChrome = binding.brandRow,
            bottomChrome = binding.tabBar,
            // 首页内容多，上下留白显得空：顶/底栏各收到约一半（2.22.2-beta）。
            // 旧版的 0.65/0.85 只缩放 preferred.top，会被 barVerticalInset 的自动下限
            // （13% 短边）顶回原位，等于没改；现在系数同时作用于下限与假想圆角半径，
            // 顶栏/底栏真正往屏幕边缘靠，左右内收同步收窄，中间内容区变大。
            topScale = 0.5f,
            bottomScale = 0.55f,
        )
        val listBottom = when {
            round -> WatchUi.dp(this, 14f)
            cornerSafe -> WatchUi.dp(this, 10f)
            else -> WatchUi.dp(this, 6f)
        }
        binding.seriesList.setPadding(
            binding.seriesList.paddingLeft,
            binding.seriesList.paddingTop,
            binding.seriesList.paddingRight,
            listBottom,
        )
        val emptyPad = when {
            round -> WatchUi.dp(this, 28f)
            cornerSafe -> WatchUi.dp(this, 22f)
            else -> WatchUi.dp(this, 20f)
        }
        binding.emptyView.setPadding(
            emptyPad,
            binding.emptyView.paddingTop,
            emptyPad,
            binding.emptyView.paddingBottom,
        )
        if (WatchUi.isCompactWatch(this)) {
            val compactRound = WatchUi.useCompactRoundHome(this)
            val h = WatchUi.dp(this, if (compactRound) 34f else 40f)
            binding.searchInput.layoutParams = binding.searchInput.layoutParams.apply { height = h }
            binding.searchButton.layoutParams = binding.searchButton.layoutParams.apply { height = h }
            binding.searchButton.minWidth = WatchUi.dp(this, if (compactRound) 42f else 52f)
            binding.searchButton.setPadding(
                WatchUi.dp(this, if (compactRound) 6f else 10f),
                0,
                WatchUi.dp(this, if (compactRound) 6f else 10f),
                0,
            )
            binding.searchButton.setTextSize(
                TypedValue.COMPLEX_UNIT_SP,
                if (compactRound) 10f else
                    resources.getDimension(R.dimen.watch_meta) / resources.displayMetrics.scaledDensity,
            )
            (binding.searchRow.layoutParams as? android.widget.LinearLayout.LayoutParams)?.let {
                it.topMargin = WatchUi.dp(this, if (compactRound) 2f else 6f)
                binding.searchRow.layoutParams = it
            }
            binding.searchInput.requestLayout()
            binding.searchButton.requestLayout()
        }
        applyCompactRoundChrome()
    }

    /**
     * 小圆屏首页紧凑尺寸：
     * - 顶部导航 26dp、分类芯片 26dp、搜索栏 34dp；
     * - 底部导航从圆屏 50dp 降到 38dp，腾出列表可视高度。
     * 非小圆屏恢复 XML 原始尺寸，避免首页/设置页切换时留下上一次的尺寸。
     */
    private fun applyCompactRoundChrome() {
        if (!WatchUi.useRoundLayout(this)) return
        val compact = WatchUi.useCompactRoundHome(this)
        binding.tabBar.layoutParams = binding.tabBar.layoutParams.apply {
            height = WatchUi.dp(this@MainActivity, if (compact) 38f else 50f)
        }
        listOf(binding.tabHome, binding.tabSwipe, binding.tabSettings, binding.tabSetup).forEach {
            it.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 9f else 10f)
            it.compoundDrawablePadding = WatchUi.dp(this, if (compact) 0f else 1f)
        }
        listOf(binding.navRecommend, binding.navRank, binding.navCategory, binding.navSearch).forEach {
            it.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 10f else 12f)
            it.minHeight = if (compact) WatchUi.dp(this, 26f) else
                resources.getDimensionPixelSize(R.dimen.watch_chip_min_h)
            val padH = WatchUi.dp(this, if (compact) 4f else 12f)
            val padV = WatchUi.dp(this, if (compact) 2f else 6f)
            it.setPadding(padH, padV, padH, padV)
            val lp = it.layoutParams as? android.widget.LinearLayout.LayoutParams
            if (lp != null) {
                lp.marginStart = when {
                    compact -> 0
                    it === binding.navRecommend -> 0
                    else -> WatchUi.dp(this, 4f)
                }
                it.layoutParams = lp
            }
        }
        (binding.homeNavScroll.layoutParams as? android.widget.LinearLayout.LayoutParams)?.let {
            it.topMargin = WatchUi.dp(this, if (compact) 2f else 6f)
            binding.homeNavScroll.layoutParams = it
        }
        (binding.categoryScroll.layoutParams as? android.widget.LinearLayout.LayoutParams)?.let {
            it.topMargin = WatchUi.dp(this, if (compact) 2f else 4f)
            binding.categoryScroll.layoutParams = it
        }
        binding.tabBar.requestLayout()
        binding.homeNavScroll.requestLayout()
        binding.categoryScroll.requestLayout()
    }

    /**
     * 按全局视觉风格给首页卡片挂玻璃或还原原背景：
     * 风格 0（原生）用回 bg_search/bg_tab_bar，风格 1/2 用通透液态玻璃。
     *
     * 2.22.2-beta：改为同步读 [PersonalLookCache]（Application 已预热），首帧就带玻璃，
     * 不再等协程读盘——否则首页首帧是原生深色卡片、玻璃晚几帧才补上。
     */
    private fun applyLiquidGlassSample() {
        val snapshot = PersonalLookCache.snapshot()
        if (snapshot == null) {
            // 风格已在 Application 首帧同步写入 PersonalGlassMode；这里仍先把玻璃挂上，
            // 不再等异步 warm 完成才挂，否则首帧是原生实心方角 + 黄色胶囊，过一会才变玻璃圆角。
            applyGlassChrome()
            lifecycleScope.launch {
                PersonalLookCache.warm(this@MainActivity, container.settings)
                applyLiquidGlassSample()
            }
            return
        }
        PersonalGlassMode.style = snapshot.style
        PersonalGlassMode.liveEnabled = snapshot.live
        PersonalGlassMode.blurStrength = snapshot.blurStrength.coerceIn(0f, 1f)
        applyGlassChrome()
    }

    /** 把首页各控件按当前 [PersonalGlassMode] 挂玻璃或还原原生。 */
    private fun applyGlassChrome() {
        binding.searchInput.applyGlassStyle(8f, R.drawable.bg_search)
        // 2.22.20-beta：首页「搜索」按钮（Button + backgroundTint=accent）在部分 ROM /
        // MaterialButton 上 backgroundTintList 读不到默认态 accent，applyGlassChips 漏掉，
        // 仍是实心金黄。这里按 id 显式挂强调玻璃（原生风格自动还原原背景与 tint）。
        binding.searchButton.applyGlassAccentBlock(10f)
        binding.tabBar.applyGlassStyle(16f, R.drawable.bg_tab_bar)
        // 我的页「收藏 / 历史 / 离线」胶囊：原背景是纯黑 #141416，玻璃风格下必须一起通透，
        // 否则整页只有这一条是实心黑块（用户反馈「p3 透明玻璃未覆盖全面」）。
        binding.mineGridRow.applyGlassStyle(24f, R.drawable.bg_mine_seg_bar)
        // 库页分段条同样是实心面板。
        binding.librarySegmentRow.applyGlassStyle(8f, R.drawable.bg_panel)
        // 头图横卡在 RecyclerView 里，单独刷新它，保持滚动位置不变。
        if (::adapter.isInitialized) adapter.refreshGlassStyle()
        // 玻璃挂载后立刻重放底栏选中态，确保首帧就是通透胶囊而非原生黄色块。
        replayBottomTabSelection()
    }

    private fun selectHomeNav(nav: HomeNav) {
        if (mode != Mode.HOME) {
            mode = Mode.HOME
            highlightBottomTabs(home = true)
        }
        if (homeNav == nav && lastQuery.isBlank() && nav != HomeNav.SEARCH) return
        // 离开当前首页流前落盘内存快照
        captureHomeFeedMemory()
        homeNav = nav
        lastQuery = ""
        binding.searchInput.setText("")
        applyHomeChrome()
        highlightHomeNav()
        when (nav) {
            HomeNav.SEARCH -> {
                adapter.showResumeHint = false
                binding.librarySegmentRow.visibility = View.GONE
                binding.favoritesFilterRow.visibility = View.GONE
                binding.searchInput.requestFocus()
                showSearchDiscovery()
            }
            HomeNav.RECOMMEND, HomeNav.RANK, HomeNav.CATEGORY -> {
                // 分类芯片还没拉到时 selectedCategoryId 仍是推荐页的 "recommend"，
                // 此时恢复快照会命中推荐流快照，把推荐内容留在分类页（芯片随后高亮真人剧）。
                // 分类页必须等题材就绪后再按真实分类恢复/加载。
                val canRestoreSnapshot = HomeNavPolicy.canRestoreSnapshot(nav, categoriesReady)
                selectedCategoryId = HomeNavPolicy.resolveSelectedCategoryId(
                    nav,
                    selectedCategoryId,
                    categories,
                )
                renderSubChips()
                binding.emptyView.visibility = View.GONE
                adapter.showResumeHint = false
                // 有快照：直接恢复列表+滚动，禁止 clear + 整页重拉（体感「冻结/重新刷了」）
                if (canRestoreSnapshot && restoreHomeFeedMemoryIfPresent(forceReload = false)) {
                    applyListLoading(ListLoadingPolicy.Indicator.NONE)
                    ensureCategoryChipsIfNeeded()
                    return
                }
                applyListLoading(ListLoadingPolicy.Indicator.CENTER)
                val token = beginListLoad(clearAdapter = true)
                listJob = lifecycleScope.launch {
                    try {
                        ensureHomeLayoutPreference()
                        if (token != listGeneration || mode != Mode.HOME) return@launch
                        loadHomeNavigation(token)
                    } catch (e: Exception) {
                        if (token != listGeneration || mode != Mode.HOME) return@launch
                        if (feedItems.isNotEmpty()) {
                            Toast.makeText(this@MainActivity, R.string.error_network, Toast.LENGTH_SHORT).show()
                        } else {
                            showHomeError(e)
                        }
                    } finally {
                        if (token == listGeneration) {
                            applyListLoading(ListLoadingPolicy.Indicator.NONE)
                        }
                    }
                }
            }
        }
    }

    private fun showHome(
        forceReload: Boolean = false,
        fromSwipe: Boolean = false,
        fadeDone: Boolean = false,
    ) {
        val switchingToHome = mode != Mode.HOME
        val aborted = abortFade()
        // 旧页先淡出到黑，再展开首页的搜索栏 / 分类栏：
        // 否则重排和淡出同帧，会看到「我的」内容被推到屏幕外
        if (switchingToHome && !fadeDone && !aborted && !fromSwipe &&
            WatchMotion.enabled() && binding.mineContent.isShown
        ) {
            fadeThrough(binding.mineContent) { showHome(forceReload, fromSwipe, fadeDone = true) }
            return
        }
        mode = Mode.HOME
        exitLibraryEditMode(reload = false)
        binding.libraryBackButton.visibility = View.GONE
        binding.librarySearchToggle.visibility = View.GONE
        binding.librarySearchRow.visibility = View.GONE
        binding.historyFilterChipScroll.visibility = View.GONE
        binding.libraryEditBar.visibility = View.GONE
        binding.libraryDeleteBar.visibility = View.GONE
        highlightBottomTabs(home = true)
        if (homeNav == HomeNav.SEARCH && !forceReload && !switchingToHome) {
            applyHomeChrome()
            highlightHomeNav()
            return
        }
        if (homeNav == HomeNav.SEARCH) {
            homeNav = HomeNav.RECOMMEND
        }
        lastQuery = ""
        binding.searchInput.setText("")
        applyHomeChrome()
        // 回到首页（往左退）：列表从左侧滑入；此时布局已经切到最终位置，不会再看到跳动
        if (switchingToHome && !fromSwipe) {
            binding.swipeRefresh.visibility = View.VISIBLE
            animatePageIn(binding.swipeRefresh, fromLeft = true)
        }
        highlightHomeNav()
        setPageTitle(getString(R.string.app_name))
        binding.emptyView.visibility = View.GONE
        adapter.showResumeHint = false

        // 已在首页且非强制：保留当前 feed，勿 beginListLoad（会 resetFeedState）
        if (!switchingToHome && !forceReload && !fromSwipe &&
            homeNav != HomeNav.SEARCH && feedItems.isNotEmpty() && adapter.itemCount > 0
        ) {
            applyListLoading(ListLoadingPolicy.Indicator.NONE)
            return
        }

        val retainKey = HomeFeedRetainPolicy.memoryKey(homeNav, selectedCategoryId)
        val hasRetain = retainKey != null && homeFeedMemory[retainKey]?.rows?.isNotEmpty() == true
        // 与旧行为一致：下拉 fromSwipe 不清空（原地整块替换）；仅强制硬刷新才 blank
        val hardReload = forceReload && !fromSwipe
        val clear = ListTabPolicy.shouldClearHomeAdapter(
            switchingToHome = switchingToHome,
            forceReload = hardReload,
            hasRetainedFeed = hasRetain,
        )

        if (!fromSwipe && !hardReload &&
            HomeFeedRetainPolicy.shouldRestore(forceReload = false, hasSnapshot = hasRetain)
        ) {
            if (restoreHomeFeedMemoryIfPresent(forceReload = false)) {
                applyListLoading(ListLoadingPolicy.Indicator.NONE)
                return
            }
        }

        if (fromSwipe || hardReload) {
            retainKey?.let { homeFeedMemory.remove(it) }
        }

        val hadContent = adapter.itemCount > 0
        applyListLoading(
            ListLoadingPolicy.choose(
                swipeRefreshing = fromSwipe || binding.swipeRefresh.isRefreshing,
                clearingList = clear,
                hasVisibleContent = hadContent && !clear,
            ),
        )
        val token = beginListLoad(clearAdapter = clear)
        if (clear) binding.seriesList.scrollToPosition(0)
        listJob = lifecycleScope.launch {
            try {
                ensureHomeLayoutPreference()
                if (token != listGeneration || mode != Mode.HOME) return@launch
                loadHomeNavigation(token, forceCategories = forceReload)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (token != listGeneration || mode != Mode.HOME) return@launch
                // 已有缓存/旧内容时只 Toast，勿清空（含冷启动先画缓存后刷网失败）
                if (feedItems.isNotEmpty()) {
                    if (hasWindowFocus()) {
                        Toast.makeText(this@MainActivity, R.string.error_network, Toast.LENGTH_SHORT).show()
                    }
                } else {
                    showHomeError(e)
                }
            } finally {
                if (token == listGeneration) {
                    applyListLoading(ListLoadingPolicy.Indicator.NONE)
                }
            }
        }
    }

    /** 读取与库共用的布局样式，并套到首页 RecyclerView。 */
    private suspend fun ensureHomeLayoutPreference() {
        libraryLayoutStyle = container.settings.libraryLayoutStyleNow()
        if (mode != Mode.HOME) return
        useSeriesAdapter(homePosterLayout(), span = homePosterSpan())
    }

    private suspend fun loadHomeNavigation(token: Int, forceCategories: Boolean = false) {
        // 推荐和榜单已有本地分类，只在题材页请求题材列表。
        if (homeNav == HomeNav.CATEGORY) {
            val categoriesOk = ensureCategories(token, force = forceCategories)
            if (!categoriesOk && HomeNavPolicy.genreCategories(categories).isEmpty()) {
                throw IllegalStateException(getString(R.string.error_network))
            }
        }
        if (token != listGeneration || mode != Mode.HOME) return
        selectedCategoryId = HomeNavPolicy.resolveSelectedCategoryId(homeNav, selectedCategoryId, categories)
        renderSubChips()
        if (homeNav == HomeNav.CATEGORY && HomeNavPolicy.genreCategories(categories).isEmpty()) {
            adapter.submit(emptyList())
            binding.emptyView.visibility = View.VISIBLE
            binding.emptyView.text = getString(R.string.empty_category)
            return
        }
        loadSelectedCategory(token)
    }

    /**
     * 拉取题材分类。`homeCategories()` 在请求失败时只会返回「推荐 + 榜单」兜底，
     * 不含题材；此时不能把 [categoriesReady] 置真，否则分类页会一直空选项，
     * 只能靠下拉刷新（force=true）碰运气——这正是用户反馈「分类有时要刷新才显示选项」的根因。
     * 刷新失败时也保留上一次成功的题材列表，不要用兜底列表覆盖掉。
     */
    private suspend fun ensureCategories(token: Int, force: Boolean = false): Boolean {
        if (!force && categoriesReady) return true
        val loaded = repo.homeCategories()
        if (token != listGeneration || mode != Mode.HOME) return false
        categories = HomeNavPolicy.mergeCategories(previous = categories, loaded = loaded)
        categoriesReady = HomeNavPolicy.categoriesReady(categories)
        if (categories.none { it.id == selectedCategoryId }) {
            selectedCategoryId = HomeCategory.ID_RECOMMEND
        }
        return categoriesReady
    }

    /** 快照恢复先返回时，分类列表若还没就绪要在后台补齐并重绘芯片（不打断当前列表）。 */
    private fun ensureCategoryChipsIfNeeded() {
        if (homeNav != HomeNav.CATEGORY || categoriesReady) return
        val token = listGeneration
        val previousCategoryId = selectedCategoryId
        lifecycleScope.launch {
            val ok = runCatching { ensureCategories(token) }.getOrDefault(false)
            if (!ok || token != listGeneration || mode != Mode.HOME || homeNav != HomeNav.CATEGORY) {
                return@launch
            }
            selectedCategoryId = HomeNavPolicy.resolveSelectedCategoryId(
                homeNav,
                selectedCategoryId,
                categories,
            )
            renderSubChips()
            highlightCategoryChips()
            // 芯片就绪后选中的分类换成了真实题材：快照显示的是旧内容，必须重新加载该分类
            if (selectedCategoryId != previousCategoryId) {
                val reloadToken = beginListLoad(clearAdapter = true)
                applyListLoading(ListLoadingPolicy.Indicator.CENTER)
                launch reload@ {
                    try {
                        loadSelectedCategory(reloadToken)
                    } catch (e: Exception) {
                        if (reloadToken != listGeneration || mode != Mode.HOME) return@reload
                        showHomeError(e)
                    } finally {
                        if (reloadToken == listGeneration) {
                            applyListLoading(ListLoadingPolicy.Indicator.NONE)
                        }
                    }
                }
            }
        }
    }

    private fun showHomeError(e: Exception) {
        adapter.submit(emptyList())
        binding.emptyView.visibility = View.VISIBLE
        binding.emptyView.text = e.message ?: getString(R.string.error_network)
        // 首页在开屏下方加载时，错误留在首页状态文案里。
        if (hasWindowFocus()) {
            Toast.makeText(
                this,
                binding.emptyView.text,
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    /** 同一时刻只亮一种加载指示器（中心圈 / 下拉圈 / 无）。 */
    private fun applyListLoading(indicator: ListLoadingPolicy.Indicator) {
        listLoading = indicator
        centerLoadingDelayJob?.cancel()
        centerLoadingDelayJob = null
        when (indicator) {
            ListLoadingPolicy.Indicator.NONE -> {
                binding.loading.visibility = View.GONE
                if (binding.swipeRefresh.isRefreshing) {
                    binding.swipeRefresh.isRefreshing = false
                }
            }
            ListLoadingPolicy.Indicator.CENTER -> {
                // 先藏圈：短于 CENTER_DELAY_MS 的缓存/快网首屏不闪半圈
                binding.loading.visibility = View.GONE
                if (binding.swipeRefresh.isRefreshing) {
                    binding.swipeRefresh.isRefreshing = false
                }
                centerLoadingDelayJob = lifecycleScope.launch {
                    delay(ListLoadingPolicy.CENTER_DELAY_MS)
                    if (listLoading == ListLoadingPolicy.Indicator.CENTER) {
                        binding.loading.visibility = View.VISIBLE
                    }
                }
            }
            ListLoadingPolicy.Indicator.REFRESH -> {
                binding.loading.visibility = View.GONE
                if (!binding.swipeRefresh.isRefreshing) {
                    binding.swipeRefresh.isRefreshing = true
                }
            }
        }
    }

    /** 列表已有内容时藏中心遮罩，避免「有行还叠大圈」。 */
    private fun hideCenterLoadingIfContentVisible() {
        if (adapter.itemCount <= 0) return
        val next = ListLoadingPolicy.afterContentShown(listLoading)
        if (next != listLoading) applyListLoading(next)
    }

    private fun applyHomeChrome() {
        val home = mode == Mode.HOME
        val compactRound = home && WatchUi.useCompactRoundHome(this)
        binding.mineContent.visibility = View.GONE
        binding.swipeRefresh.visibility = View.VISIBLE
        binding.homeNavScroll.visibility =
            if (HomeNavPolicy.showHomeNavChrome(home)) View.VISIBLE else View.GONE
        binding.brandRow.visibility =
            if (RoundHomeLayoutPolicy.showBrandRow(compactRound)) View.VISIBLE else View.GONE
        binding.librarySegmentRow.visibility = View.GONE
        binding.favoritesFilterRow.visibility = View.GONE
        binding.searchRow.visibility =
            if (home && RoundHomeLayoutPolicy.showSearchRow(compactRound, homeNav)) {
                View.VISIBLE
            } else {
                View.GONE
            }
        binding.categoryScroll.visibility =
            if (home && RoundHomeLayoutPolicy.showCategoryChips(compactRound, homeNav)) {
                View.VISIBLE
            } else {
                View.GONE
            }
        binding.navSearch.visibility =
            if (RoundHomeLayoutPolicy.showTopSearchTab(compactRound)) View.VISIBLE else View.GONE
        binding.pageSubtitle.visibility = View.GONE
        if (home && homeNav == HomeNav.SEARCH) {
            renderSearchChips()
        }
    }

    private fun showMine(fadeDone: Boolean = false) {
        val switching = mode != Mode.MINE
        val aborted = abortFade()
        if (mode == Mode.HOME) captureHomeFeedMemory()
        // 旧页先淡出到黑，再换布局：
        // 切「我的」要收起搜索栏 / 分类栏，内容区会整体上移；
        // 若把重排和淡出放在同一帧，就会看到首页"跳"到上方。
        if (switching && !fadeDone && !aborted &&
            WatchMotion.enabled() && binding.swipeRefresh.isShown
        ) {
            fadeThrough(binding.swipeRefresh) { showMine(fadeDone = true) }
            return
        }
        mode = Mode.MINE
        exitLibraryEditMode(reload = false)
        beginListLoad(clearAdapter = false)
        highlightBottomTabs(mine = true)
        hideKeyboard()
        setPageTitle(getString(R.string.tab_mine))
        binding.homeNavScroll.visibility = View.GONE
        binding.searchRow.visibility = View.GONE
        binding.categoryScroll.visibility = View.GONE
        binding.librarySegmentRow.visibility = View.GONE
        binding.favoritesFilterRow.visibility = View.GONE
        binding.libraryBackButton.visibility = View.GONE
        binding.librarySearchToggle.visibility = View.GONE
        binding.librarySearchRow.visibility = View.GONE
        binding.historyFilterChipScroll.visibility = View.GONE
        binding.libraryEditBar.visibility = View.GONE
        binding.libraryDeleteBar.visibility = View.GONE
        binding.pageSubtitle.visibility = View.GONE
        binding.emptyView.visibility = View.GONE
        binding.loading.visibility = View.GONE
        binding.swipeRefresh.visibility = View.GONE
        binding.mineContent.visibility = View.VISIBLE
        renderMineAccount(container.redfruitAccount.status.value)
        refreshMineResume()
        refreshMineUpdateCard()
        refreshMineReservationCard()
        if (switching && !aborted) {
            animatePageIn(binding.mineContent, fromLeft = false)
        } else {
            WatchMotion.settle(binding.mineContent)
        }
    }

    /** 新剧预约入口摘要：已登录时轻量拉取云端未读文案，未登录显示引导。 */
    private fun refreshMineReservationCard() {
        binding.mineReservationSummary.text = getString(R.string.mine_reservation_summary)
        if (!container.redfruitAccount.hasCloudSession()) return
        lifecycleScope.launch {
            val summary = withContext(Dispatchers.IO) {
                runCatching { container.redfruitAccount.reservationUnreadSummary() }.getOrNull()
            }
            if (mode == Mode.MINE && !summary.isNullOrBlank()) {
                binding.mineReservationSummary.text = summary
            }
        }
    }

    /** 有静默检查发现的待更新版本时显示入口，否则整行隐藏。 */
    private fun refreshMineUpdateCard() {
        val version = RemoteUpdate.pendingVersion(this)
        if (version == null) {
            binding.mineUpdateCard.visibility = View.GONE
            return
        }
        binding.mineUpdateTitle.text = getString(R.string.mine_update_title, version)
        binding.mineUpdateCard.visibility = View.VISIBLE
    }

    private fun renderMineAccount(state: RedfruitAccountState) {
        val name = state.accountName?.takeIf { it.isNotBlank() }
        binding.mineAccountName.text = name ?: getString(
            if (state.restoring) R.string.mine_account_title else R.string.mine_account_sign_in,
        )
        binding.mineAccountHint.setText(
            when {
                name != null -> getString(R.string.mine_account_connected)
                state.restoring -> getString(R.string.mine_account_loading)
                else -> getString(R.string.mine_account_cloud_hint)
            },
        )
        binding.mineAccountAvatar.bindAccountAvatar(
            if (name != null) state.accountAvatarUrl else null,
        )
        binding.mineAccountEntryHint.setText(
            when {
                name != null && state.favorites != null && state.history != null ->
                    getString(
                        R.string.mine_account_signed_in,
                        name,
                        state.favorites.size,
                        state.history.size,
                    )
                name != null -> getString(R.string.mine_account_connected)
                state.restoring -> getString(R.string.mine_account_loading)
                else -> getString(R.string.mine_account_cloud_hint)
            },
        )
        // 本机还没记录时用云端历史兜底；本机有记录则始终以本机为准
        if (mineResumeItem == null) {
            val cloud = state.history.orEmpty().firstOrNull {
                it.episodeId.isNotBlank() || it.episodeNumber > 0
            }
            if (cloud != null) {
                mineResumeItem = cloud
                renderMineResume()
            }
        }
    }

    /** 每次回到「我的」重读本机历史：刚看完一集回来，卡片要跟着变。 */
    private fun refreshMineResume() {
        lifecycleScope.launch {
            val local = withContext(Dispatchers.IO) {
                runCatching { repo.recentHistory().firstOrNull() }.getOrNull()
            }
            val cloud = container.redfruitAccount.status.value.history.orEmpty().firstOrNull {
                it.episodeId.isNotBlank() || it.episodeNumber > 0
            }
            mineResumeItem = local ?: cloud
            renderMineResume()
        }
    }

    private fun renderMineResume() {
        val item = mineResumeItem
        if (item == null) {
            binding.mineResumeCard.visibility = View.GONE
            return
        }
        binding.mineResumeCard.visibility = View.VISIBLE
        val title = item.seriesTitle.ifBlank { getString(R.string.mine_resume_title) }
        binding.mineResumeSubtitle.text = if (item.episodeNumber > 0) {
            getString(R.string.mine_resume_meta, title, item.episodeNumber)
        } else {
            title
        }
    }

    private fun openMineResume() {
        val item = mineResumeItem ?: return
        lifecycleScope.launch {
            if (container.timeLock.isBlocked()) {
                TimeLockGate.showLockDialog(this@MainActivity, container.timeLock)
                return@launch
            }
            val canResume = item.episodeId.isNotBlank() || item.episodeNumber > 0
            val intent = if (canResume) {
                Intent(this@MainActivity, PlayerActivity::class.java).apply {
                    putExtra(PlayerActivity.EXTRA_SERIES_ID, item.seriesId)
                    putExtra(PlayerActivity.EXTRA_SERIES_TITLE, item.seriesTitle)
                    putExtra(PlayerActivity.EXTRA_COVER, item.cover)
                    putExtra(PlayerActivity.EXTRA_SOURCE, item.source)
                    putExtra(PlayerActivity.EXTRA_EPISODE_ID, item.episodeId.takeIf { it.isNotBlank() })
                    putExtra(PlayerActivity.EXTRA_EPISODE_NUMBER, item.episodeNumber)
                    putExtra(
                        PlayerActivity.EXTRA_START_POSITION_MS,
                        repo.resumePositionMs(item),
                    )
                }
            } else {
                Intent(this@MainActivity, DetailActivity::class.java).apply {
                    putExtra(DetailActivity.EXTRA_SERIES_ID, item.seriesId)
                    putExtra(DetailActivity.EXTRA_SERIES_TITLE, item.seriesTitle)
                    putExtra(DetailActivity.EXTRA_COVER, item.cover)
                    putExtra(DetailActivity.EXTRA_SOURCE, item.source)
                }
            }
            startActivity(intent)
        }
    }

    /**
     * 系统返回：先退编辑态，再按层级回退；停在一级菜单（首页推荐 / 我的）时
     * 只提示，不退出，2 秒内再按一次才真正退出。
     */
    private fun handleSystemBack() {
        if (libraryEditMode) {
            exitLibraryEditMode(reload = true)
            return
        }
        when (mode) {
            // 收藏 / 历史 / 离线属于二级，退回「我的」
            Mode.LIBRARY -> showMine()
            // 「我的」是一级菜单，和首页一样需要连按两次才退出
            Mode.MINE -> confirmExit()
            Mode.HOME -> when {
                homeNav == HomeNav.SEARCH && lastQuery.isNotBlank() -> {
                    // 从搜索结果退回搜索发现页，并把输入框清空
                    binding.searchInput.setText("")
                    showSearchDiscovery()
                }
                homeNav != HomeNav.RECOMMEND -> selectHomeNav(HomeNav.RECOMMEND)
                else -> confirmExit()
            }
        }
    }

    private fun confirmExit() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastBackAt <= 2000L) {
            // 默认只把任务移到后台：页面实例与进程都保留，再点图标直接回到原处，
            // 不会重新冷启动、重新拉首页。关掉「退出后保留后台」才真正结束。
            if (WatchDisplaySettings.load(this).keepAlive && moveTaskToBack(true)) {
                Toast.makeText(this, R.string.back_to_background_hint, Toast.LENGTH_SHORT).show()
            } else {
                finish()
            }
            return
        }
        lastBackAt = now
        Toast.makeText(this, R.string.back_exit_hint, Toast.LENGTH_SHORT).show()
    }

    /**
     * 页内一级切换（首页 / 我的 / 库页）：新内容从 [fromLeft] 指定的一侧滑入一小段并淡入。
     *
     * 注意 [WatchMotion.Slide] 表示**运动方向**：从左侧进入 = 向右运动 = [WatchMotion.Slide.RIGHT]。
     * 这里用 [fromLeft] 把"从哪边进来"讲清楚，避免再被 fromRight 绕晕。
     *
     * 不能用 view.animate()：手表 ROM 把 animator_duration_scale 置 0，
     * ValueAnimator 会直接跳到终态，看起来就是硬切。改走 [WatchMotion] 的帧驱动。
     */
    private fun animatePageIn(view: View, fromLeft: Boolean) {
        WatchMotion.enter(
            view = view,
            from = if (fromLeft) WatchMotion.Slide.RIGHT else WatchMotion.Slide.LEFT,
            // 位移只做一小段：淡出淡入已经交代了"换页"，再推满屏会显得晃
            distanceDp = 12f,
            durationMs = PAGE_FADE_IN_MS,
            startAlpha = 0f,
        )
    }

    /**
     * 顶部标题换字：先换文本再轻微上浮淡入，避免大标题"啪"一下跳成另一串字。
     * 文本没变（同一 Tab 再点）时不动，避免反复闪。
     */
    private fun setPageTitle(text: CharSequence) {
        if (binding.brandTitle.text == text) return
        binding.brandTitle.text = text
        WatchMotion.enter(
            view = binding.brandTitle,
            from = WatchMotion.Slide.UP,
            distanceDp = 4f,
            durationMs = 180L,
            startAlpha = 0.25f,
        )
    }

    /**
     * 一级页面切换的"淡出 → 换布局 → 淡入"。
     *
     * 为什么不能两层同时淡：首页 / 「我的」的顶栏高度不同，切页时内容区会整体
     * 上下重排；若让重排和透明度变化发生在同一帧，就会看到旧页"跳到上方"再消失。
     * 这里先把旧页淡到全黑，在全黑那一帧换布局，再让新页淡入，任何一帧都只有
     * 一层可见，也不存在重影。
     */
    /**
     * 打断正在进行的淡出：两层都落到静止态，并按当前 mode 恢复可见性。
     * 返回是否确实打断了一次淡出，调用方据此跳过重播，避免连点把转场排队。
     */
    private fun abortFade(): Boolean {
        if (!pageFading) return false
        pageFading = false
        WatchMotion.settle(binding.mineContent)
        WatchMotion.settle(binding.swipeRefresh)
        val mineVisible = mode == Mode.MINE
        binding.mineContent.visibility = if (mineVisible) View.VISIBLE else View.GONE
        binding.swipeRefresh.visibility = if (mineVisible) View.GONE else View.VISIBLE
        return true
    }

    private fun fadeThrough(outgoing: View, onReveal: () -> Unit) {
        pageFading = true
        WatchMotion.fadeOut(outgoing, durationMs = PAGE_FADE_OUT_MS) {
            pageFading = false
            outgoing.visibility = View.GONE
            onReveal()
        }
    }

    /** 新一批内容到达：可见卡片依次从下方浮现，避免"啪"一下铺满。 */
    private fun playListEnter() {
        val list = binding.seriesList
        if (!WatchMotion.enabled()) {
            WatchMotion.settle(list)
            return
        }
        // 列表容器本身先回到静止态（清掉上一轮残留的位移），只让卡片逐张进场
        WatchMotion.settle(list)
        val visible = list.childCount
        if (visible <= 0) {
            WatchMotion.enter(
                view = list,
                from = WatchMotion.Slide.UP,
                distanceDp = 10f,
                durationMs = 200L,
                startAlpha = 0.3f,
            )
            return
        }
        val children = (0 until minOf(visible, 8)).mapNotNull { list.getChildAt(it) }
        WatchMotion.staggerEnter(
            views = children,
            from = WatchMotion.Slide.UP,
            distanceDp = 9f,
            durationMs = 210L,
            startAlpha = 0.25f,
            stepMs = 24L,
            max = 8,
        )
    }

    private fun highlightHomeNav() {
        val muted = ContextCompat.getColor(this, R.color.text_secondary)
        val gold = ContextCompat.getColor(this, R.color.accent)
        val glass = PersonalGlassMode.glassEnabled
        fun style(view: TextView, selected: Boolean) {
            view.isSelected = selected
            if (glass) {
                // 玻璃风格下不能写回原生金线/金黄字：否则切走再切回「推荐」时
                // 选中块会从玻璃胶囊变回金线（用户反馈「推荐的玻璃卡片切换之后就没了」）。
                if (selected) {
                    // 圆角与原生 bg_top_tab_active 的 14dp 对齐，避免切回时形状从 10f 变方
                    view.applyGlassAccentBlock(14f)
                    view.setTextColor(GlassForeground.frostedColor(0xFFFFFFFF.toInt()))
                } else {
                    view.setBackgroundResource(R.drawable.bg_nav_idle)
                    view.setTextColor(GlassForeground.frostedColor(0xFF9A9A9A.toInt()))
                }
                view.paint.isFakeBoldText = selected
                view.invalidate()
                return
            }
            // 短剧屋原生：首页导航用「文字 + 底部金线」，不做实心色块
            view.setTextColor(if (selected) gold else muted)
            view.setBackgroundResource(
                if (selected) R.drawable.bg_nav_underline else R.drawable.bg_nav_idle,
            )
            view.paint.isFakeBoldText = selected
            view.invalidate()
        }
        style(binding.navRecommend, homeNav == HomeNav.RECOMMEND)
        style(binding.navRank, homeNav == HomeNav.RANK)
        style(binding.navCategory, homeNav == HomeNav.CATEGORY)
        style(binding.navSearch, homeNav == HomeNav.SEARCH)
    }

    /** 切换列表内容源时调用：作废首页 feed 与进行中的列表协程。 */
    private fun beginListLoad(clearAdapter: Boolean): Int {
        listJob?.cancel()
        resetFeedState()
        val token = ++listGeneration
        if (clearAdapter) {
            listEnterPending = true
            adapter.submit(emptyList())
        }
        return token
    }

    private fun resetFeedState() {
        feedJob?.cancel()
        feedGeneration++
        feedItems.clear()
        feedPage = 0
        feedOffset = 0
        feedSession = ""
        feedHasMore = false
        feedRankBase = 0
        feedLoadMoreUi = HomeFeedLoadMoreUi.State.HIDDEN
        setFeedLoadingMore(false)
    }

    /** 续页 / 首屏后台凑批时底部「正在加载…」；不碰 scroll，不 clear 列表。 */
    private fun setFeedLoadingMore(loading: Boolean) {
        feedSlowHintJob?.cancel()
        feedSlowHintJob = null
        feedLoadingMore = loading
        if (loading) {
            feedLoadMoreUi = HomeFeedLoadMoreUi.State.LOADING
            refreshFeedLoadingFooter()
            val gen = feedGeneration
            feedSlowHintJob = lifecycleScope.launch {
                delay(HomeFeedLoadMoreUi.SLOW_HINT_MS)
                if (!feedLoadingMore || feedGeneration != gen) return@launch
                if (mode != Mode.HOME || homeNav == HomeNav.SEARCH) return@launch
                feedLoadMoreUi = HomeFeedLoadMoreUi.State.SLOW
                refreshFeedLoadingFooter()
            }
        } else if (feedLoadMoreUi != HomeFeedLoadMoreUi.State.FAILED) {
            feedLoadMoreUi = HomeFeedLoadMoreUi.State.HIDDEN
            refreshFeedLoadingFooter()
        } else {
            refreshFeedLoadingFooter()
        }
    }

    /** 续页失败：保留 hasMore，页脚可点重试；禁止静默藏 footer。 */
    private fun showFeedLoadMoreFailed() {
        feedSlowHintJob?.cancel()
        feedSlowHintJob = null
        feedLoadingMore = false
        feedLoadMoreUi = HomeFeedLoadMoreUi.State.FAILED
        refreshFeedLoadingFooter()
    }

    private fun retryFeedLoadMore() {
        if (mode != Mode.HOME || homeNav == HomeNav.SEARCH) return
        if (!feedHasMore) return
        // 取消仍在跑的阻塞请求协程，避免迟到结果与新一轮打架
        feedJob?.cancel()
        feedLoadingMore = false
        feedLoadMoreUi = HomeFeedLoadMoreUi.State.HIDDEN
        loadMoreFeed()
    }

    private fun refreshFeedLoadingFooter() {
        val show = mode == Mode.HOME &&
            homeNav != HomeNav.SEARCH &&
            adapter.contentItemCount() > 0 &&
            feedLoadMoreUi != HomeFeedLoadMoreUi.State.HIDDEN
        if (!show) {
            adapter.setLoadingFooter(HomeFeedLoadMoreUi.State.HIDDEN)
        } else {
            adapter.setLoadingFooter(feedLoadMoreUi)
        }
    }

    private data class HomeFeedMemory(
        val nav: HomeNav,
        val categoryId: String,
        val rows: List<HomeRow>,
        val feedItems: List<Series>,
        val feedPage: Int,
        val feedOffset: Int,
        val feedSession: String,
        val feedHasMore: Boolean,
        val feedRankBase: Int,
        val layoutStyle: LibraryLayoutStyle,
        val firstVisiblePosition: Int,
        val scrollOffsetPx: Int,
    )

    /** 离开首页流前调用：保存 adapter 行 + 分页游标 + 滚动位置。 */
    private fun captureHomeFeedMemory() {
        if (homeNav == HomeNav.SEARCH) return
        val key = HomeFeedRetainPolicy.memoryKey(homeNav, selectedCategoryId) ?: return
        if (feedItems.isEmpty() && adapter.itemCount <= 0) return
        val rows = adapter.snapshotRows()
        if (rows.isEmpty()) return
        val lm = binding.seriesList.layoutManager
        val pos = firstVisibleItemPosition().coerceAtLeast(0)
        val child = lm?.findViewByPosition(pos)
        val offset = child?.top ?: 0
        homeFeedMemory[key] = HomeFeedMemory(
            nav = homeNav,
            categoryId = selectedCategoryId,
            rows = rows,
            feedItems = feedItems.toList(),
            feedPage = feedPage,
            feedOffset = feedOffset,
            feedSession = feedSession,
            feedHasMore = feedHasMore,
            feedRankBase = feedRankBase,
            layoutStyle = libraryLayoutStyle,
            firstVisiblePosition = pos,
            scrollOffsetPx = offset,
        )
    }

    /**
     * 若有对应导航/分类的内存快照则恢复并返回 true。
     * 不调用 [beginListLoad]，避免 reset 游标；作废进行中的加载协程。
     */
    private fun restoreHomeFeedMemoryIfPresent(forceReload: Boolean): Boolean {
        if (forceReload || homeNav == HomeNav.SEARCH) return false
        val key = HomeFeedRetainPolicy.memoryKey(homeNav, selectedCategoryId) ?: return false
        val mem = homeFeedMemory[key] ?: return false
        if (mem.rows.isEmpty() && mem.feedItems.isEmpty()) return false
        if (!HomeFeedRetainPolicy.shouldRestore(forceReload = false, hasSnapshot = true)) return false

        listJob?.cancel()
        feedJob?.cancel()
        listGeneration++
        feedGeneration++
        feedLoadMoreUi = HomeFeedLoadMoreUi.State.HIDDEN
        setFeedLoadingMore(false)

        feedItems.clear()
        feedItems += mem.feedItems
        feedPage = mem.feedPage
        feedOffset = mem.feedOffset
        feedSession = mem.feedSession
        feedHasMore = mem.feedHasMore
        feedRankBase = mem.feedRankBase

        useSeriesAdapter(homePosterLayout(), span = homePosterSpan())
        val rows = if (mem.layoutStyle == libraryLayoutStyle) {
            mem.rows
        } else {
            // 布局偏好变了：用条目重建行，仍保留滚动意图
            buildHomeRowsForRestore(mem)
        }
        adapter.submit(rows)
        adapter.setLoadingFooter(HomeFeedLoadMoreUi.State.HIDDEN)
        binding.emptyView.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        binding.seriesList.post {
            val lm = binding.seriesList.layoutManager ?: return@post
            val pos = mem.firstVisiblePosition.coerceAtLeast(0)
            if (lm is LinearLayoutManager) {
                lm.scrollToPositionWithOffset(pos, mem.scrollOffsetPx)
            } else {
                // 瀑布流（StaggeredGrid）不支持按 offset 恢复，回到该项即可
                lm.scrollToPosition(pos)
            }
        }
        applyListLoading(ListLoadingPolicy.Indicator.NONE)
        return true
    }

    private fun buildHomeRowsForRestore(mem: HomeFeedMemory): List<HomeRow> {
        if (mem.nav == HomeNav.RECOMMEND) {
            val fresh = mem.feedItems
            val rows = mutableListOf<HomeRow>()
            val banners = HomeNavPolicy.bannerSeriesList(fresh)
            if (banners.isNotEmpty()) {
                rows += HomeRow.Banner(banners, pageIndex = 0)
            }
            rows += HomeRow.Header(title = getString(R.string.section_for_you))
            rows += HomeNavPolicy.recommendListSeries(fresh).map { homeContentRow(it) }
            return rows
        }
        val cat = categories.firstOrNull { it.id == mem.categoryId }
            ?: when (mem.nav) {
                HomeNav.RANK -> HomeNavPolicy.rankCategories(categories).firstOrNull()
                HomeNav.CATEGORY -> HomeNavPolicy.genreCategories(categories).firstOrNull()
                else -> null
            }
        // 分类芯片尚未就绪时，不能把分类快照回退成推荐布局（会渲染 Banner + 为你推荐），
        // 沿用快照里的分类标题与条目重建，等芯片补齐后再按真实分类刷新。
        if (cat == null) {
            if (mem.rows.isEmpty()) return mem.rows
            val savedHeader = mem.rows.filterIsInstance<HomeRow.Header>().firstOrNull()
            val rows = mutableListOf<HomeRow>()
            if (savedHeader != null) rows += savedHeader
            rows += mem.feedItems.map { homeContentRow(it) }
            return rows
        }
        val fresh = mem.feedItems
        val rows = mutableListOf<HomeRow>()
        rows += HomeRow.Header(
            title = cat.label,
            subtitle = if (cat.isRank) getString(R.string.rank_header_hint) else "",
        )
        rows += if (cat.isRank) {
            fresh.mapIndexed { index, series -> homeContentRow(series, rank = index + 1) }
        } else {
            fresh.map { homeContentRow(it) }
        }
        return rows
    }

    private suspend fun loadSelectedCategory(listToken: Int = listGeneration) {
        if (mode != Mode.HOME || listToken != listGeneration) return
        if (homeNav == HomeNav.SEARCH) return
        val cat = categories.firstOrNull { it.id == selectedCategoryId }
            ?: when (homeNav) {
                HomeNav.RANK -> HomeNavPolicy.rankCategories(categories).firstOrNull()
                HomeNav.CATEGORY -> HomeNavPolicy.genreCategories(categories).firstOrNull()
                else -> HomeCategory.recommend()
            }
            ?: return
        selectedCategoryId = cat.id
        highlightCategoryChips()
        scrollSelectedChipIntoView()
        resetFeedState()
        val feedToken = feedGeneration
        // 缓存作占位；网络在内存里凑满首屏后整块替换——禁止逐页 append「几个几个出来」。
        setFeedLoadingMore(true)
        try {
            val batch = coroutineScope {
                val network = async {
                    runCatching {
                        fetchFeedPage(cat, page = 1, offset = 0, sessionId = "")
                    }
                }
                paintHomeFeedCacheIfNeeded(cat, listToken, feedToken)
                // 缓存已上屏：底部给出「正在加载…」，避免干等无提示
                refreshFeedLoadingFooter()
                if (!canMutateHomeFeed(listToken, feedToken)) {
                    network.cancel()
                    return@coroutineScope null
                }
                val first = network.await().getOrElse { throw it }
                if (!canMutateHomeFeed(listToken, feedToken)) return@coroutineScope null
                FeedPagingPolicy.accumulateForFirstPaint(first) { previous ->
                    fetchFeedPage(
                        cat,
                        page = previous.page + 1,
                        offset = previous.nextOffset,
                        sessionId = previous.sessionId,
                    )
                }
            }
            if (batch == null || !canMutateHomeFeed(listToken, feedToken)) {
                if (feedToken == feedGeneration) setFeedLoadingMore(false)
                return
            }
            val hadVisible = adapter.contentItemCount() > 0
            val forceScrollTop = binding.swipeRefresh.isRefreshing
            val scrolled = !forceScrollTop && homeListScrolledAwayFromTop()
            // 缓存已出画且用户已往下滚：禁止迟到整块替换 + scrollToPosition(0)（体感约数秒后跳顶重刷）
            if (HomeFeedRetainPolicy.shouldApplyLateNetworkReplace(hadVisible, scrolled)) {
                applyFeedPage(
                    cat,
                    batch,
                    append = false,
                    resetScroll = HomeFeedRetainPolicy.shouldResetScrollOnReplace(
                        hadVisibleContent = hadVisible,
                        forceScrollTop = forceScrollTop,
                    ),
                )
            }
            persistHomeFeedCache(cat, batch)
        } finally {
            if (feedToken == feedGeneration) setFeedLoadingMore(false)
        }
    }

    /** 首页列表是否已滚离顶部（含 Banner 下一行）。 */
    private fun homeListScrolledAwayFromTop(): Boolean {
        val lm = binding.seriesList.layoutManager ?: return false
        val first = firstVisibleItemPosition()
        if (first > 0) return true
        if (first < 0) return false
        val child = lm.findViewByPosition(first) ?: return false
        return child.top < -binding.seriesList.paddingTop
    }

    /** 首个可见项位置：兼容 Grid/Linear 与瀑布流 StaggeredGrid。 */
    private fun firstVisibleItemPosition(): Int = when (val lm = binding.seriesList.layoutManager) {
        is StaggeredGridLayoutManager -> lm.findFirstVisibleItemPositions(null).minOrNull() ?: 0
        is LinearLayoutManager -> lm.findFirstVisibleItemPosition()
        else -> 0
    }

    /** 末个可见项位置：兼容 Grid/Linear 与瀑布流 StaggeredGrid。 */
    private fun lastVisibleItemPosition(): Int = when (val lm = binding.seriesList.layoutManager) {
        is StaggeredGridLayoutManager -> lm.findLastVisibleItemPositions(null).maxOrNull() ?: 0
        is LinearLayoutManager -> lm.findLastVisibleItemPosition()
        else -> 0
    }

    /** 空列表时同步读出上次首页内容并立刻提交；失败忽略。 */
    private suspend fun paintHomeFeedCacheIfNeeded(
        cat: HomeCategory,
        listToken: Int,
        feedToken: Int,
    ) {
        if (adapter.itemCount > 0) return
        val cached = withContext(Dispatchers.IO) {
            container.homeFeedCache.read(cat.id)
        } ?: return
        if (!canMutateHomeFeed(listToken, feedToken)) return
        applyFeedPage(cat, cached, append = false)
    }

    private fun persistHomeFeedCache(cat: HomeCategory, page: com.duanjuwu.watch.data.model.CatalogPage) {
        if (page.items.isEmpty()) return
        lifecycleScope.launch(Dispatchers.IO) {
            container.homeFeedCache.write(cat.id, page)
        }
    }

    private fun canMutateHomeFeed(listToken: Int, feedToken: Int): Boolean {
        return mode == Mode.HOME &&
            homeNav != HomeNav.SEARCH &&
            listToken == listGeneration &&
            feedToken == feedGeneration
    }

    private suspend fun fetchFeedPage(
        cat: HomeCategory,
        page: Int,
        offset: Int,
        sessionId: String,
    ): com.duanjuwu.watch.data.model.CatalogPage = when {
        cat.isRecommend -> {
            val default = repo.recommend(page = page, offset = offset, sessionId = sessionId)
            // 按用户偏好实时召回，与默认推荐按 3:1 混排；游标仍随默认流续页，翻页可持续召回新内容
            if (!container.agentTaste.preferenceActive()) {
                default
            } else {
                val preferred = container.agentTaste.recallPreference(
                    repo = repo,
                    excludeIds = (default.items.map { it.id } + feedItems.map { it.id }).toSet(),
                    page = page,
                )
                val mixed = com.duanjuwu.watch.data.agent.AgentPreferenceFeed.interleave(
                    preferred = preferred,
                    default = default.items,
                    ratio = com.duanjuwu.watch.data.agent.AgentPreferenceFeed.INTEREST_RATIO,
                ) { it.id }
                default.copy(items = mixed)
            }
        }
        cat.isRank -> repo.rank(
            rankKey = cat.rankKey.orEmpty(),
            page = page,
            offset = offset,
            sessionId = sessionId,
        )
        else -> repo.category(
            filters = cat.filters,
            withSelector = false,
            offset = offset,
            sessionId = sessionId,
        )
    }

    private fun applyFeedPage(
        cat: HomeCategory,
        page: com.duanjuwu.watch.data.model.CatalogPage,
        append: Boolean,
        resetScroll: Boolean = true,
    ) {
        if (mode != Mode.HOME || homeNav == HomeNav.SEARCH) return
        val seen = if (append) feedItems.mapTo(HashSet()) { it.id } else HashSet()
        val fresh = page.items.filter { seen.add(it.id) }
        if (append) {
            val advanced = page.nextOffset > feedOffset
            feedOffset = page.nextOffset.coerceAtLeast(feedOffset)
            feedSession = page.sessionId.ifBlank { feedSession }
            feedPage = page.page
            if (fresh.isEmpty()) {
                feedHasMore = page.hasMore && advanced
                return
            }
            val startRank = feedRankBase + feedItems.size
            feedItems += fresh
            feedHasMore = page.hasMore && advanced
            binding.emptyView.visibility = View.GONE
            val rows = if (cat.isRank) {
                fresh.mapIndexed { index, series ->
                    homeContentRow(series, rank = startRank + index + 1)
                }
            } else {
                // 推荐 Banner 已占首条：续页跟当前布局（三列海报或列表）
                fresh.map { homeContentRow(it) }
            }
            adapter.appendRows(rows)
            hideCenterLoadingIfContentVisible()
        } else {
            feedItems.clear()
            feedItems += fresh
            feedOffset = page.nextOffset
            feedSession = page.sessionId
            feedPage = page.page
            feedHasMore = page.hasMore
            feedRankBase = 0
            val rows = mutableListOf<HomeRow>()
            if (cat.isRecommend) {
                // Banner + 全部海报同一 submit；条目不扣给 Banner，避免二次插入 drip。
                val banners = HomeNavPolicy.bannerSeriesList(fresh)
                if (banners.isNotEmpty()) {
                    rows += HomeRow.Banner(banners, pageIndex = 0)
                }
                rows += HomeRow.Header(title = getString(R.string.section_for_you))
                rows += HomeNavPolicy.recommendListSeries(fresh).map { homeContentRow(it) }
            } else {
                rows += HomeRow.Header(
                    title = cat.label,
                    subtitle = if (cat.isRank) getString(R.string.rank_header_hint) else "",
                )
                rows += if (cat.isRank) {
                    fresh.mapIndexed { index, series -> homeContentRow(series, rank = index + 1) }
                } else {
                    fresh.map { homeContentRow(it) }
                }
            }
            adapter.submit(rows)
            if (resetScroll) {
                binding.seriesList.scrollToPosition(0)
            }
            val empty = fresh.isEmpty()
            binding.emptyView.visibility = if (empty) View.VISIBLE else View.GONE
            binding.emptyView.text = when {
                !empty -> ""
                cat.isRank -> getString(R.string.empty_rank)
                else -> getString(R.string.empty_category)
            }
            if (!empty) hideCenterLoadingIfContentVisible()
        }
    }

    /**
     * 首页内容行：跟库同一偏好。
     * 列表 → [HomeRow.Item]（左侧序号）；三列 → [HomeRow.Poster]（封面名次角标）。
     */
    private fun homeContentRow(
        series: com.duanjuwu.watch.data.model.Series,
        rank: Int? = null,
    ): HomeRow {
        if (libraryLayoutList) {
            return HomeRow.Item(series, rank = rank)
        }
        return HomeRow.Poster(
            series = series,
            totalEpisodes = series.episodeCount.takeIf { it > 0 },
            rank = rank?.takeIf { it > 0 },
        )
    }

    /** 海报行（宫格 / 瀑布流搜索结果共用）。 */
    private fun posterRow(
        series: com.duanjuwu.watch.data.model.Series,
        rank: Int? = null,
    ): HomeRow.Poster = HomeRow.Poster(
        series = series,
        totalEpisodes = series.episodeCount.takeIf { it > 0 },
        rank = rank?.takeIf { it > 0 },
    )

    private fun maybeLoadMoreFeed() {
        if (mode != Mode.HOME || homeNav == HomeNav.SEARCH || lastQuery.isNotBlank()) return
        if (!HomeFeedLoadMoreUi.allowAutoPrefetch(feedLoadMoreUi, feedHasMore, feedLoadingMore)) {
            return
        }
        // 瀑布流用 StaggeredGridLayoutManager，不是 LinearLayoutManager，必须单独取末项位置
        val last = lastVisibleItemPosition()
        if (!FeedPagingPolicy.shouldPrefetch(last, adapter.contentItemCount())) return
        loadMoreFeed()
    }

    private fun loadMoreFeed() {
        if (mode != Mode.HOME || homeNav == HomeNav.SEARCH || !feedHasMore || feedLoadingMore) return
        val cat = categories.firstOrNull { it.id == selectedCategoryId } ?: return
        setFeedLoadingMore(true)
        val listToken = listGeneration
        val feedToken = feedGeneration
        val nextPage = feedPage + 1
        val offset = feedOffset
        val session = feedSession
        feedJob?.cancel()
        feedJob = lifecycleScope.launch {
            // OkHttp 阻塞 execute 不响应 withTimeout；独立 watchdog 到点切失败 UI
            var settled = false
            val watchdog = launch {
                delay(HomeFeedLoadMoreUi.HARD_TIMEOUT_MS)
                if (!settled && canMutateHomeFeed(listToken, feedToken) && feedLoadingMore) {
                    showFeedLoadMoreFailed()
                }
            }
            try {
                val page = fetchFeedPage(cat, page = nextPage, offset = offset, sessionId = session)
                settled = true
                watchdog.cancel()
                if (!canMutateHomeFeed(listToken, feedToken)) return@launch
                // 迟到成功：即使已显示失败页脚，仍可追加并收起
                applyFeedPage(cat, page, append = true)
                setFeedLoadingMore(false)
            } catch (e: CancellationException) {
                settled = true
                watchdog.cancel()
                throw e
            } catch (_: Exception) {
                // 保留 hasMore；页脚失败可点重试——禁止静默卡死
                settled = true
                watchdog.cancel()
                if (canMutateHomeFeed(listToken, feedToken)) {
                    showFeedLoadMoreFailed()
                }
            }
        }
    }

    private fun selectCategory(category: HomeCategory) {
        if (mode != Mode.HOME || homeNav == HomeNav.SEARCH) return
        if (selectedCategoryId == category.id && lastQuery.isBlank()) return
        captureHomeFeedMemory()
        selectedCategoryId = category.id
        lastQuery = ""
        binding.searchInput.setText("")
        highlightCategoryChips()
        scrollSelectedChipIntoView()
        binding.emptyView.visibility = View.GONE
        // 换芯片：优先恢复该分类快照；没有再整页拉
        if (restoreHomeFeedMemoryIfPresent(forceReload = false)) {
            applyListLoading(ListLoadingPolicy.Indicator.NONE)
            return
        }
        applyListLoading(ListLoadingPolicy.Indicator.CENTER)
        val token = beginListLoad(clearAdapter = true)
        listJob = lifecycleScope.launch {
            try {
                if (token != listGeneration || mode != Mode.HOME) return@launch
                loadSelectedCategory(token)
            } catch (e: Exception) {
                if (token != listGeneration || mode != Mode.HOME) return@launch
                adapter.submit(
                    listOf(
                        HomeRow.Header(
                            title = category.label,
                            subtitle = if (category.isRank) getString(R.string.rank_header_hint) else "",
                        ),
                    ),
                )
                binding.emptyView.visibility = View.VISIBLE
                binding.emptyView.text = when {
                    category.isRank -> e.message ?: getString(R.string.empty_rank)
                    else -> e.message ?: getString(R.string.error_network)
                }
            } finally {
                if (token == listGeneration) {
                    applyListLoading(ListLoadingPolicy.Indicator.NONE)
                }
            }
        }
    }

    private fun renderSubChips() {
        visibleChipCategories = HomeNavPolicy.chipsFor(homeNav, categories)
        binding.categoryRow.removeAllViews()
        if (visibleChipCategories.isEmpty()) {
            categoryChipViews = emptyList()
            binding.categoryScroll.visibility = View.GONE
            return
        }
        binding.categoryScroll.visibility = View.VISIBLE
        val compact = WatchUi.isCompactWatch(this)
        val compactRound = WatchUi.useCompactRoundHome(this)
        val round = WatchUi.useRoundLayout(this)
        val endPad = if (compactRound) WatchUi.dp(this, 6f) else if (round) WatchUi.dp(this, 10f) else WatchUi.dp(this, 2f)
        binding.categoryScroll.setPadding(endPad, 0, endPad, 0)
        val padH = if (compactRound) WatchUi.dp(this, 7f) else if (compact) WatchUi.dp(this, 8f) else resources.getDimensionPixelSize(R.dimen.watch_chip_pad_h)
        val padV = if (compactRound) WatchUi.dp(this, 2f) else if (compact) WatchUi.dp(this, 5f) else resources.getDimensionPixelSize(R.dimen.watch_chip_pad_v)
        val gap = WatchUi.dp(this, if (compactRound) 2f else if (compact) 3f else 4f)
        val textSp = if (compact) 10f else 11f
        val chipMinH = if (compactRound) WatchUi.dp(this, 26f) else
            resources.getDimensionPixelSize(R.dimen.watch_chip_min_h)
        categoryChipViews = visibleChipCategories.map { cat ->
            TextView(this).apply {
                text = cat.label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp)
                setPadding(padH, padV, padH, padV)
                setTextColor(ContextCompat.getColorStateList(this@MainActivity, R.color.chip_text))
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_chip_outline)
                isSelected = cat.id == selectedCategoryId
                minHeight = chipMinH
                gravity = android.view.Gravity.CENTER
                includeFontPadding = false
                setOnClickListener { selectCategory(cat) }
                val lp = android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                )
                lp.marginEnd = gap
                binding.categoryRow.addView(this, lp)
            }
        }
        binding.categoryScroll.post { scrollSelectedChipIntoView() }
    }

    private fun highlightCategoryChips() {
        categoryChipViews.forEachIndexed { index, view ->
            val cat = visibleChipCategories.getOrNull(index) ?: return@forEachIndexed
            view.isSelected = cat.id == selectedCategoryId
        }
    }

    private fun scrollSelectedChipIntoView() {
        val index = visibleChipCategories.indexOfFirst { it.id == selectedCategoryId }
        if (index < 0) return
        val child = binding.categoryRow.getChildAt(index) ?: return
        binding.categoryScroll.post {
            val scroll = binding.categoryScroll
            val left = child.left - scroll.paddingLeft
            val right = child.right + scroll.paddingRight
            val visibleLeft = scroll.scrollX
            val visibleRight = visibleLeft + scroll.width
            when {
                left < visibleLeft -> scroll.smoothScrollTo(left, 0)
                right > visibleRight -> scroll.smoothScrollTo(right - scroll.width, 0)
            }
        }
    }

    private fun runSearch(fromSwipe: Boolean = false) {
        val query = binding.searchInput.text?.toString().orEmpty().trim()
        if (query.isEmpty()) {
            showSearchDiscovery(fromSwipe = fromSwipe)
            return
        }
        hideKeyboard()
        mode = Mode.HOME
        homeNav = HomeNav.SEARCH
        highlightBottomTabs(home = true)
        highlightHomeNav()
        lastQuery = query
        applyHomeChrome()
        binding.searchRow.visibility = View.VISIBLE
        binding.emptyView.visibility = View.GONE
        applyListLoading(
            ListLoadingPolicy.choose(
                swipeRefreshing = fromSwipe || binding.swipeRefresh.isRefreshing,
                clearingList = true,
                hasVisibleContent = false,
            ),
        )
        adapter.showResumeHint = false
        val token = beginListLoad(clearAdapter = true)
        listJob = lifecycleScope.launch {
            try {
                // 搜索结果跟随「个性化显示」：列表 / 宫格 / 瀑布流
                useSeriesAdapter(libraryPosterLayout(), span = flowSpan)
                if (token != listGeneration || mode != Mode.HOME) return@launch
                val page = repo.search(query, page = 1)
                if (token != listGeneration || mode != Mode.HOME) return@launch
                val rows = mutableListOf<HomeRow>()
                rows += HomeRow.Header(getString(R.string.app_section))
                rows += page.items.map { posterRow(it) }
                adapter.submit(rows)
                ensurePostersVisible()
                binding.emptyView.visibility = if (page.items.isEmpty()) View.VISIBLE else View.GONE
                binding.emptyView.text =
                    if (page.items.isEmpty()) getString(R.string.empty_search_result) else ""
            } catch (e: Exception) {
                if (token != listGeneration || mode != Mode.HOME) return@launch
                adapter.submit(emptyList())
                binding.emptyView.visibility = View.VISIBLE
                binding.emptyView.text = e.message ?: getString(R.string.error_network)
                Toast.makeText(
                    this@MainActivity,
                    e.message ?: getString(R.string.error_network),
                    Toast.LENGTH_LONG,
                ).show()
            } finally {
                if (token == listGeneration) {
                    applyListLoading(ListLoadingPolicy.Indicator.NONE)
                }
            }
        }
    }

    private fun showSearchDiscovery(fromSwipe: Boolean = false) {
        mode = Mode.HOME
        homeNav = HomeNav.SEARCH
        lastQuery = ""
        highlightBottomTabs(home = true)
        highlightHomeNav()
        applyHomeChrome()
        binding.searchRow.visibility = View.VISIBLE
        binding.emptyView.visibility = View.GONE
        adapter.showResumeHint = false
        applyListLoading(
            ListLoadingPolicy.choose(
                swipeRefreshing = fromSwipe || binding.swipeRefresh.isRefreshing,
                clearingList = true,
                hasVisibleContent = false,
            ),
        )
        val token = beginListLoad(clearAdapter = true)
        listJob = lifecycleScope.launch {
            try {
                ensureHomeLayoutPreference()
                ensureCategories(token)
                if (token != listGeneration || mode != Mode.HOME || homeNav != HomeNav.SEARCH) {
                    return@launch
                }
                renderSearchChips()
                val rankKey = rankKeyForSearchChip(searchChipId)
                val hotPage = repo.rank(
                    rankKey = rankKey,
                    page = 1,
                    offset = hotBatchOffset,
                    sessionId = "",
                )
                val discoverPage = when (searchChipId) {
                    SEARCH_CHIP_COMIC -> repo.rank(
                        rankKey = "hot-comic-drama",
                        page = 1,
                        offset = 0,
                        sessionId = "",
                    )
                    SEARCH_CHIP_ROMANCE, SEARCH_CHIP_COSTUME -> {
                        val genre = genreCategoryForChip(searchChipId)
                        if (genre != null) {
                            repo.category(
                                filters = genre.filters,
                                withSelector = false,
                                offset = 0,
                                sessionId = "",
                            )
                        } else {
                            repo.recommend(page = 1, offset = 0, sessionId = "")
                        }
                    }
                    else -> repo.recommend(page = 1, offset = 0, sessionId = "")
                }
                if (token != listGeneration || mode != Mode.HOME || homeNav != HomeNav.SEARCH) {
                    return@launch
                }
                val hotItems = hotPage.items.take(8)
                val discoverItems = discoverPage.items.take(12)
                val rows = mutableListOf<HomeRow>()
                rows += HomeRow.Header(
                    title = getString(R.string.hot_search),
                    actionLabel = getString(R.string.hot_search_refresh),
                    onAction = { refreshHotBatch() },
                )
                rows += hotItems.mapIndexed { index, series ->
                    HomeRow.SearchHotWord(
                        rank = index + 1 + (hotBatchOffset % 50).coerceAtMost(20),
                        title = series.title,
                        series = series,
                    )
                }
                if (discoverItems.isNotEmpty()) {
                    rows += HomeRow.Header(title = getString(R.string.discovery_picks))
                    rows += HomeRow.SearchDiscoveryStrip(discoverItems)
                }
                adapter.submit(rows)
                val empty = rows.none { it is HomeRow.SearchHotWord || it is HomeRow.SearchDiscoveryStrip }
                binding.emptyView.visibility = if (empty) View.VISIBLE else View.GONE
                binding.emptyView.text = getString(R.string.empty_search)
            } catch (e: Exception) {
                if (token != listGeneration || mode != Mode.HOME) return@launch
                adapter.submit(emptyList())
                binding.emptyView.visibility = View.VISIBLE
                binding.emptyView.text = e.message ?: getString(R.string.error_network)
            } finally {
                if (token == listGeneration) {
                    applyListLoading(ListLoadingPolicy.Indicator.NONE)
                }
            }
        }
    }

    private fun refreshHotBatch() {
        if (mode != Mode.HOME || homeNav != HomeNav.SEARCH) return
        hotBatchOffset += 8
        showSearchDiscovery()
    }

    private fun renderSearchChips() {
        val chips = listOf(
            SEARCH_CHIP_ALL to getString(R.string.chip_all),
            SEARCH_CHIP_SHORT to getString(R.string.chip_short),
            SEARCH_CHIP_COMIC to getString(R.string.chip_comic),
            SEARCH_CHIP_ROMANCE to getString(R.string.chip_romance),
            SEARCH_CHIP_COSTUME to getString(R.string.chip_costume),
        )
        binding.categoryRow.removeAllViews()
        val compactRound = WatchUi.useCompactRoundHome(this)
        // 小圆屏搜索页优先保留输入框和结果列表的可视高度，搜索热度/品类芯片不展示。
        binding.categoryScroll.visibility = if (compactRound) View.GONE else View.VISIBLE
        val compact = WatchUi.isCompactWatch(this)
        val padH = if (compactRound) WatchUi.dp(this, 7f) else if (compact) WatchUi.dp(this, 8f) else resources.getDimensionPixelSize(R.dimen.watch_chip_pad_h)
        val padV = if (compactRound) WatchUi.dp(this, 2f) else if (compact) WatchUi.dp(this, 5f) else resources.getDimensionPixelSize(R.dimen.watch_chip_pad_v)
        val gap = WatchUi.dp(this, if (compactRound) 2f else if (compact) 3f else 4f)
        val textSp = if (compact) 10f else 11f
        val chipMinH = if (compactRound) WatchUi.dp(this, 26f) else
            resources.getDimensionPixelSize(R.dimen.watch_chip_min_h)
        chips.forEach { (id, label) ->
            val view = TextView(this).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp)
                setPadding(padH, padV, padH, padV)
                setTextColor(ContextCompat.getColorStateList(this@MainActivity, R.color.chip_text))
                background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_chip_outline)
                isSelected = id == searchChipId
                minHeight = chipMinH
                gravity = android.view.Gravity.CENTER
                includeFontPadding = false
                setOnClickListener {
                    if (searchChipId == id) return@setOnClickListener
                    searchChipId = id
                    hotBatchOffset = 0
                    renderSearchChips()
                    showSearchDiscovery()
                }
                val lp = android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                )
                lp.marginEnd = gap
                binding.categoryRow.addView(this, lp)
            }
        }
        categoryChipViews = emptyList()
        visibleChipCategories = emptyList()
    }

    private fun rankKeyForSearchChip(chipId: String): String = when (chipId) {
        SEARCH_CHIP_COMIC -> "hot-comic-drama"
        SEARCH_CHIP_SHORT -> "hot-real-drama"
        else -> "hot-drama"
    }

    private fun genreCategoryForChip(chipId: String): HomeCategory? {
        val needle = when (chipId) {
            SEARCH_CHIP_ROMANCE -> "爱情"
            SEARCH_CHIP_COSTUME -> "古装"
            else -> return null
        }
        return HomeNavPolicy.genreCategories(categories).firstOrNull { it.label.contains(needle) }
    }

    private fun showLibrary(
        fromSwipe: Boolean = false,
        segment: LibrarySegmentPolicy.Segment = librarySegment,
        fadeDone: Boolean = false,
    ) {
        val previousSegment = librarySegment
        val switching = mode == Mode.MINE
        val switchingSegment = mode == Mode.LIBRARY && segment != previousSegment
        val aborted = abortFade()
        // 旧页先淡出到黑，再换顶栏（我的 → 库页时顶栏高度不同，同帧换会看到内容跳）
        if (switching && !fadeDone && !aborted &&
            WatchMotion.enabled() && binding.mineContent.isShown
        ) {
            fadeThrough(binding.mineContent) { showLibrary(fromSwipe, segment, fadeDone = true) }
            return
        }
        if (mode == Mode.HOME) captureHomeFeedMemory()
        mode = Mode.LIBRARY
        if (segment != LibrarySegmentPolicy.Segment.OFFLINE) {
            offlineAdapter.closeSeries()
        }
        if (segment != librarySegment) {
            exitLibraryEditMode(reload = false)
        }
        librarySegment = segment
        if (segment != LibrarySegmentPolicy.Segment.FAVORITES) {
            lastCloudFavoritesSignature = null
        }
        highlightBottomTabs(library = true)
        hideKeyboard()
        // 从「我的」进入库页（往右走）：上层「我的」淡出，列表从右侧归位；
        // 已在库页时切换收藏 / 历史 / 离线：往右切从右侧进，往左切从左侧进，与左右滑动一致
        binding.mineContent.visibility = View.GONE
        binding.swipeRefresh.visibility = View.VISIBLE
        if (switching && !aborted) {
            animatePageIn(binding.swipeRefresh, fromLeft = false)
        } else if (switchingSegment && !fromSwipe) {
            animatePageIn(
                binding.swipeRefresh,
                fromLeft = segment.ordinal < previousSegment.ordinal,
            )
        }
        binding.homeNavScroll.visibility = View.GONE
        binding.searchRow.visibility = View.GONE
        binding.categoryScroll.visibility = View.GONE
        binding.librarySegmentRow.visibility = View.VISIBLE
        binding.librarySearchToggle.visibility = View.VISIBLE
        // 库页从「我的」进入，顶栏给出返回键，避免进收藏/历史/离线后无路可退
        binding.libraryBackButton.visibility = View.VISIBLE
        refreshLibrarySearchRowVisibility()
        highlightLibrarySegment(librarySegment)
        refreshFavoritesFilterRow()
        // 短剧屋四 Tab：标题跟随分段（收藏 / 历史 / 离线缓存），不再是笼统的「库」
        setPageTitle(
            getString(
                when (librarySegment) {
                    LibrarySegmentPolicy.Segment.FAVORITES -> R.string.tab_favorites
                    LibrarySegmentPolicy.Segment.HISTORY -> R.string.tab_history
                    LibrarySegmentPolicy.Segment.OFFLINE -> R.string.offline_title
                },
            ),
        )
        lifecycleScope.launch {
            libraryLayoutStyle = container.settings.libraryLayoutStyleNow()
            if (mode != Mode.LIBRARY) return@launch
            // 收藏 / 历史跟随「个性化显示」：列表 / 宫格 / 瀑布流
            when (librarySegment) {
                LibrarySegmentPolicy.Segment.OFFLINE -> {
                    binding.historyFilterChipScroll.visibility = View.GONE
                    binding.pageSubtitle.visibility =
                        if (libraryEditMode) View.GONE else View.VISIBLE
                    binding.pageSubtitle.text = getString(R.string.offline_subtitle)
                    loadOfflineCacheList(fromSwipe)
                }
                LibrarySegmentPolicy.Segment.HISTORY -> {
                    binding.pageSubtitle.visibility = View.GONE
                    refreshHistoryFilterChips()
                    binding.historyFilterChipScroll.visibility =
                        if (libraryEditMode) View.GONE else View.VISIBLE
                    useSeriesAdapter(libraryPosterLayout(), span = flowSpan)
                    loadHistoryList(fromSwipe)
                }
                LibrarySegmentPolicy.Segment.FAVORITES -> {
                    binding.historyFilterChipScroll.visibility = View.GONE
                    binding.pageSubtitle.visibility = View.GONE
                    useSeriesAdapter(libraryPosterLayout(), span = flowSpan)
                    loadFavoritesList(fromSwipe)
                }
            }
        }
    }

    /** 列表布局形态：对齐宫格 / 错落瀑布流 / 单列列表。 */
    private enum class PosterLayout { GRID, WATERFALL, LIST }

    /** 首页：与库/搜索共用「个性化显示」三选一（列表 / 对齐宫格 / 阶梯瀑布流）。 */
    private fun homePosterLayout(): PosterLayout = libraryPosterLayout()

    /** 库页/搜索/首页：跟随「个性化显示」三选一（列表 / 宫格 / 瀑布流）。 */
    private fun libraryPosterLayout(): PosterLayout = when (libraryLayoutStyle) {
        LibraryLayoutStyle.LIST -> PosterLayout.LIST
        LibraryLayoutStyle.GRID -> PosterLayout.GRID
        LibraryLayoutStyle.WATERFALL -> PosterLayout.WATERFALL
    }

    /** 首页海报列数：瀑布流用双列（同库页，阶梯才错得开）；宫格沿用首页列数（大屏 4 / 标准 3 / 手表 2）。 */
    private fun homePosterSpan(): Int =
        if (homePosterLayout() == PosterLayout.WATERFALL) flowSpan else homeSpan

    /** 对齐宫格的统一封面高度（dp）：按列数定一档，所有卡片等高，行列严格对齐。 */
    private fun alignedGridHeightDp(span: Int): Int = when {
        span <= 2 -> 150
        span == 3 -> 178
        else -> 205
    }

    private fun useSeriesAdapter(
        layout: PosterLayout = PosterLayout.WATERFALL,
        span: Int = flowSpan,
    ) {
        if (binding.seriesList.adapter !== adapter) {
            binding.seriesList.adapter = adapter
        }
        applyPosterLayout(layout, span)
    }

    private fun useOfflineAdapter() {
        if (binding.seriesList.adapter !== offlineAdapter) {
            binding.seriesList.adapter = offlineAdapter
        }
        applyPosterLayout(PosterLayout.LIST, flowSpan)
    }

    private fun applyPosterLayout(layout: PosterLayout, span: Int = flowSpan) {
        val current = binding.seriesList.layoutManager
        when (layout) {
            PosterLayout.GRID -> {
                val targetSpan = span.coerceAtLeast(1)
                if (current !is GridLayoutManager || current.spanCount != targetSpan) {
                    posterSpan = targetSpan
                    swapLayoutManager(
                        GridLayoutManager(this, targetSpan).apply {
                            spanSizeLookup = posterSpanLookup
                        },
                    )
                } else {
                    posterSpan = targetSpan
                    current.spanSizeLookup = posterSpanLookup
                }
                adapter.posterUniformHeightDp = alignedGridHeightDp(targetSpan)
            }
            PosterLayout.WATERFALL -> {
                adapter.posterUniformHeightDp = 0
                if (current !is StaggeredGridLayoutManager ||
                    current.spanCount != span
                ) {
                    swapLayoutManager(
                        StaggeredGridLayoutManager(
                            span,
                            StaggeredGridLayoutManager.VERTICAL,
                        ).apply {
                            // 封面按原图比例撑高，关掉空隙补整，避免错落被抹平
                            gapStrategy = StaggeredGridLayoutManager.GAP_HANDLING_NONE
                        },
                    )
                }
            }
            PosterLayout.LIST -> {
                adapter.posterUniformHeightDp = 0
                if (current !is LinearLayoutManager || current is GridLayoutManager) {
                    swapLayoutManager(LinearLayoutManager(this))
                }
            }
        }
    }

    /**
     * 换 LayoutManager 时清一次复用池：池里旧 view 带着上一种 Manager 的
     * LayoutParams，瀑布流的 fullSpan 会被静默忽略，标题行就只占半行。
     */
    private fun swapLayoutManager(lm: RecyclerView.LayoutManager) {
        binding.seriesList.layoutManager = lm
        binding.seriesList.recycledViewPool.clear()
    }

    /**
     * 瀑布流兜底：个别 ROM 上 Staggered 若没排出任何子项，400ms 后自动退回
     * 两列等高网格，宁可整齐也不留空白页。
     */
    private fun ensurePostersVisible() {
        binding.seriesList.postDelayed({
            val lm = binding.seriesList.layoutManager
            if (lm is StaggeredGridLayoutManager &&
                adapter.itemCount > 0 &&
                binding.seriesList.childCount == 0
            ) {
                posterSpan = flowSpan
                adapter.posterUniformHeightDp = alignedGridHeightDp(flowSpan)
                swapLayoutManager(
                    GridLayoutManager(this, flowSpan).apply {
                        spanSizeLookup = posterSpanLookup
                    },
                )
            }
        }, 400L)
    }

    private val posterSpanLookup = object : GridLayoutManager.SpanSizeLookup() {
        override fun getSpanSize(position: Int): Int =
            adapter.spanSizeFor(position, posterSpan)
    }

    private fun loadOfflineCacheList(fromSwipe: Boolean) {
        binding.emptyView.visibility = View.GONE
        applyListLoading(
            ListLoadingPolicy.choose(
                swipeRefreshing = fromSwipe || binding.swipeRefresh.isRefreshing,
                clearingList = true,
                hasVisibleContent = offlineAdapter.itemCount > 1 || adapter.itemCount > 0,
            ),
        )
        val token = beginListLoad(clearAdapter = false)
        if (!offlineAdapter.isDrilledIn()) {
            binding.seriesList.scrollToPosition(0)
        }
        listJob = lifecycleScope.launch {
            try {
                val summary = withContext(Dispatchers.IO) { container.videoCache.spaceSummary() }
                val groups = withContext(Dispatchers.IO) { container.videoCache.listSeriesGroups() }
                    .filter { matchesLibrarySearch(it.seriesTitle) }
                if (token != listGeneration || mode != Mode.LIBRARY ||
                    librarySegment != LibrarySegmentPolicy.Segment.OFFLINE
                ) {
                    return@launch
                }
                offlineGroupsSnapshot = groups
                val drilled = offlineAdapter.isDrilledIn()
                val usePoster = !drilled
                if (usePoster) {
                    // 三列：与历史/收藏同一套勾选批量编辑（封面勾选，底栏删除，不盖红「删除」字）
                    adapter.selectionMode = libraryEditMode
                    val coverById = buildMap {
                        repo.favorites().forEach { put(it.seriesId, it.cover) }
                        repo.recentHistory().forEach {
                            if (it.seriesId !in this) put(it.seriesId, it.cover)
                        }
                    }
                    useSeriesAdapter(libraryPosterLayout(), span = flowSpan)
                    val posters = groups.map { group ->
                        HomeRow.Poster(
                            series = Series(
                                id = group.seriesId,
                                title = group.seriesTitle,
                                cover = com.duanjuwu.watch.data.CoverUrls.normalize(
                                    coverById[group.seriesId].orEmpty(),
                                ),
                                episodeCount = group.episodeCount,
                                source = SeriesSource.APP,
                            ),
                            totalEpisodes = group.episodeCount.takeIf { it > 0 },
                            metaLabel = group.sizeLabel,
                            selected = group.seriesId in librarySelectedIds,
                        )
                    }
                    libraryPosterSnapshot = posters
                    adapter.submit(posters)
                    ensurePostersVisible()
                    binding.emptyView.visibility =
                        if (posters.isEmpty()) View.VISIBLE else View.GONE
                    binding.emptyView.text = libraryEmptyText(R.string.offline_empty)
                    refreshLibraryEditChrome()
                } else {
                    if (libraryEditMode) exitLibraryEditMode(reload = false)
                    libraryPosterSnapshot = emptyList()
                    useOfflineAdapter()
                    offlineAdapter.submit(summary, groups)
                    // 空态写在列表头内，避免盖住占用进度
                    binding.emptyView.visibility = View.GONE
                }
            } finally {
                if (token == listGeneration) {
                    applyListLoading(ListLoadingPolicy.Indicator.NONE)
                }
            }
        }
    }

    private fun openOfflineSeries(group: VideoCacheSeriesGroup) {
        offlineAdapter.openSeries(group)
        useOfflineAdapter()
        val summary = container.videoCache.spaceSummary()
        offlineAdapter.submit(summary, offlineGroupsSnapshot.ifEmpty {
            container.videoCache.listSeriesGroups()
        })
        binding.pageSubtitle.visibility = View.VISIBLE
        binding.pageSubtitle.text = getString(R.string.offline_series_subtitle, group.seriesTitle)
        binding.seriesList.scrollToPosition(0)
        binding.emptyView.visibility = View.GONE
    }

    private fun closeOfflineSeriesDrillIn() {
        offlineAdapter.closeSeries()
        binding.pageSubtitle.text = getString(R.string.offline_subtitle)
        // 退出钻入后按当前布局模式重载（三列回海报）
        loadOfflineCacheList(fromSwipe = false)
    }

    private fun playOfflineEntry(entry: VideoCacheEntry) {
        lifecycleScope.launch {
            if (container.timeLock.isBlocked()) {
                TimeLockGate.showLockDialog(this@MainActivity, container.timeLock)
                return@launch
            }
            val cachedEpisodes = offlineCacheEpisodes(container.videoCache.listReady(), entry.seriesId)
            startActivity(
                Intent(this@MainActivity, PlayerActivity::class.java).apply {
                    putExtra(PlayerActivity.EXTRA_SERIES_ID, entry.seriesId)
                    putExtra(PlayerActivity.EXTRA_SERIES_TITLE, entry.seriesTitle)
                    putExtra(PlayerActivity.EXTRA_EPISODE_ID, entry.episodeId)
                    putExtra(PlayerActivity.EXTRA_EPISODE_NUMBER, entry.episodeNumber)
                    putStringArrayListExtra(
                        PlayerActivity.EXTRA_EPISODE_IDS,
                        ArrayList(cachedEpisodes.map { it.episodeId }),
                    )
                    putIntegerArrayListExtra(
                        PlayerActivity.EXTRA_EPISODE_NUMBERS,
                        ArrayList(cachedEpisodes.map { it.episodeNumber }),
                    )
                    putExtra(PlayerActivity.EXTRA_OFFLINE_ONLY, true)
                    putExtra(PlayerActivity.EXTRA_SOURCE, SeriesSource.APP.name)
                },
            )
        }
    }

    private fun confirmDeleteOfflineEntry(entry: VideoCacheEntry) {
        val size = VideoCacheManager.formatBytes(entry.sizeBytes)
        val dialog = AlertDialog.Builder(this, R.style.Theme_HongguoWatch_AlertDialog)
            .setTitle(R.string.offline_delete_confirm_title)
            .setMessage(
                getString(
                    R.string.offline_delete_confirm_body,
                    entry.seriesTitle.ifBlank { entry.seriesId },
                    entry.episodeNumber,
                    size,
                ),
            )
            .setPositiveButton(R.string.offline_delete) { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        container.videoCache.remove(entry.seriesId, entry.episodeId)
                    }
                    Toast.makeText(this@MainActivity, R.string.offline_deleted, Toast.LENGTH_SHORT)
                        .show()
                    if (mode == Mode.LIBRARY && librarySegment == LibrarySegmentPolicy.Segment.OFFLINE) {
                        loadOfflineCacheList(fromSwipe = false)
                    }
                }
            }
            .setNegativeButton(R.string.update_cancel, null)
            .create()
        showWatchDialog(dialog)
    }

    private fun confirmDeleteOfflineSeries(group: VideoCacheSeriesGroup) {
        val dialog = AlertDialog.Builder(this, R.style.Theme_HongguoWatch_AlertDialog)
            .setTitle(R.string.offline_delete_series_confirm_title)
            .setMessage(
                getString(
                    R.string.offline_delete_series_confirm_body,
                    group.seriesTitle,
                    group.episodeCount,
                    group.sizeLabel,
                ),
            )
            .setPositiveButton(R.string.offline_delete_series) { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        container.videoCache.removeSeries(group.seriesId)
                    }
                    Toast.makeText(
                        this@MainActivity,
                        R.string.offline_series_deleted,
                        Toast.LENGTH_SHORT,
                    ).show()
                    offlineAdapter.closeSeries()
                    if (mode == Mode.LIBRARY && librarySegment == LibrarySegmentPolicy.Segment.OFFLINE) {
                        binding.pageSubtitle.text = getString(R.string.offline_subtitle)
                        loadOfflineCacheList(fromSwipe = false)
                    }
                }
            }
            .setNegativeButton(R.string.update_cancel, null)
            .create()
        showWatchDialog(dialog)
    }

    private fun confirmClearOfflineCache() {
        val used = container.videoCache.formatUsedLabel()
        if (container.videoCache.listReady().isEmpty()) {
            Toast.makeText(this, R.string.offline_empty, Toast.LENGTH_SHORT).show()
            return
        }
        val dialog = AlertDialog.Builder(this, R.style.Theme_HongguoWatch_AlertDialog)
            .setTitle(R.string.offline_clear_confirm_title)
            .setMessage(getString(R.string.offline_clear_confirm_body, used))
            .setPositiveButton(R.string.clear_video_cache) { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) { container.videoCache.clearAll() }
                    Toast.makeText(this@MainActivity, R.string.video_cache_cleared, Toast.LENGTH_SHORT)
                        .show()
                    if (mode == Mode.LIBRARY && librarySegment == LibrarySegmentPolicy.Segment.OFFLINE) {
                        loadOfflineCacheList(fromSwipe = false)
                    }
                }
            }
            .setNegativeButton(R.string.update_cancel, null)
            .create()
        showWatchDialog(dialog)
    }

    private fun showWatchDialog(dialog: AlertDialog) {
        WatchAlertDialogs.show(this, dialog)
    }

    private fun showFirstRunNotice(onDismiss: () -> Unit): Boolean {
        val preferences = safeSharedPreferences(FIRST_RUN_NOTICE_PREFS)
        if (preferences.getBoolean(FIRST_RUN_NOTICE_SHOWN, false)) return false

        val dialog = AlertDialog.Builder(this, R.style.Theme_HongguoWatch_AlertDialog)
            .setTitle(R.string.first_run_notice_title)
            .setMessage(getString(R.string.first_run_notice_message, getString(R.string.qq_group)))
            .setPositiveButton(R.string.first_run_notice_acknowledge) { _, _ ->
                preferences.edit().putBoolean(FIRST_RUN_NOTICE_SHOWN, true).apply()
            }
            .create()
        dialog.setCancelable(false)
        if (WatchUi.isCompactWatch(this)) {
            dialog.setOnShowListener {
                dialog.findViewById<TextView>(android.R.id.message)?.setTextSize(
                    TypedValue.COMPLEX_UNIT_SP,
                    11f,
                )
            }
        }
        dialog.setOnDismissListener { onDismiss() }
        showWatchDialog(dialog)
        return true
    }

    private fun loadHistoryList(fromSwipe: Boolean) {
        binding.emptyView.visibility = View.GONE
        applyListLoading(
            ListLoadingPolicy.choose(
                swipeRefreshing = fromSwipe || binding.swipeRefresh.isRefreshing,
                clearingList = true,
                hasVisibleContent = false,
            ),
        )
        val token = beginListLoad(clearAdapter = true)
        // 列表模式：「续」续播；点封面/标题进详情；长按删除。三列：封面进度条 + 最近在看 + 批量编辑。
        adapter.showResumeHint = libraryLayoutList
        adapter.selectionMode = libraryEditMode && !libraryLayoutList
        binding.seriesList.scrollToPosition(0)
        listJob = lifecycleScope.launch {
            try {
                val rawHistory = repo.allHistory()
                    .filter { matchesLibrarySearch(it.seriesTitle) }
                // 「是否看完」依赖总集数：历史行自带 episodeCount，缺则收藏回退，再缺则拉详情。
                val totalById = repo.historyEpisodeTotals(
                    history = rawHistory,
                    resolveMissing = historyFilterCriteria.complete !=
                        HistoryFilterPolicy.CompleteState.ALL,
                )
                val history = HistoryFilterPolicy.filter(
                    rawHistory,
                    totalById,
                    historyFilterCriteria,
                )
                if (token != listGeneration || mode != Mode.LIBRARY ||
                    librarySegment != LibrarySegmentPolicy.Segment.HISTORY
                ) {
                    return@launch
                }
                if (libraryLayoutList) {
                    val rows = history.map { item ->
                        historyClassicRow(item, totalById[item.seriesId])
                    }
                    if (token != listGeneration || mode != Mode.LIBRARY ||
                        librarySegment != LibrarySegmentPolicy.Segment.HISTORY
                    ) {
                        return@launch
                    }
                    libraryPosterSnapshot = emptyList()
                    adapter.submit(rows)
                    binding.seriesList.scrollToPosition(0)
                    binding.emptyView.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
                    binding.emptyView.text = historyEmptyText()
                } else {
                    val newestId = history.firstOrNull()?.seriesId
                    val posters = history.map { item ->
                        historyPosterRow(
                            item = item,
                            totalEpisodes = totalById[item.seriesId],
                            selected = item.seriesId in librarySelectedIds,
                            recentWatching = item.seriesId == newestId,
                        )
                    }
                    libraryPosterSnapshot = posters
                    if (token != listGeneration || mode != Mode.LIBRARY ||
                        librarySegment != LibrarySegmentPolicy.Segment.HISTORY
                    ) {
                        return@launch
                    }
                    // 瀑布流首行直接是卡片：标题行会破坏两列错落，数量交给标题栏
                    adapter.submit(posters)
                    ensurePostersVisible()
                    binding.seriesList.scrollToPosition(0)
                    binding.emptyView.visibility = if (posters.isEmpty()) View.VISIBLE else View.GONE
                    binding.emptyView.text = historyEmptyText()
                    refreshLibraryEditChrome()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (token == listGeneration) {
                    adapter.submit(emptyList())
                    binding.emptyView.visibility = View.VISIBLE
                    binding.emptyView.text = e.message ?: getString(R.string.error_network)
                }
            } finally {
                if (token == listGeneration) {
                    applyListLoading(ListLoadingPolicy.Indicator.NONE)
                }
            }
        }
    }

    private fun historyEmptyText(): String {
        if (!historyFilterCriteria.isDefault || librarySearchQuery.isNotBlank()) {
            return getString(R.string.history_filter_empty)
        }
        return libraryEmptyText(R.string.empty_history)
    }

    private fun historyPosterRow(
        item: WatchHistoryEntity,
        totalEpisodes: Int?,
        selected: Boolean = false,
        recentWatching: Boolean = false,
    ): HomeRow.Poster {
        val total = totalEpisodes?.takeIf { it > 0 } ?: 0
        return HomeRow.Poster(
            series = Series(
                id = item.seriesId,
                title = item.seriesTitle,
                cover = com.duanjuwu.watch.data.CoverUrls.normalize(item.cover),
                description = "",
                episodeCount = total,
                source = runCatching { SeriesSource.valueOf(item.source) }
                    .getOrDefault(SeriesSource.APP),
            ),
            watchedEpisode = HistoryFilterPolicy.displayEpisode(item, total),
            totalEpisodes = total.takeIf { it > 0 },
            selected = selected,
            progressPercent = HistoryFilterPolicy.coverProgressPercent(item, total.takeIf { it > 0 }),
            recentWatching = recentWatching,
        )
    }

    private fun historyClassicRow(
        item: WatchHistoryEntity,
        totalEpisodes: Int?,
    ): HomeRow.Item {
        val total = totalEpisodes?.takeIf { it > 0 }
        val percent = HistoryFilterPolicy.coverProgressPercent(item, total)
            ?: when {
                item.durationMs > 0 ->
                    ((item.positionMs * 100) / item.durationMs).toInt().coerceIn(0, 100)
                total != null && total > 0 ->
                    ((item.episodeNumber * 100) / total).coerceIn(0, 100)
                else -> null
            }
        return HomeRow.Item(
            series = Series(
                id = item.seriesId,
                title = item.seriesTitle,
                cover = com.duanjuwu.watch.data.CoverUrls.normalize(item.cover),
                description = "",
                episodeCount = total ?: 0,
                source = runCatching { SeriesSource.valueOf(item.source) }
                    .getOrDefault(SeriesSource.APP),
            ),
            progressPercent = percent,
            watchedEpisode = HistoryFilterPolicy.displayEpisode(item, total),
            totalEpisodes = total,
        )
    }

    private fun refreshHistoryFilterChips() {
        val criteria = historyFilterCriteria
        val allSelected = criteria.isDefault
        val ep10Selected = criteria.episodes == HistoryFilterPolicy.EpisodesMin.OVER_10 &&
            criteria.duration == HistoryFilterPolicy.DurationMin.ALL &&
            criteria.time == HistoryFilterPolicy.TimeRange.ALL &&
            criteria.complete == HistoryFilterPolicy.CompleteState.ALL
        val filterActive = !criteria.isDefault && !ep10Selected
        styleHistoryChip(binding.historyChipAll, allSelected)
        styleHistoryChip(binding.historyChipEp10, ep10Selected)
        styleHistoryChip(binding.historyChipFilter, filterActive)
        styleHistoryChip(binding.historyChipEdit, selected = false)
        binding.historyChipEdit.visibility =
            if (libraryLayoutList) View.GONE else View.VISIBLE
    }

    private fun styleHistoryChip(view: TextView, selected: Boolean) {
        view.isSelected = selected
        view.setTextColor(
            ContextCompat.getColor(
                this,
                if (selected) R.color.accent else R.color.text_secondary,
            ),
        )
        view.paint.isFakeBoldText = selected
        view.invalidate()
    }

    private fun showHistoryFilterSheet() {
        HistoryFilterSheet.show(
            context = this,
            initial = historyFilterCriteria,
            onApply = { criteria ->
                historyFilterCriteria = criteria
                refreshHistoryFilterChips()
                if (mode == Mode.LIBRARY && librarySegment == LibrarySegmentPolicy.Segment.HISTORY) {
                    loadHistoryList(fromSwipe = false)
                }
            },
        )
    }

    private fun confirmDeleteHistoryItem(series: Series) {
        val dialog = AlertDialog.Builder(this, R.style.Theme_HongguoWatch_AlertDialog)
            .setTitle(R.string.history_delete_confirm_title)
            .setMessage(getString(R.string.history_delete_confirm_body, series.title))
            .setPositiveButton(R.string.history_delete) { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) { repo.deleteHistory(series.id) }
                    if (mode == Mode.LIBRARY &&
                        librarySegment == LibrarySegmentPolicy.Segment.HISTORY
                    ) {
                        loadHistoryList(fromSwipe = false)
                    }
                    Toast.makeText(
                        this@MainActivity,
                        R.string.history_deleted,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            .setNegativeButton(R.string.download_cancel, null)
            .create()
        showWatchDialog(dialog)
    }

    /** 历史行 ♡：一键收藏/取消，不打断续播入口。总集数走详情接口，不用进度集号。 */
    private fun toggleHistoryFavorite(series: Series, @Suppress("UNUSED_PARAMETER") currentlyFavorited: Boolean) {
        if (mode != Mode.LIBRARY || librarySegment != LibrarySegmentPolicy.Segment.HISTORY) return
        lifecycleScope.launch {
            val totalEpisodes = runCatching { repo.resolveEpisodeTotal(series.id) }.getOrDefault(0)
            val nowFavorited = repo.toggleFavorite(
                seriesId = series.id,
                seriesTitle = series.title,
                cover = series.cover,
                source = series.source,
                episodeCount = totalEpisodes,
            )
            if (nowFavorited) {
                container.chaseUpdates.seedIfAbsent(series.id, totalEpisodes)
            } else {
                container.chaseUpdates.clear(series.id)
            }
            if (mode != Mode.LIBRARY || librarySegment != LibrarySegmentPolicy.Segment.HISTORY) return@launch
            adapter.setFavorited(series.id, nowFavorited)
            Toast.makeText(
                this@MainActivity,
                if (nowFavorited) R.string.favorite_added else R.string.favorite_removed,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    private fun loadFavoritesList(fromSwipe: Boolean) {
        binding.emptyView.visibility = View.GONE
        applyListLoading(
            ListLoadingPolicy.choose(
                swipeRefreshing = fromSwipe || binding.swipeRefresh.isRefreshing,
                clearingList = true,
                hasVisibleContent = false,
            ),
        )
        val token = beginListLoad(clearAdapter = true)
        adapter.showResumeHint = false
        adapter.selectionMode = libraryEditMode && !libraryLayoutList
        binding.seriesList.scrollToPosition(0)
        listJob = lifecycleScope.launch {
            try {
                val favorites = container.redfruitAccount.libraryFavorites()
                    .filter { matchesLibrarySearch(it.seriesTitle) }
                if (token != listGeneration || mode != Mode.LIBRARY ||
                    librarySegment != LibrarySegmentPolicy.Segment.FAVORITES
                ) {
                    return@launch
                }
                favorites.forEach { fav ->
                    container.chaseUpdates.seedIfAbsent(fav.seriesId, fav.episodeCount)
                }
                val historyMap = repo.recentHistory().associateBy { it.seriesId }
                // 追更分段已撤；收藏卡「更新」角标仅用本地游标，不打云端 chase_book
                val chaseIds = emptySet<String>()
                if (libraryLayoutList) {
                    val rows = favorites.map { fav ->
                        favoriteClassicRow(fav, historyMap[fav.seriesId])
                    }
                    if (token != listGeneration || mode != Mode.LIBRARY ||
                        librarySegment != LibrarySegmentPolicy.Segment.FAVORITES
                    ) {
                        return@launch
                    }
                    libraryPosterSnapshot = emptyList()
                    adapter.submit(rows)
                    binding.seriesList.scrollToPosition(0)
                    binding.emptyView.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
                    binding.emptyView.text = libraryEmptyText(R.string.empty_favorites)
                } else {
                    val posters = favorites.map { fav ->
                        favoritePosterRow(
                            fav = fav,
                            watchedEpisode = historyMap[fav.seriesId]?.episodeNumber,
                            chaseIds = chaseIds,
                            selected = fav.seriesId in librarySelectedIds,
                        )
                    }
                    libraryPosterSnapshot = posters
                    if (token != listGeneration || mode != Mode.LIBRARY ||
                        librarySegment != LibrarySegmentPolicy.Segment.FAVORITES
                    ) {
                        return@launch
                    }
                    adapter.submit(posters)
                    ensurePostersVisible()
                    binding.seriesList.scrollToPosition(0)
                    binding.emptyView.visibility = if (posters.isEmpty()) View.VISIBLE else View.GONE
                    binding.emptyView.text = libraryEmptyText(R.string.empty_favorites)
                    refreshLibraryEditChrome()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (token == listGeneration) {
                    adapter.submit(emptyList())
                    binding.emptyView.visibility = View.VISIBLE
                    binding.emptyView.text = e.message ?: getString(R.string.error_network)
                }
            } finally {
                if (token == listGeneration) {
                    applyListLoading(ListLoadingPolicy.Indicator.NONE)
                }
            }
        }
    }

    private fun favoritePosterRow(
        fav: FavoriteEntity,
        watchedEpisode: Int?,
        chaseIds: Set<String>,
        selected: Boolean = false,
    ): HomeRow.Poster {
        val localUpdate = ChaseUpdatePolicy.hasUpdate(
            currentEpisodeCount = fav.episodeCount,
            lastSerialCount = container.chaseUpdates.lastSerialCount(fav.seriesId),
            seeded = container.chaseUpdates.hasSeed(fav.seriesId),
        )
        return HomeRow.Poster(
            series = Series(
                id = fav.seriesId,
                title = fav.seriesTitle,
                cover = com.duanjuwu.watch.data.CoverUrls.normalize(fav.cover),
                description = "",
                episodeCount = fav.episodeCount,
                source = runCatching { SeriesSource.valueOf(fav.source) }
                    .getOrDefault(SeriesSource.APP),
            ),
            watchedEpisode = watchedEpisode,
            totalEpisodes = fav.episodeCount.takeIf { it > 0 },
            hasUpdate = fav.seriesId in chaseIds || localUpdate,
            selected = selected,
        )
    }

    /** 列表模式：横向列表 + 进度条。 */
    private fun favoriteClassicRow(
        fav: FavoriteEntity,
        history: WatchHistoryEntity?,
    ): HomeRow.Item {
        val percent = when {
            history != null && history.durationMs > 0 ->
                ((history.positionMs * 100) / history.durationMs).toInt().coerceIn(0, 100)
            history != null && fav.episodeCount > 0 ->
                ((history.episodeNumber * 100) / fav.episodeCount).coerceIn(0, 100)
            else -> null
        }
        return HomeRow.Item(
            series = Series(
                id = fav.seriesId,
                title = fav.seriesTitle,
                cover = com.duanjuwu.watch.data.CoverUrls.normalize(fav.cover),
                description = "",
                episodeCount = fav.episodeCount,
                source = runCatching { SeriesSource.valueOf(fav.source) }
                    .getOrDefault(SeriesSource.APP),
            ),
            progressPercent = percent,
            watchedEpisode = history?.episodeNumber,
            totalEpisodes = fav.episodeCount.takeIf { it > 0 },
        )
    }

    private fun refreshFavoritesFilterRow() {
        // 编辑态隐藏全部/收藏夹/编辑芯片行，只留全选栏（对齐历史）
        val show = mode == Mode.LIBRARY &&
            librarySegment == LibrarySegmentPolicy.Segment.FAVORITES &&
            !libraryEditMode
        binding.favoritesFilterRow.visibility = if (show) View.VISIBLE else View.GONE
        if (show) styleFavoritesFilterChips(foldersSelected = false)
    }

    /** 与历史筛选芯片同一套：选中红描边+红字，未选深灰底灰字。 */
    private fun styleFavoritesFilterChips(foldersSelected: Boolean) {
        fun style(view: TextView, selected: Boolean) {
            view.isSelected = selected
            view.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (selected) R.color.accent else R.color.text_secondary,
                ),
            )
            view.paint.isFakeBoldText = selected
            view.invalidate()
        }
        style(binding.favoritesFilterAll, !foldersSelected)
        style(binding.favoritesFilterFolders, foldersSelected)
        style(binding.favoritesFilterEdit, selected = false)
        binding.favoritesFilterEdit.visibility =
            if (libraryLayoutList) View.GONE else View.VISIBLE
    }

    private fun highlightLibrarySegment(segment: LibrarySegmentPolicy.Segment) {
        val active = ContextCompat.getColor(this, R.color.text_primary)
        val muted = ContextCompat.getColor(this, R.color.text_secondary)
        val glass = PersonalGlassMode.glassEnabled
        fun style(view: TextView, selected: Boolean) {
            if (glass) {
                // 2.22.21-beta：透明玻璃风格下收藏/历史/离线的选中块改用灰白半透明胶囊，
                // 不再覆盖一块实心金黄；未选中保持透明。
                view.setTextColor(
                    GlassForeground.frostedColor(
                        if (selected) 0xFFFFFFFF.toInt() else 0xFF9A9A9A.toInt(),
                    ),
                )
                view.setBackgroundResource(
                    if (selected) R.drawable.bg_top_tab_active_glass else R.drawable.bg_top_tab_idle,
                )
                view.paint.isFakeBoldText = selected
                view.invalidate()
                return
            }
            view.setTextColor(if (selected) active else muted)
            view.setBackgroundResource(
                if (selected) R.drawable.bg_top_tab_active else R.drawable.bg_top_tab_idle,
            )
            view.paint.isFakeBoldText = selected
        }
        style(binding.segmentFavorites, segment == LibrarySegmentPolicy.Segment.FAVORITES)
        style(binding.segmentHistory, segment == LibrarySegmentPolicy.Segment.HISTORY)
        style(binding.segmentOffline, segment == LibrarySegmentPolicy.Segment.OFFLINE)
    }

    private fun matchesLibrarySearch(title: String): Boolean {
        val q = librarySearchQuery.trim()
        if (q.isEmpty()) return true
        return title.contains(q, ignoreCase = true)
    }

    private fun libraryEmptyText(defaultRes: Int): String =
        if (librarySearchQuery.isNotBlank()) {
            getString(R.string.library_search_empty)
        } else {
            getString(defaultRes)
        }

    private fun toggleLibrarySearch() {
        if (mode != Mode.LIBRARY) return
        if (librarySearchOpen) {
            closeLibrarySearch(clearQuery = true)
        } else {
            librarySearchOpen = true
            refreshLibrarySearchRowVisibility()
            binding.librarySearchInput.requestFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(binding.librarySearchInput, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun closeLibrarySearch(clearQuery: Boolean) {
        librarySearchOpen = false
        if (clearQuery && librarySearchQuery.isNotEmpty()) {
            librarySearchQuery = ""
            binding.librarySearchInput.setText("")
            if (mode == Mode.LIBRARY) {
                showLibrary(segment = librarySegment)
            }
        }
        refreshLibrarySearchRowVisibility()
        hideKeyboard()
    }

    private fun refreshLibrarySearchRowVisibility() {
        val show = mode == Mode.LIBRARY && librarySearchOpen
        binding.librarySearchRow.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun applyLibrarySearchQuery(raw: String) {
        librarySearchQuery = raw.trim()
        if (mode != Mode.LIBRARY) return
        showLibrary(segment = librarySegment)
    }

    private fun librarySegmentSupportsBatchEdit(): Boolean =
        librarySegment == LibrarySegmentPolicy.Segment.FAVORITES ||
            librarySegment == LibrarySegmentPolicy.Segment.HISTORY ||
            librarySegment == LibrarySegmentPolicy.Segment.OFFLINE

    private fun enterLibraryEditMode(preselect: String? = null) {
        if (libraryLayoutList) return
        if (!librarySegmentSupportsBatchEdit()) return
        // 离线钻入分集时是列表，不进三列勾选态
        if (librarySegment == LibrarySegmentPolicy.Segment.OFFLINE &&
            offlineAdapter.isDrilledIn()
        ) {
            return
        }
        libraryEditMode = true
        librarySelectedIds.clear()
        if (!preselect.isNullOrBlank()) librarySelectedIds += preselect
        adapter.selectionMode = true
        when (librarySegment) {
            LibrarySegmentPolicy.Segment.HISTORY ->
                binding.historyFilterChipScroll.visibility = View.GONE
            LibrarySegmentPolicy.Segment.FAVORITES ->
                binding.favoritesFilterRow.visibility = View.GONE
            LibrarySegmentPolicy.Segment.OFFLINE ->
                binding.pageSubtitle.visibility = View.GONE
        }
        refreshLibraryEditChrome()
        submitLibrarySelectionRows()
    }

    private fun exitLibraryEditMode(reload: Boolean) {
        val wasEditing = libraryEditMode
        val segment = librarySegment
        libraryEditMode = false
        librarySelectedIds.clear()
        adapter.selectionMode = false
        binding.libraryEditBar.visibility = View.GONE
        binding.libraryDeleteBar.visibility = View.GONE
        if (wasEditing && reload && mode == Mode.LIBRARY) {
            when (segment) {
                LibrarySegmentPolicy.Segment.FAVORITES -> {
                    refreshFavoritesFilterRow()
                    loadFavoritesList(fromSwipe = false)
                }
                LibrarySegmentPolicy.Segment.HISTORY -> {
                    binding.historyFilterChipScroll.visibility = View.VISIBLE
                    refreshHistoryFilterChips()
                    loadHistoryList(fromSwipe = false)
                }
                LibrarySegmentPolicy.Segment.OFFLINE -> {
                    binding.pageSubtitle.visibility = View.VISIBLE
                    loadOfflineCacheList(fromSwipe = false)
                }
            }
        }
    }

    private fun refreshLibraryEditChrome() {
        if (!libraryEditMode || libraryLayoutList || !librarySegmentSupportsBatchEdit()) {
            binding.libraryEditBar.visibility = View.GONE
            binding.libraryDeleteBar.visibility = View.GONE
            return
        }
        binding.libraryEditBar.visibility = View.VISIBLE
        binding.libraryDeleteBar.visibility = View.VISIBLE
        val n = librarySelectedIds.size
        binding.librarySelectedCount.text = getString(R.string.library_selected_count, n)
        val allIds = libraryPosterSnapshot.map { it.series.id }.toSet()
        val allSelected = allIds.isNotEmpty() && librarySelectedIds.containsAll(allIds)
        binding.librarySelectAll.text = getString(
            if (allSelected) R.string.library_deselect_all else R.string.library_select_all,
        )
        binding.libraryDeleteBar.isEnabled = n > 0
        binding.libraryDeleteBar.alpha = if (n > 0) 1f else 0.4f
    }

    private fun toggleLibrarySelection(seriesId: String) {
        if (!libraryEditMode) return
        if (seriesId in librarySelectedIds) librarySelectedIds.remove(seriesId)
        else librarySelectedIds += seriesId
        submitLibrarySelectionRows()
        refreshLibraryEditChrome()
    }

    private fun toggleSelectAllLibrary() {
        if (!libraryEditMode) return
        val allIds = libraryPosterSnapshot.map { it.series.id }
        if (librarySelectedIds.containsAll(allIds) && allIds.isNotEmpty()) {
            librarySelectedIds.clear()
        } else {
            librarySelectedIds.clear()
            librarySelectedIds.addAll(allIds)
        }
        submitLibrarySelectionRows()
        refreshLibraryEditChrome()
    }

    private fun submitLibrarySelectionRows() {
        if (libraryPosterSnapshot.isEmpty()) return
        val posters = libraryPosterSnapshot.map { row ->
            row.copy(selected = row.series.id in librarySelectedIds)
        }
        libraryPosterSnapshot = posters
        val titleRes = when (librarySegment) {
            LibrarySegmentPolicy.Segment.HISTORY -> R.string.segment_history
            LibrarySegmentPolicy.Segment.OFFLINE -> R.string.segment_offline
            else -> R.string.segment_favorites
        }
        val header = HomeRow.Header(
            title = getString(titleRes),
            subtitle = getString(R.string.library_selected_count, librarySelectedIds.size),
        )
        adapter.submit(listOf(header) + posters)
    }

    private fun confirmDeleteSelectedLibrary() {
        val ids = librarySelectedIds.toList()
        if (ids.isEmpty()) return
        val segment = librarySegment
        val titleRes = when (segment) {
            LibrarySegmentPolicy.Segment.HISTORY -> R.string.history_batch_delete_confirm_title
            LibrarySegmentPolicy.Segment.OFFLINE -> R.string.offline_batch_delete_confirm_title
            else -> R.string.library_delete_confirm_title
        }
        val bodyRes = when (segment) {
            LibrarySegmentPolicy.Segment.HISTORY -> R.string.history_batch_delete_confirm_body
            LibrarySegmentPolicy.Segment.OFFLINE -> R.string.offline_batch_delete_confirm_body
            else -> R.string.library_delete_confirm_body
        }
        val dialog = AlertDialog.Builder(this, R.style.Theme_HongguoWatch_AlertDialog)
            .setTitle(titleRes)
            .setMessage(getString(bodyRes, ids.size))
            .setPositiveButton(R.string.library_delete) { _, _ ->
                lifecycleScope.launch {
                    when (segment) {
                        LibrarySegmentPolicy.Segment.HISTORY -> {
                            ids.forEach { id ->
                                withContext(Dispatchers.IO) { repo.deleteHistory(id) }
                            }
                        }
                        LibrarySegmentPolicy.Segment.OFFLINE -> {
                            ids.forEach { id ->
                                withContext(Dispatchers.IO) {
                                    container.videoCache.removeSeries(id)
                                }
                            }
                        }
                        else -> {
                            ids.forEach { id ->
                                repo.removeFavorite(id)
                                container.chaseUpdates.clear(id)
                            }
                        }
                    }
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.library_deleted_count, ids.size),
                        Toast.LENGTH_SHORT,
                    ).show()
                    exitLibraryEditMode(reload = true)
                }
            }
            .setNegativeButton(R.string.update_cancel, null)
            .create()
        showWatchDialog(dialog)
    }

    /**
     * 库页横滑只切换收藏/历史/离线；到边停住，绝不切底栏首页/我的。
     * 水平认领后 requestDisallowIntercept，避免被 SwipeRefresh / 父级跟手带走。
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun setupLibrarySegmentSwipe() {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop.toFloat()
        var downX = 0f
        var downY = 0f
        var claimedHorizontal = false
        librarySegmentGesture = GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean = mode == Mode.LIBRARY

                override fun onFling(
                    e1: MotionEvent?,
                    e2: MotionEvent,
                    velocityX: Float,
                    velocityY: Float,
                ): Boolean {
                    if (mode != Mode.LIBRARY) return false
                    val target = LibrarySegmentPolicy.targetAfterFling(
                        current = librarySegment,
                        velocityX = velocityX,
                        velocityY = velocityY,
                    ) ?: return false
                    showLibrary(segment = target)
                    return true
                }
            },
        )
        val isolateLibraryTouch = View.OnTouchListener { v, event ->
            if (mode != Mode.LIBRARY) {
                claimedHorizontal = false
                return@OnTouchListener false
            }
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    claimedHorizontal = false
                    // 先占住父级，随后按轴向确认是否水平
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!claimedHorizontal) {
                        val dx = event.x - downX
                        val dy = event.y - downY
                        if (LibrarySegmentPolicy.shouldClaimHorizontal(dx, dy, touchSlop)) {
                            claimedHorizontal = true
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                        } else if (abs(dy) > touchSlop && abs(dy) > abs(dx)) {
                            // 竖直滚动交给列表 / SwipeRefresh
                            v.parent?.requestDisallowInterceptTouchEvent(false)
                        }
                    } else {
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    claimedHorizontal = false
                }
            }
            librarySegmentGesture.onTouchEvent(event)
            // 不吞事件：列表仍可点按/竖滑；水平已通过 disallow 与 fling 策略隔离
            false
        }
        binding.seriesList.setOnTouchListener(isolateLibraryTouch)
        binding.swipeRefresh.setOnTouchListener(isolateLibraryTouch)
        binding.librarySegmentRow.setOnTouchListener(isolateLibraryTouch)
    }

    /**
     * 刷剧入口：能秒进就秒进。
     *
     * 以前要连着翻 6+ 页凑 30 部才肯打开播放器，用户体感是「点一下等半天」。
     * 现在先用上次缓存的推荐首页直接起播（0 网络），没有缓存才拉一页；
     * 剩下的深度、以及按口味找同题材，都交给播放器在你看第一集时后台补。
     */
    private fun startSwipeMode() {
        lifecycleScope.launch {
            if (container.timeLock.isBlocked()) {
                TimeLockGate.showLockDialog(this@MainActivity, container.timeLock)
                return@launch
            }
            // 设置里的「个性化推荐」；关掉时整条链路都不做个性化（不带账号 Cookie、不重排、不学习）
            val tasteOn = container.settings.swipePersonalizeNow()
            // 老用户补种只做一次：以前在 App 里看过/收藏过的题材直接算口味
            if (tasteOn) runCatching { seedSwipeTasteOnce() }
            val taste = container.swipeTaste.profile()
            // 登录红果账号且个性化开着时，服务端推荐流已经按账号画像算过：别再用本机权重盖掉它
            val personalized = tasteOn && container.redfruitAccount.isLoggedIn()
            val now = System.currentTimeMillis()
            // 曝光历史：最近推到用户面前的剧做去重沉底，解决「每次进来都是同一批」
            val exposure = if (tasteOn) container.swipeExposure.read(now) else emptyMap()
            // Agent 语义加分：首屏只读缓存（零网络），后台再刷新画像与打分
            // 用户已审核确认画像后，Agent 优先级最高（即使用户登录了红果账号）
            val agentFirst = tasteOn && container.agentTaste.hasConfirmedProfile()
            fun rankConfigFor(cards: List<SwipeCard>) = SwipeRecommender.Config(
                personalizeLocal = !personalized || agentFirst,
                semanticBoost = if (tasteOn) container.agentTaste.cachedSemantic(cards).boost else emptyMap(),
                semanticWeight = if (agentFirst) 5f else 1f,
                // 3:1 已在召回层完成，这里不再二次交错
                agentMixRatio = 0,
                exploreEvery = if (agentFirst) 12 else SwipeRecommender.DEFAULT_EXPLORE_EVERY,
            )
            val rankConfig = rankConfigFor(emptyList())
            val cached = withContext(Dispatchers.IO) {
                runCatching { container.homeFeedCache.read(HomeCategory.ID_RECOMMEND) }.getOrNull()
            }
            val cachedCards = cached
                ?.let {
                    // 「不感兴趣」是明确指令：不管个性化开没开，这些都别带进播放器
                    val raw = SwipeFeed.fromSeries(it.items)
                    if (tasteOn) {
                        SwipeRecommender.rank(raw, taste, exposure, now, rankConfigFor(raw))
                    } else {
                        raw.filter { card -> card.id !in taste.hidden }
                    }
                }
                .orEmpty()
            val cachedFresh = SwipeRecommender.freshCount(cachedCards, exposure, now, rankConfig)
            // 秒开缓存的前提：数量够，且个性化开启时不能全是刚推过的老面孔
            val cacheUsable = cachedCards.size >= SWIPE_INSTANT_MIN &&
                (!tasteOn || cachedFresh >= SwipeRecommender.MIN_FRESH.coerceAtMost(cachedCards.size))
            if (cacheUsable) {
                launchSwipePlayer(
                    cards = cachedCards,
                    page = cached?.page ?: 1,
                    offset = cached?.nextOffset ?: 0,
                    session = cached?.sessionId.orEmpty(),
                    hasMore = true,
                    fromCache = true,
                    personalized = personalized,
                    tasteOff = !tasteOn,
                )
                return@launch
            }
            Toast.makeText(this@MainActivity, R.string.swipe_loading, Toast.LENGTH_SHORT).show()
            // 先拉第一页；若重排后新鲜剧不足（服务端第一页总是那几部），沿游标继续翻几页凑新
            var batch = SwipeFeedLoader.firstPage(repo, personalized = personalized)
            var pool = batch.cards
            var recallPages = 0
            while (
                tasteOn &&
                SwipeRecommender.freshCount(pool, exposure, now, rankConfig) < SwipeRecommender.MIN_FRESH &&
                batch.hasMore && recallPages < SWIPE_RECALL_PAGES
            ) {
                val more = SwipeFeedLoader.next(
                    repo = repo,
                    tab = SwipeFeedTab.RECOMMEND,
                    page = batch.page,
                    offset = batch.offset,
                    sessionId = batch.sessionId,
                    personalized = personalized,
                )
                if (more.cards.isEmpty()) break
                batch = more
                pool = SwipeFeedLoader.append(pool, more.cards)
                recallPages++
            }
            val cards = run {
                val base = if (tasteOn) {
                    SwipeRecommender.rank(pool, taste, exposure, now, rankConfigFor(pool))
                } else {
                    pool.filter { card -> card.id !in taste.hidden }
                }
                if (tasteOn && container.agentTaste.preferenceActive()) {
                    val preferred = container.agentTaste.recallPreference(
                        repo = repo,
                        excludeIds = base.mapTo(HashSet()) { it.id },
                        page = 1,
                    )
                    com.duanjuwu.watch.data.agent.AgentPreferenceFeed.interleave(
                        preferred = com.duanjuwu.watch.data.SwipeFeed.fromSeries(preferred),
                        default = base,
                        ratio = com.duanjuwu.watch.data.agent.AgentPreferenceFeed.INTEREST_RATIO,
                    ) { it.id }
                } else base
            }
            if (cards.isEmpty()) {
                Toast.makeText(this@MainActivity, R.string.swipe_empty, Toast.LENGTH_SHORT).show()
                return@launch
            }
            // Agent 画像后台刷新：不阻塞秒开，下次进入刷剧即生效
            if (tasteOn && container.agentTaste.isActive()) {
                lifecycleScope.launch(Dispatchers.IO) {
                    runCatching { container.agentTaste.refresh(cards) }
                }
            }
            launchSwipePlayer(
                cards = cards,
                page = batch.page,
                offset = batch.offset,
                session = batch.sessionId,
                hasMore = batch.hasMore,
                fromCache = false,
                personalized = personalized,
                tasteOff = !tasteOn,
            )
        }
    }

    /** 把剧单交给播放器。卡片元数据随 Intent 同序带入，滑动时下一部封面立刻能画。 */
    private fun launchSwipePlayer(
        cards: List<SwipeCard>,
        page: Int,
        offset: Int,
        session: String,
        hasMore: Boolean,
        fromCache: Boolean,
        personalized: Boolean,
        tasteOff: Boolean,
    ) {
        startActivity(
            Intent(this, PlayerActivity::class.java).apply {
                putExtra(PlayerActivity.EXTRA_SWIPE_MODE, true)
                putStringArrayListExtra(
                    PlayerActivity.EXTRA_SWIPE_SERIES_IDS,
                    ArrayList(cards.map { it.id }),
                )
                putStringArrayListExtra(
                    PlayerActivity.EXTRA_SWIPE_TITLES,
                    ArrayList(cards.map { it.title }),
                )
                putStringArrayListExtra(
                    PlayerActivity.EXTRA_SWIPE_COVERS,
                    ArrayList(cards.map { it.cover }),
                )
                putStringArrayListExtra(
                    PlayerActivity.EXTRA_SWIPE_DESCRIPTIONS,
                    ArrayList(cards.map { it.description }),
                )
                putStringArrayListExtra(
                    PlayerActivity.EXTRA_SWIPE_HEATS,
                    ArrayList(cards.map { it.heatText }),
                )
                putExtra(
                    PlayerActivity.EXTRA_SWIPE_EPISODE_COUNTS,
                    cards.map { it.episodeCount }.toIntArray(),
                )
                putExtra(
                    PlayerActivity.EXTRA_SWIPE_COLLECT_COUNTS,
                    cards.map { it.collectCount }.toLongArray(),
                )
                putExtra(
                    PlayerActivity.EXTRA_SWIPE_DIGG_COUNTS,
                    cards.map { it.diggCount }.toLongArray(),
                )
                // 题材标签：口味记录要用（每张卡的 tags 用 \u0001 连接）
                putStringArrayListExtra(
                    PlayerActivity.EXTRA_SWIPE_TAGS,
                    ArrayList(cards.map { it.tags.joinToString("\u0001") }),
                )
                // 续页游标：播放器滑到尾部前能自己往后接
                putExtra(PlayerActivity.EXTRA_SWIPE_FEED_PAGE, page)
                putExtra(PlayerActivity.EXTRA_SWIPE_FEED_OFFSET, offset)
                putExtra(PlayerActivity.EXTRA_SWIPE_FEED_SESSION, session)
                putExtra(PlayerActivity.EXTRA_SWIPE_FEED_HAS_MORE, hasMore)
                putExtra(PlayerActivity.EXTRA_SWIPE_FEED_TAB, SwipeFeedTab.RECOMMEND.name)
                // 缓存起播：播放器要先拉一次最新首页替换旧内容
                putExtra(PlayerActivity.EXTRA_SWIPE_FEED_FROM_CACHE, fromCache)
                // 账号推荐：服务端已个性化，播放器续页别再按本机口味重排
                putExtra(PlayerActivity.EXTRA_SWIPE_PERSONALIZED, personalized)
                // 设置里关了个性化推荐：播放器既不重排也不学习口味
                putExtra(PlayerActivity.EXTRA_SWIPE_TASTE_OFF, tasteOff)
            },
        )
    }

    /**
     * 冷启动补种口味：把本机收藏/历史的题材并入档案，只跑一次。
     * 这样新装用户只要收藏过几部，第一次进刷剧就已经是「懂你」的顺序。
     */
    private suspend fun seedSwipeTasteOnce() {
        if (container.swipeTaste.isSeeded()) return
        val favorites = runCatching { repo.favorites() }.getOrDefault(emptyList())
        val history = runCatching { repo.recentHistory() }.getOrDefault(emptyList())
        if (favorites.isEmpty() && history.isEmpty()) return
        val liked = favorites.map { it.seriesId }.toSet()
        val seen = history.map { it.seriesId }.toSet() + liked
        container.swipeTaste.seedFromLibrary(seenIds = seen, likedIds = liked)
    }

    private fun openSeries(series: Series) {
        lifecycleScope.launch {
            if (container.timeLock.isBlocked()) {
                TimeLockGate.showLockDialog(this@MainActivity, container.timeLock)
                return@launch
            }
            // 打开即对齐本地 last_serial_count，清掉「更新」角标（官方打开追更项同理）。
            val total = series.episodeCount.takeIf { it > 0 }
                ?: repo.favorites().firstOrNull { it.seriesId == series.id }?.episodeCount
                ?: 0
            container.chaseUpdates.markSeen(series.id, total)
            // 历史：点封面/标题进详情；「续」走 resumeHistorySeries
            startActivity(
                Intent(this@MainActivity, DetailActivity::class.java).apply {
                    putExtra(DetailActivity.EXTRA_SERIES_ID, series.id)
                    putExtra(DetailActivity.EXTRA_SERIES_TITLE, series.title)
                    putExtra(DetailActivity.EXTRA_COVER, series.cover)
                    putExtra(DetailActivity.EXTRA_INTRO, series.description)
                    putExtra(DetailActivity.EXTRA_SOURCE, series.source.name)
                    putStringArrayListExtra(
                        DetailActivity.EXTRA_TAGS,
                        ArrayList(series.tags),
                    )
                },
            )
        }
    }

    private fun resumeHistorySeries(series: Series) {
        lifecycleScope.launch {
            if (container.timeLock.isBlocked()) {
                TimeLockGate.showLockDialog(this@MainActivity, container.timeLock)
                return@launch
            }
            val history = repo.historyFor(series.id)
            startActivity(
                Intent(this@MainActivity, PlayerActivity::class.java).apply {
                    putExtra(PlayerActivity.EXTRA_SERIES_ID, series.id)
                    putExtra(PlayerActivity.EXTRA_SERIES_TITLE, series.title)
                    putExtra(PlayerActivity.EXTRA_COVER, series.cover)
                    putExtra(PlayerActivity.EXTRA_SOURCE, series.source.name)
                    if (history != null) {
                        putExtra(PlayerActivity.EXTRA_EPISODE_ID, history.episodeId)
                        putExtra(PlayerActivity.EXTRA_EPISODE_NUMBER, history.episodeNumber)
                        putExtra(
                            PlayerActivity.EXTRA_START_POSITION_MS,
                            repo.resumePositionMs(history),
                        )
                    }
                },
            )
        }
    }

    /** 底栏选中态记忆（全局前景白化会覆盖颜色，需要重放）。 */
    private var lastTabHome = true
    private var lastTabMine = false

    /** 玻璃风格下把底栏选中态重放一遍（白化之后调用）。 */
    private fun replayBottomTabSelection() {
        if (!PersonalGlassMode.glassEnabled) return
        val selectedColor = GlassForeground.frostedColor(0xFFFFFFFF.toInt())
        val idle = GlassForeground.frostedColor(0xFF9A9A9A.toInt())
        fun apply(view: TextView, on: Boolean) {
            // 通透 UI 下选中态 = 灰白半透明玻璃胶囊（bg_top_tab_active_glass）+ 白色图标文字，
            // 不再出现黄色实心块；未选中保持灰白通透。
            view.setBackgroundResource(
                if (on) R.drawable.bg_top_tab_active_glass else R.drawable.bg_top_tab_idle,
            )
            val color = if (on) selectedColor else idle
            view.setTextColor(color)
            view.compoundDrawableTintList = ColorStateList.valueOf(color)
            view.paint.isFakeBoldText = on
            view.invalidate()
        }
        apply(binding.tabHome, lastTabHome)
        apply(binding.tabSwipe, false)
        apply(binding.tabSetup, false)
        apply(binding.tabSettings, lastTabMine)
    }

    private fun highlightBottomTabs(
        home: Boolean = false,
        library: Boolean = false,
        mine: Boolean = false,
    ) {
        // 记住当前选中态：全局前景白化（applyFrosted）会在 onResume 多次重跑并覆盖
        // 文字/图标颜色，这里需要在白化之后把选中态重放回去。
        lastTabHome = home
        lastTabMine = mine || library
        val muted = ContextCompat.getColor(this, R.color.text_secondary)
        val gold = ContextCompat.getColor(this, R.color.accent)
        val onGold = 0xFF1A1200.toInt() // 金色胶囊上的深色图标/文字
        val glass = PersonalGlassMode.glassEnabled
        fun style(view: TextView, selected: Boolean) {
            if (glass) {
                // 通透 UI 下选中态 = 灰白半透明玻璃胶囊（bg_top_tab_active_glass）+ 白色图标文字；
                // 未选中保持灰白通透，不再出现黄色实心块。tabBar 外层整块玻璃保留不变。
                view.setBackgroundResource(
                    if (selected) R.drawable.bg_top_tab_active_glass else R.drawable.bg_top_tab_idle,
                )
                val selectedColor = GlassForeground.frostedColor(0xFFFFFFFF.toInt())
                val color = if (selected) selectedColor else GlassForeground.frostedColor(0xFF9A9A9A.toInt())
                view.setTextColor(color)
                view.compoundDrawableTintList = ColorStateList.valueOf(color)
                view.paint.isFakeBoldText = selected
                view.invalidate()
                return
            }
            // 短剧屋：选中 = 金色胶囊 + 深色图标/文字；未选中 = 深色底 + 金色图标 + 灰字
            view.setTextColor(if (selected) onGold else muted)
            view.setBackgroundResource(
                if (selected) R.drawable.bg_top_tab_active else R.drawable.bg_top_tab_idle,
            )
            view.compoundDrawableTintList = ColorStateList.valueOf(if (selected) onGold else gold)
            view.paint.isFakeBoldText = selected
            view.invalidate()
        }
        style(binding.tabHome, home)
        // 四 Tab：首页 / 刷剧 / 设置 / 我的。收藏·历史·离线集成在「我的」，进入库页时保持「我的」点亮。
        // 刷剧、设置是独立页面（PlayerActivity/SettingsActivity），底栏不高亮。
        style(binding.tabSwipe, false)
        style(binding.tabSetup, false)
        style(binding.tabSettings, mine || library)

        // 全局前景白化会在 onResume 多次重跑（同步 / 布局后 / post / 240ms 兜底），
        // 每次都会把底栏文字与图标重置成统一白色。玻璃风格下选中态靠「更亮 + 加粗」
        // 表达，必须在白化之后重放，否则选中 Tab 看起来和未选中一样。
        if (glass) {
            binding.tabBar.post { replayBottomTabSelection() }
            binding.tabBar.postDelayed({ replayBottomTabSelection() }, 240L)
        }

        // 切换 Tab 时选中胶囊轻弹一下（开关关闭时 bump 内部直接跳过）
        val index = when {
            home -> 0
            mine || library -> 1
            else -> -1
        }
        if (index != lastBottomTabIndex) {
            val target = when (index) {
                0 -> binding.tabHome
                1 -> binding.tabSettings
                else -> null
            }
            if (target != null && lastBottomTabIndex >= 0) {
                WatchMotion.bump(target, fromScale = 0.9f)
            }
            lastBottomTabIndex = index
        }
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.searchInput.windowToken, 0)
        binding.searchInput.clearFocus()
    }

    private enum class Mode { HOME, LIBRARY, MINE }

    private fun requestedLibrarySegment(intent: Intent): LibrarySegmentPolicy.Segment =
        LibrarySegmentPolicy.Segment.entries.firstOrNull {
            it.name == intent.getStringExtra(EXTRA_OPEN_LIBRARY_SEGMENT)
        } ?: LibrarySegmentPolicy.Segment.FAVORITES

    /**
     * 进程首次创建且非系统恢复时盖 [SplashActivity]；门闩每进程只消费一次。
     */
    private fun maybeShowColdStartSplash(savedInstanceState: Bundle?) {
        if (savedInstanceState != null) return
        if (!SplashGate.consumeColdSplash()) return
        startActivity(
            Intent(this, SplashActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION),
        )
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        const val EXTRA_OPEN_LIBRARY_OFFLINE = "open_library_offline"
        const val EXTRA_OPEN_LIBRARY_SEGMENT = "open_library_segment"
        /** 首页推荐 / 榜单：三列小海报 */
        private const val HOME_POSTER_SPAN = 3
        /** 收藏 / 历史 / 搜索结果：双列瀑布流（不等高） */
        private const val WATERFALL_SPAN = 2
        private const val STATE_MODE = "mode"
        private const val STATE_HOME_NAV = "homeNav"
        private const val STATE_CATEGORY = "selectedCategory"
        private const val STATE_LIBRARY = "showLibrary"
        private const val STATE_LIBRARY_SEGMENT = "librarySegment"
        private const val STATE_SEARCH = "searchQuery"
        /** 一级页面切换：旧页淡出到黑 */
        private const val PAGE_FADE_OUT_MS = 90L
        /** 一级页面切换：新页从黑淡入（缩短到 170ms，减少"换完还在飘"的尾巴） */
        private const val PAGE_FADE_IN_MS = 170L
        private const val FIRST_RUN_NOTICE_PREFS = "first_run_notice"
        private const val FIRST_RUN_NOTICE_SHOWN = "free_distribution_notice_shown"
        private const val SEARCH_CHIP_ALL = "all"
        private const val SEARCH_CHIP_SHORT = "short"
        private const val SEARCH_CHIP_COMIC = "comic"
        private const val SEARCH_CHIP_ROMANCE = "romance"
        private const val SEARCH_CHIP_COSTUME = "costume"
        /** 缓存里有几部就直接开播（其余播放器后台补）：少于这个数才走网络 */
        private const val SWIPE_INSTANT_MIN = 3
        /** 入口重排后新鲜剧不够时，最多再沿游标翻几页凑新（多路召回/翻页换一批） */
        private const val SWIPE_RECALL_PAGES = 3
    }
}
