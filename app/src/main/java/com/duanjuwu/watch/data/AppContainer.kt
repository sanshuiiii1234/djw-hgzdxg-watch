package com.duanjuwu.watch.data

import android.content.Context
import com.duanjuwu.watch.BuildConfig
import com.duanjuwu.watch.data.agent.AgentTasteClient
import com.duanjuwu.watch.data.agent.AgentTasteEngine
import com.duanjuwu.watch.data.agent.AgentTasteStore
import com.duanjuwu.watch.data.cache.VideoCacheManager
import com.duanjuwu.watch.data.db.AppDatabase
import com.duanjuwu.watch.data.redfruit.RedfruitAccountManager
import com.duanjuwu.watch.data.sync.AccountSyncManager
import com.duanjuwu.watch.data.sync.SyncTransport

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val guestLibrary = LocalLibrary(AppDatabase.create(appContext))
    internal val accountSync = AccountSyncManager(appContext, guestLibrary, SyncTransport(BuildConfig.SYNC_URL))
    internal val redfruitAccount = RedfruitAccountManager(appContext, accountSync::library)
    val settings = SettingsStore(appContext)
    val timeLock = TimeLockStore(appContext)
    val chaseUpdates = ChaseUpdateStore(appContext)
    /** 首页分类最近一次成功结果；冷启动先画再刷。 */
    val homeFeedCache = HomeFeedCache(appContext)
    /** 刷剧的本机口味档案（题材权重 + 看过的 + 收藏的）。 */
    val swipeTaste = SwipeTasteStore(appContext)
    /** 题材频道映射缓存，供「按口味找同题材」用。 */
    val swipeInterestCache = SwipeInterestCache(appContext)
    /** 刷剧的最近曝光历史，供推荐重排去重、避免每次都是同一批剧。 */
    val swipeExposure = SwipeExposureStore(appContext)
    /** Agent 语义画像配置与缓存（可选，用户自填免费 Key）。 */
    val agentTasteStore = AgentTasteStore(appContext)
    val agentTaste = AgentTasteEngine(agentTasteStore, AgentTasteClient())
    /** 预算按本机存储动态计算，见 [com.duanjuwu.watch.data.cache.VideoCacheBudget]。 */
    val videoCache = VideoCacheManager(context = appContext)
    val repository = ContentRepository(
        appSource = AppSourceClient(
            context = appContext,
            accountAuthProvider = {
                redfruitAccount.commentListAuthOrNull()?.let { it.cookieHeader to it.token }
            },
        ),
        currentLibrary = {
            if (redfruitAccount.isLoggedIn()) redfruitAccount.library() else accountSync.library()
        },
        settings = settings,
        onProgressSaved = redfruitAccount::recordProgress,
        onFavoriteChanged = redfruitAccount::recordFavoriteChange,
    )
}
