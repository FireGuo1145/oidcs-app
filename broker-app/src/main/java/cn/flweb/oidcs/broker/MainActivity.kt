package cn.flweb.oidcs.broker

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiAvatar
import ui.feice.mochi.basic.MochiBarButton
import ui.feice.mochi.basic.MochiBarGroup
import ui.feice.mochi.basic.MochiBarGroupItem
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiEmptyState
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.MochiTabItem
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.basic.MochiToastHost
import ui.feice.mochi.basic.Text
import ui.feice.mochi.basic.rememberMochiToastState
import ui.feice.mochi.effect.overscroll.ProvideMochiOverscroll
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListButton
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiLazyCompactTitleScaffold
import ui.feice.mochi.navigation.MochiNavHost
import ui.feice.mochi.navigation.MochiTabScaffold
import ui.feice.mochi.navigation.rememberMochiNavigator
import ui.feice.mochi.navigation.rememberMochiTabScaffoldState
import ui.feice.mochi.theme.ColorSchemeMode
import ui.feice.mochi.theme.MochiGlassDefaults
import ui.feice.mochi.theme.MochiScrollEdge
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.MochiTopBarStyle
import ui.feice.mochi.theme.ThemeController
import ui.feice.mochi.theme.mochiGlassMaterials
import ui.feice.mochi.utils.mochiEnableEdgeToEdge
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val RouteHome = "home"
private const val RouteBoard = "board"
private const val RoutePostDetail = "post_detail"
private const val RouteComposer = "composer"
private const val RouteSearch = "search"
private const val RouteFavorites = "favorites"
private const val RouteFollows = "follows"
private const val RouteUserProfile = "user_profile"
private const val RouteDrafts = "drafts"
private const val RouteBrowsingHistory = "browsing_history"
private const val RouteAdminReview = "admin_review"
private const val RouteCheckIn = "checkin"
private const val RouteLevelGrowth = "level_growth"
private const val RoutePointsLedger = "points_ledger"
private const val RouteSettings = "settings"
private const val RouteAccounts = "accounts"
private const val RouteProfile = "profile"
private const val RouteSecurity = "security"
private const val RouteDevices = "devices"
private const val RouteHistory = "history"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        mochiEnableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val store = BrokerStore(this)
        val api = OidcsApiClient()

        setContent {
            val controller = remember { ThemeController(ColorSchemeMode.MonetSystem) }
            val glassMaterials = remember {
                mochiGlassMaterials(
                    glass = MochiGlassDefaults.Regular,
                    scrollEdge = MochiScrollEdge.of(MochiTopBarStyle.GradientBlur),
                )
            }
            MochiTheme(controller = controller, materials = glassMaterials) {
                BrokerAppRoot(store = store, api = api)
            }
        }
    }
}

@Composable
private fun BrokerAppRoot(store: BrokerStore, api: OidcsApiClient) {
    val nav = rememberMochiNavigator(RouteHome)
    val tabState = rememberMochiTabScaffoldState(initialIndex = 0)
    val toast = rememberMochiToastState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var serverUrl by remember { mutableStateOf(BrokerContract.DEFAULT_SERVER_URL) }
    var accounts by remember { mutableStateOf(store.getAccounts()) }
    var activeUid by remember { mutableStateOf(store.getActiveAccount()?.user?.uid.orEmpty()) }
    var history by remember { mutableStateOf(store.getHistory()) }
    var showSignOutDialog by remember { mutableStateOf(false) }
    var updateInfo by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var downloadingUpdate by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableStateOf(0) }
    var selectedBoard by remember { mutableStateOf<CommunityBoard?>(null) }
    var selectedPostId by remember { mutableStateOf("") }
    var composerInitialBoardId by remember { mutableStateOf("") }
    var editingPost by remember { mutableStateOf<CommunityPost?>(null) }
    var editingDraft by remember { mutableStateOf<DraftPost?>(null) }
    var followTargetUid by remember { mutableStateOf("me") }
    var followInitialTab by remember { mutableStateOf(0) }
    var selectedProfileUid by remember { mutableStateOf("") }
    var communityStats by remember { mutableStateOf<CommunityMeStats?>(null) }

    val activeAccount = accounts.firstOrNull { it.user.uid == activeUid } ?: accounts.firstOrNull()

    LaunchedEffect(activeAccount?.user?.uid) {
        val acc = activeAccount
        if (acc == null) {
            communityStats = null
            return@LaunchedEffect
        }
        runCatching { api.fetchCommunityMe(acc, store) }
            .onSuccess { (st, updatedAcc) ->
                store.upsertAccount(updatedAcc)
                communityStats = st
            }
    }
    val tabs = remember {
        persistentListOf(
            MochiTabItem(label = "首页", icon = { tint -> MochiLucideIcon("house", tint = tint) }),
            MochiTabItem(label = "应用", icon = { tint -> MochiLucideIcon("layout-grid", tint = tint) }),
            MochiTabItem(label = "我的", icon = { tint -> MochiLucideIcon("user", tint = tint) }),
        )
    }

    fun checkUpdate(manual: Boolean) {
        if (checkingUpdate) return
        checkingUpdate = true
        scope.launch {
            runCatching {
                api.checkAppUpdate(
                    serverUrl = serverUrl,
                    currentVersionCode = BuildConfig.VERSION_CODE,
                    currentVersionName = BuildConfig.VERSION_NAME,
                )
            }.onSuccess { info ->
                updateInfo = info
                if (info.available && info.hasUpdate) {
                    showUpdateDialog = true
                } else if (manual) {
                    toast.show("当前已是最新版本 v${BuildConfig.VERSION_NAME}")
                }
            }.onFailure { e ->
                if (manual) {
                    toast.show("检查更新失败：${e.message}")
                }
            }
            checkingUpdate = false
        }
    }

    LaunchedEffect(serverUrl) {
        checkUpdate(manual = false)
    }

    fun reloadLocal() {
        serverUrl = store.getServerUrl()
        accounts = store.getAccounts()
        activeUid = store.getActiveAccount()?.user?.uid.orEmpty()
        history = store.getHistory()
    }

    val loginLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            reloadLocal()
            toast.show("已登录并启用代理授权")
        }
    }

    fun launchWebViewLogin(clearCookies: Boolean = true) {
        val intent = Intent(context, NativeLoginActivity::class.java).apply {
            putExtra(NativeLoginActivity.EXTRA_SERVER_URL, serverUrl)
        }
        loginLauncher.launch(intent)
    }

    ProvideMochiOverscroll {
        MochiNavHost(nav, Modifier.fillMaxSize()) { route ->
            val back: @Composable () -> Unit = { MochiBackButton(history = ::routeTitle) }
            when (route) {
                RouteHome -> MochiTabScaffold(
                    items = tabs,
                    state = tabState,
                ) { tabIndex ->
                    when (tabIndex) {
                        0 -> CommunityHomeTab(
                            serverUrl = serverUrl,
                            activeAccount = activeAccount,
                            api = api,
                            onOpenSearch = { nav.push(RouteSearch) },
                            onOpenQrScan = {
                                if (activeAccount == null) {
                                    toast.show("请先登录账号再扫码")
                                    launchWebViewLogin(true)
                                } else {
                                    context.startActivity(Intent(context, QrScanActivity::class.java))
                                }
                            },
                            onOpenBoard = { board ->
                                selectedBoard = board
                                nav.push(RouteBoard)
                            },
                            onOpenPost = { postId ->
                                selectedPostId = postId
                                nav.push(RoutePostDetail)
                            },
                            onOpenUserProfile = { uid ->
                                selectedProfileUid = uid
                                nav.push(RouteUserProfile)
                            },
                            onOpenComposer = {
                                if (activeAccount == null) {
                                    toast.show("发帖请先登录账号")
                                    launchWebViewLogin(true)
                                } else {
                                    editingPost = null
                                    editingDraft = null
                                    composerInitialBoardId = ""
                                    nav.push(RouteComposer)
                                }
                            },
                            onToast = { toast.show(it) },
                        )

                        1 -> AppsCatalogTab(
                            serverUrl = serverUrl,
                            activeAccount = activeAccount,
                            store = store,
                            api = api,
                            onRequireLogin = {
                                toast.show("请先登录账号以继续下载或更新应用")
                                launchWebViewLogin(true)
                            },
                            onAccountUpdated = { reloadLocal() },
                            onToast = { toast.show(it) },
                        )

                        else -> MeTab(
                            serverUrl = serverUrl,
                            activeAccount = activeAccount,
                            communityStats = communityStats,
                            draftsCount = store.getDrafts().size,
                            browsingCount = store.getBrowsingHistory().size,
                            store = store,
                            api = api,
                            onOpenQrScan = {
                                if (activeAccount == null) {
                                    toast.show("请先登录账号再扫码")
                                    launchWebViewLogin(true)
                                } else {
                                    context.startActivity(Intent(context, QrScanActivity::class.java))
                                }
                            },
                            onOpenSettings = { nav.push(RouteSettings) },
                            onOpenLogin = { launchWebViewLogin(true) },
                            onOpenProfile = { nav.push(RouteProfile) },
                            onOpenCheckIn = { nav.push(RouteCheckIn) },
                            onOpenLevelGrowth = { nav.push(RouteLevelGrowth) },
                            onOpenPointsLedger = { nav.push(RoutePointsLedger) },
                            onOpenFavorites = { nav.push(RouteFavorites) },
                            onOpenFollowers = {
                                followTargetUid = "me"
                                followInitialTab = 0
                                nav.push(RouteFollows)
                            },
                            onOpenFollowing = {
                                followTargetUid = "me"
                                followInitialTab = 1
                                nav.push(RouteFollows)
                            },
                            onOpenDrafts = { nav.push(RouteDrafts) },
                            onOpenBrowsingHistory = { nav.push(RouteBrowsingHistory) },
                            onOpenAdminReview = { nav.push(RouteAdminReview) },
                            onOpenPost = { postId ->
                                selectedPostId = postId
                                nav.push(RoutePostDetail)
                            },
                            onOpenComposer = {
                                if (activeAccount == null) {
                                    toast.show("发帖请先登录账号")
                                    launchWebViewLogin(true)
                                } else {
                                    editingPost = null
                                    editingDraft = null
                                    composerInitialBoardId = ""
                                    nav.push(RouteComposer)
                                }
                            },
                        )
                    }
                }

                RouteSettings -> SettingsScreen(
                    accountsCount = accounts.size,
                    activeAccount = activeAccount,
                    historyCount = history.size,
                    updateInfo = updateInfo,
                    checkingUpdate = checkingUpdate,
                    navigationIcon = back,
                    onOpenAccounts = { nav.push(RouteAccounts) },
                    onOpenProfile = { nav.push(RouteProfile) },
                    onOpenSecurity = { nav.push(RouteSecurity) },
                    onOpenDevices = { nav.push(RouteDevices) },
                    onOpenHistory = {
                        history = store.getHistory()
                        nav.push(RouteHistory)
                    },
                    onCheckUpdate = { checkUpdate(manual = true) },
                )

                RouteSearch -> CommunitySearchScreen(
                    serverUrl = serverUrl,
                    api = api,
                    navigationIcon = back,
                    onOpenPost = { postId ->
                        selectedPostId = postId
                        nav.push(RoutePostDetail)
                    },
                    onOpenUserProfile = { uid ->
                        selectedProfileUid = uid
                        nav.push(RouteUserProfile)
                    },
                    onToast = { toast.show(it) },
                )

                RouteFavorites -> FavoritesScreen(
                    activeAccount = activeAccount,
                    store = store,
                    api = api,
                    navigationIcon = back,
                    onRequireLogin = { launchWebViewLogin(true) },
                    onOpenPost = { postId ->
                        selectedPostId = postId
                        nav.push(RoutePostDetail)
                    },
                    onOpenUserProfile = { uid ->
                        selectedProfileUid = uid
                        nav.push(RouteUserProfile)
                    },
                    onAccountUpdated = { reloadLocal() },
                    onToast = { toast.show(it) },
                )

                RouteFollows -> FollowListScreen(
                    targetUid = followTargetUid,
                    initialTab = followInitialTab,
                    activeAccount = activeAccount,
                    store = store,
                    api = api,
                    navigationIcon = back,
                    onRequireLogin = { launchWebViewLogin(true) },
                    onOpenUserProfile = { uid ->
                        selectedProfileUid = uid
                        nav.push(RouteUserProfile)
                    },
                    onAccountUpdated = { reloadLocal() },
                    onToast = { toast.show(it) },
                )

                RouteUserProfile -> UserProfileScreen(
                    serverUrl = serverUrl,
                    targetUid = selectedProfileUid,
                    activeAccount = activeAccount,
                    store = store,
                    api = api,
                    navigationIcon = back,
                    onRequireLogin = { launchWebViewLogin(true) },
                    onOpenPost = { postId ->
                        selectedPostId = postId
                        nav.push(RoutePostDetail)
                    },
                    onOpenUserFollows = { uid, initialTab ->
                        followTargetUid = uid
                        followInitialTab = initialTab
                        nav.push(RouteFollows)
                    },
                    onAccountUpdated = { reloadLocal() },
                    onToast = { toast.show(it) },
                )

                RouteDrafts -> DraftsScreen(
                    store = store,
                    navigationIcon = back,
                    onEditDraft = { draft ->
                        editingPost = null
                        editingDraft = draft
                        composerInitialBoardId = draft.boardId
                        nav.push(RouteComposer)
                    },
                    onToast = { toast.show(it) },
                )

                RouteBrowsingHistory -> BrowsingHistoryScreen(
                    store = store,
                    navigationIcon = back,
                    onOpenPost = { postId ->
                        selectedPostId = postId
                        nav.push(RoutePostDetail)
                    },
                    onToast = { toast.show(it) },
                )

                RouteAdminReview -> AdminReviewScreen(
                    activeAccount = activeAccount,
                    store = store,
                    api = api,
                    navigationIcon = back,
                    onAccountUpdated = { reloadLocal() },
                    onToast = { toast.show(it) },
                )

                RouteBoard -> {
                    val board = selectedBoard
                    if (board != null) {
                        BoardDetailScreen(
                            serverUrl = serverUrl,
                            board = board,
                            activeAccount = activeAccount,
                            api = api,
                            navigationIcon = back,
                            onOpenPost = { postId ->
                                selectedPostId = postId
                                nav.push(RoutePostDetail)
                            },
                            onOpenUserProfile = { uid ->
                                selectedProfileUid = uid
                                nav.push(RouteUserProfile)
                            },
                            onOpenComposerForBoard = { bId ->
                                if (activeAccount == null) {
                                    toast.show("发帖请先登录账号")
                                    launchWebViewLogin(true)
                                } else {
                                    editingPost = null
                                    editingDraft = null
                                    composerInitialBoardId = bId
                                    nav.push(RouteComposer)
                                }
                            },
                            onToast = { toast.show(it) },
                        )
                    }
                }

                RoutePostDetail -> PostDetailScreen(
                    serverUrl = serverUrl,
                    postId = selectedPostId,
                    activeAccount = activeAccount,
                    isAdmin = communityStats?.isAdmin == true,
                    store = store,
                    api = api,
                    onBack = { nav.pop() },
                    onOpenSearch = { nav.push(RouteSearch) },
                    onOpenComposer = {
                        if (activeAccount == null) {
                            toast.show("发帖请先登录账号")
                            launchWebViewLogin(true)
                        } else {
                            editingPost = null
                            editingDraft = null
                            composerInitialBoardId = ""
                            nav.push(RouteComposer)
                        }
                    },
                    onOpenUserProfile = { uid ->
                        selectedProfileUid = uid
                        nav.push(RouteUserProfile)
                    },
                    onEditPost = { p ->
                        editingPost = p
                        editingDraft = null
                        composerInitialBoardId = p.boardId
                        nav.push(RouteComposer)
                    },
                    onRequireLogin = { launchWebViewLogin(true) },
                    onDeleted = { nav.pop() },
                    onAccountUpdated = { reloadLocal() },
                    onToast = { toast.show(it) },
                )

                RouteComposer -> MarkdownComposerScreen(
                    serverUrl = serverUrl,
                    initialBoardId = composerInitialBoardId,
                    editingPost = editingPost,
                    editingDraft = editingDraft,
                    activeAccount = activeAccount,
                    store = store,
                    api = api,
                    navigationIcon = back,
                    onRequireLogin = { launchWebViewLogin(true) },
                    onPublished = { newPostId ->
                        editingPost = null
                        editingDraft = null
                        selectedPostId = newPostId
                        nav.pop()
                        nav.push(RoutePostDetail)
                    },
                    onAccountUpdated = { reloadLocal() },
                    onToast = { toast.show(it) },
                )

                RouteCheckIn -> CheckInScreen(
                    activeAccount = activeAccount,
                    store = store,
                    api = api,
                    navigationIcon = back,
                    onRequireLogin = { launchWebViewLogin(true) },
                    onStatsUpdated = { communityStats = it },
                    onAccountUpdated = { reloadLocal() },
                    onOpenLevelGrowth = { nav.push(RouteLevelGrowth) },
                    onOpenPointsLedger = { nav.push(RoutePointsLedger) },
                    onToast = { toast.show(it) },
                )

                RouteLevelGrowth -> LevelGrowthScreen(
                    activeAccount = activeAccount,
                    store = store,
                    api = api,
                    navigationIcon = back,
                    onRequireLogin = { launchWebViewLogin(true) },
                    onAccountUpdated = { reloadLocal() },
                    onToast = { toast.show(it) },
                )

                RoutePointsLedger -> PointsLedgerScreen(
                    activeAccount = activeAccount,
                    store = store,
                    api = api,
                    navigationIcon = back,
                    onRequireLogin = { launchWebViewLogin(true) },
                    onAccountUpdated = { reloadLocal() },
                    onToast = { toast.show(it) },
                )

                RouteAccounts -> AccountManagementScreen(
                    accounts = accounts,
                    activeAccount = activeAccount,
                    navigationIcon = back,
                    onSelectAccount = { acc ->
                        store.setActiveUid(acc.user.uid)
                        activeUid = acc.user.uid
                        toast.show("已切换为 ${acc.user.username.ifBlank { acc.user.uid }}")
                    },
                    onAddAccount = { launchWebViewLogin(true) },
                    onSyncProfile = {
                        val acc = activeAccount ?: return@AccountManagementScreen
                        scope.launch {
                            runCatching { api.fetchMe(acc, store) }
                                .onSuccess { (freshUser, updatedAcc) ->
                                    store.upsertAccount(updatedAcc.copy(user = freshUser))
                                    reloadLocal()
                                    toast.show("会话状态正常")
                                }
                                .onFailure { e ->
                                    toast.show("会话校验失败：${e.message}")
                                }
                        }
                    },
                    onRequestSignOut = { showSignOutDialog = true },
                )

                RouteProfile -> ProfileEditScreen(
                    activeAccount = activeAccount,
                    store = store,
                    api = api,
                    navigationIcon = back,
                    onAccountUpdated = { reloadLocal() },
                    onSaved = {
                        reloadLocal()
                        toast.show("资料已保存")
                        nav.pop()
                    },
                    onToast = { toast.show(it) },
                )

                RouteSecurity -> AccountSecurityScreen(
                    activeAccount = activeAccount,
                    store = store,
                    api = api,
                    navigationIcon = back,
                    onOpenDevices = { nav.push(RouteDevices) },
                    onFrozen = { uid ->
                        store.removeAccount(uid)
                        reloadLocal()
                        toast.show("账号已冻结，全部设备已下线")
                        nav.pop()
                    },
                    onToast = { toast.show(it) },
                )

                RouteDevices -> DevicesScreen(
                    activeAccount = activeAccount,
                    store = store,
                    api = api,
                    navigationIcon = back,
                    onToast = { toast.show(it) },
                )

                RouteHistory -> HistoryScreen(
                    items = history,
                    navigationIcon = back,
                    onClear = {
                        store.clearHistory()
                        history = emptyList()
                        toast.show("已清空授权记录")
                    },
                )
            }
        }

        MochiDialog(
            visible = showSignOutDialog,
            onDismissRequest = { showSignOutDialog = false },
            title = "退出当前代理账号？",
            message = "退出后将吊销本机代理令牌，其他应用需要重新登录后才可代理授权。",
            actions = persistentListOf(
                MochiDialogAction("取消", MochiDialogActionRole.Cancel),
                MochiDialogAction("退出登录", MochiDialogActionRole.Destructive) {
                    val acc = activeAccount ?: return@MochiDialogAction
                    scope.launch {
                        api.logout(acc)
                        store.removeAccount(acc.user.uid)
                        reloadLocal()
                        toast.show("已退出登录")
                    }
                },
            ),
        )

        MochiDialog(
            visible = showUpdateDialog && updateInfo != null,
            onDismissRequest = {
                if (!downloadingUpdate && updateInfo?.forceUpdate != true) {
                    showUpdateDialog = false
                }
            },
            title = if (updateInfo?.forceUpdate == true) {
                "必须更新至 v${updateInfo?.versionName.orEmpty()}"
            } else {
                "发现新版本 v${updateInfo?.versionName.orEmpty()}"
            },
            message = buildString {
                val info = updateInfo
                if (info != null) {
                    if (info.changelog.isNotBlank()) {
                        append(info.changelog)
                        append("\n\n")
                    }
                    if (info.sizeBytes > 0) {
                        val sizeMb = String.format(Locale.US, "%.1f MB", info.sizeBytes / 1024.0 / 1024.0)
                        append("安装包大小：$sizeMb")
                    }
                    if (downloadingUpdate) {
                        append("\n正在下载安装包... ${downloadProgress}%")
                    } else if (activeAccount == null) {
                        append("\n\n下载安装包需要先登录风梨社区账号。")
                    }
                }
            },
            actions = if (downloadingUpdate) {
                persistentListOf(
                    MochiDialogAction("下载中 ${downloadProgress}%", MochiDialogActionRole.Default) {},
                )
            } else if (activeAccount == null) {
                persistentListOf(
                    MochiDialogAction("稍后再说", MochiDialogActionRole.Cancel) { showUpdateDialog = false },
                    MochiDialogAction("去登录", MochiDialogActionRole.Default) {
                        showUpdateDialog = false
                        launchWebViewLogin(true)
                    },
                )
            } else if (updateInfo?.forceUpdate == true) {
                persistentListOf(
                    MochiDialogAction("立即下载并安装", MochiDialogActionRole.Default) {
                        val info = updateInfo ?: return@MochiDialogAction
                        val acc = activeAccount
                        downloadingUpdate = true
                        downloadProgress = 0
                        scope.launch {
                            val dest = File(File(context.cacheDir, "updates"), "windypear-pass-${info.versionCode}.apk")
                            runCatching {
                                api.downloadAppUpdate(
                                    account = acc,
                                    store = store,
                                    downloadUrl = info.downloadUrl,
                                    destFile = dest,
                                    expectedSha256 = info.sha256,
                                    onProgress = { dl, total ->
                                        if (total > 0) {
                                            downloadProgress = ((dl * 100) / total).toInt().coerceIn(0, 100)
                                        }
                                    },
                                )
                            }.onSuccess { (apkFile, updatedAcc) ->
                                store.upsertAccount(updatedAcc)
                                reloadLocal()
                                downloadingUpdate = false
                                showUpdateDialog = false
                                installApkFile(context, apkFile) { msg -> toast.show(msg) }
                            }.onFailure { e ->
                                downloadingUpdate = false
                                toast.show(e.message ?: "下载失败")
                            }
                        }
                    },
                )
            } else {
                persistentListOf(
                    MochiDialogAction("稍后再说", MochiDialogActionRole.Cancel) { showUpdateDialog = false },
                    MochiDialogAction("立即下载并安装", MochiDialogActionRole.Default) {
                        val info = updateInfo ?: return@MochiDialogAction
                        val acc = activeAccount
                        downloadingUpdate = true
                        downloadProgress = 0
                        scope.launch {
                            val dest = File(File(context.cacheDir, "updates"), "windypear-pass-${info.versionCode}.apk")
                            runCatching {
                                api.downloadAppUpdate(
                                    account = acc,
                                    store = store,
                                    downloadUrl = info.downloadUrl,
                                    destFile = dest,
                                    expectedSha256 = info.sha256,
                                    onProgress = { dl, total ->
                                        if (total > 0) {
                                            downloadProgress = ((dl * 100) / total).toInt().coerceIn(0, 100)
                                        }
                                    },
                                )
                            }.onSuccess { (apkFile, updatedAcc) ->
                                store.upsertAccount(updatedAcc)
                                reloadLocal()
                                downloadingUpdate = false
                                showUpdateDialog = false
                                installApkFile(context, apkFile) { msg -> toast.show(msg) }
                            }.onFailure { e ->
                                downloadingUpdate = false
                                toast.show(e.message ?: "下载失败")
                            }
                        }
                    },
                )
            },
        )

        MochiToastHost(toast)
    }
}

@Composable
private fun AppsCatalogTab(
    serverUrl: String,
    activeAccount: BrokerAccount?,
    store: BrokerStore,
    api: OidcsApiClient,
    onRequireLogin: () -> Unit,
    onAccountUpdated: () -> Unit,
    onToast: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var apps by remember { mutableStateOf<List<CatalogAppItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var refreshTick by remember { mutableStateOf(0) }
    var selectedApp by remember { mutableStateOf<CatalogAppItem?>(null) }
    var downloadingAppId by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableStateOf(0) }

    fun loadApps(showError: Boolean) {
        loading = true
        scope.launch {
            runCatching { api.fetchAppsCatalog(serverUrl) }
                .onSuccess {
                    apps = it
                    refreshTick++
                }
                .onFailure { e -> if (showError) onToast("加载应用列表失败：${e.message}") }
            loading = false
        }
    }

    LaunchedEffect(serverUrl) {
        loadApps(showError = false)
    }

    fun startAppDownload(app: CatalogAppItem) {
        val acc = activeAccount
        if (acc == null) {
            selectedApp = null
            onRequireLogin()
            return
        }
        downloadingAppId = app.appId
        downloadProgress = 0
        scope.launch {
            val dest = File(File(context.cacheDir, "updates"), "${app.appId}-${app.versionCode}.apk")
            runCatching {
                api.downloadAppUpdate(
                    account = acc,
                    store = store,
                    downloadUrl = app.downloadUrl,
                    destFile = dest,
                    expectedSha256 = app.sha256,
                    onProgress = { dl, total ->
                        if (total > 0) {
                            downloadProgress = ((dl * 100) / total).toInt().coerceIn(0, 100)
                        }
                    },
                )
            }.onSuccess { (apkFile, updatedAcc) ->
                store.upsertAccount(updatedAcc)
                onAccountUpdated()
                downloadingAppId = null
                selectedApp = null
                installApkFile(context, apkFile, onToast)
                refreshTick++
            }.onFailure { e ->
                downloadingAppId = null
                if (e is OidcsApiException && e.statusCode == 401) {
                    selectedApp = null
                    onRequireLogin()
                } else {
                    onToast(e.message ?: "下载失败")
                }
            }
        }
    }

    MochiLazyCompactTitleScaffold(
        title = "应用",
        actions = {
            MochiBarIconButton(
                onClick = { loadApps(showError = true) },
                modifier = Modifier.semantics { contentDescription = "刷新应用列表" },
            ) {
                MochiLucideIcon("refresh-cw")
            }
        },
    ) {
        if (activeAccount == null) {
            item(key = "apps_login_hint") {
                MochiListSection(header = "登录提示") {
                    MochiListRow(
                        title = "尚未登录风梨社区",
                        subtitle = "下载与更新应用需要验证手机端登录会话",
                        value = "去登录",
                        chevron = true,
                        leading = { MochiLucideIcon("log-in") },
                        onClick = onRequireLogin,
                    )
                }
            }
        }

        if (loading && apps.isEmpty()) {
            item(key = "apps_loading") {
                MochiEmptyState(
                    title = "正在加载应用…",
                    message = "正在检查可下载与可更新的应用",
                    icon = { MochiLucideIcon("layout-grid", size = 36.dp) },
                )
            }
        } else if (apps.isEmpty()) {
            item(key = "apps_empty") {
                MochiEmptyState(
                    title = "暂无可用应用",
                    message = "服务端尚未发布应用安装包，请稍后再试。",
                    icon = { MochiLucideIcon("layout-grid", size = 36.dp) },
                )
            }
        } else {
            item(key = "apps_list_$refreshTick") {
                MochiListSection(header = "我们的应用") {
                    apps.forEach { app ->
                        val local = remember(app.packageName, refreshTick) {
                            queryInstalledAppStatus(context, app.packageName)
                        }
                        val hasUpdate = local.installed && app.versionCode > local.versionCode
                        val statusBadge = when {
                            downloadingAppId == app.appId -> "${downloadProgress}%"
                            !local.installed -> "下载"
                            hasUpdate -> "更新"
                            app.packageName == context.packageName -> "最新"
                            else -> "已安装"
                        }
                        val subtitle = buildString {
                            if (app.description.isNotBlank()) {
                                append(app.description)
                                append("\n")
                            }
                            when {
                                !local.installed -> append("未安装 · 最新 v${app.versionName}")
                                hasUpdate -> append("当前 v${local.versionName} · 可更新至 v${app.versionName}")
                                else -> append("已安装 v${local.versionName}（已是最新）")
                            }
                        }
                        MochiListRow(
                            title = app.name.ifBlank { app.appId },
                            subtitle = subtitle,
                            value = statusBadge,
                            chevron = true,
                            leading = {
                                MochiLucideIcon(
                                    if (app.packageName == context.packageName) "shield-check" else "smartphone",
                                )
                            },
                            onClick = {
                                if (activeAccount == null) {
                                    onRequireLogin()
                                } else {
                                    selectedApp = app
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    val currentApp = selectedApp
    val currentLocal = remember(currentApp?.packageName, refreshTick) {
        currentApp?.let { queryInstalledAppStatus(context, it.packageName) }
    }
    val isDownloadingCurrent = currentApp != null && downloadingAppId == currentApp.appId
    val canLaunchCurrent = currentApp != null && currentLocal?.installed == true && currentApp.packageName != context.packageName
    val currentHasUpdate = currentApp != null && currentLocal?.installed == true && currentApp.versionCode > currentLocal.versionCode

    MochiDialog(
        visible = currentApp != null,
        onDismissRequest = { if (!isDownloadingCurrent) selectedApp = null },
        title = currentApp?.name.orEmpty(),
        message = buildString {
            if (currentApp != null) {
                if (currentApp.description.isNotBlank()) {
                    append(currentApp.description)
                    append("\n\n")
                }
                append("最新版本：v${currentApp.versionName} (${currentApp.versionCode})")
                if (currentLocal?.installed == true) {
                    append("\n本机已安装：v${currentLocal.versionName} (${currentLocal.versionCode})")
                } else {
                    append("\n本机状态：未安装")
                }
                if (currentApp.sizeBytes > 0) {
                    val sizeMb = String.format(Locale.US, "%.1f MB", currentApp.sizeBytes / 1024.0 / 1024.0)
                    append("\n安装包大小：$sizeMb")
                }
                if (currentApp.changelog.isNotBlank()) {
                    append("\n更新说明：${currentApp.changelog}")
                }
                if (isDownloadingCurrent) {
                    append("\n\n正在下载安装包... ${downloadProgress}%")
                }
            }
        },
        actions = when {
            isDownloadingCurrent -> persistentListOf(
                MochiDialogAction("下载中 ${downloadProgress}%", MochiDialogActionRole.Default) {},
            )
            currentApp == null -> persistentListOf(
                MochiDialogAction("关闭", MochiDialogActionRole.Cancel) { selectedApp = null },
            )
            canLaunchCurrent && !currentHasUpdate -> persistentListOf(
                MochiDialogAction("取消", MochiDialogActionRole.Cancel) { selectedApp = null },
                MochiDialogAction("重新下载", MochiDialogActionRole.Default) { startAppDownload(currentApp) },
                MochiDialogAction("打开应用", MochiDialogActionRole.Default) {
                    val launch = context.packageManager.getLaunchIntentForPackage(currentApp.packageName)
                    if (launch != null) {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(launch)
                        selectedApp = null
                    } else {
                        onToast("无法启动该应用")
                    }
                },
            )
            else -> persistentListOf(
                MochiDialogAction("取消", MochiDialogActionRole.Cancel) { selectedApp = null },
                MochiDialogAction(
                    if (currentHasUpdate) "立即更新" else if (currentLocal?.installed == true) "重新下载" else "下载安装",
                    MochiDialogActionRole.Default,
                ) { startAppDownload(currentApp) },
            )
        },
    )
}

@Composable
private fun MeTab(
    serverUrl: String,
    activeAccount: BrokerAccount?,
    communityStats: CommunityMeStats?,
    draftsCount: Int,
    browsingCount: Int,
    store: BrokerStore,
    api: OidcsApiClient,
    onOpenQrScan: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLogin: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenCheckIn: () -> Unit,
    onOpenLevelGrowth: () -> Unit,
    onOpenPointsLedger: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenFollowers: () -> Unit,
    onOpenFollowing: () -> Unit,
    onOpenDrafts: () -> Unit,
    onOpenBrowsingHistory: () -> Unit,
    onOpenAdminReview: () -> Unit,
    onOpenPost: (String) -> Unit,
    onOpenComposer: () -> Unit,
) {
    var feedTab by remember { mutableIntStateOf(0) } // 0 = 我的帖子, 1 = 我的收藏
    var myPosts by remember { mutableStateOf<List<CommunityPost>>(emptyList()) }
    var favPosts by remember { mutableStateOf<List<CommunityPost>>(emptyList()) }
    var loadingFeed by remember { mutableStateOf(false) }

    LaunchedEffect(activeAccount?.user?.uid, feedTab) {
        val acc = activeAccount ?: run {
            myPosts = emptyList()
            favPosts = emptyList()
            return@LaunchedEffect
        }
        loadingFeed = true
        if (feedTab == 0) {
            runCatching {
                api.fetchCommunityPosts(
                    serverUrl = serverUrl,
                    authorUid = "me",
                    accessToken = acc.accessToken,
                )
            }.onSuccess { myPosts = it }
        } else {
            runCatching { api.fetchFavorites(acc, store) }
                .onSuccess { (list, _) -> favPosts = list }
        }
        loadingFeed = false
    }

    MochiLazyCompactTitleScaffold(
        title = "我的",
        actions = {
            MochiBarGroup(navId = "me.actions") {
                MochiBarGroupItem(
                    onClick = onOpenQrScan,
                    modifier = Modifier.semantics { contentDescription = "扫一扫" },
                    navId = "me.scan",
                    contentKey = "scan",
                ) {
                    MochiLucideIcon("scan-line")
                }
                MochiBarGroupItem(
                    onClick = onOpenSettings,
                    modifier = Modifier.semantics { contentDescription = "设置" },
                    navId = "me.settings",
                    contentKey = "settings",
                ) {
                    MochiLucideIcon("settings")
                }
            }
        },
    ) {
        // 个人主页头卡（头像、昵称、Lv.X、签名、签到按钮 + 4栏数据）
        item(key = "me_profile_card") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MochiTheme.colorScheme.surface)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (activeAccount != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(modifier = Modifier.clickable(onClick = onOpenProfile)) {
                            BrokerAvatar(
                                avatarUrl = activeAccount.user.avatarUrl,
                                initials = PkceUtils.initialsOf(activeAccount.user.username.ifBlank { activeAccount.user.uid }),
                                size = 60.dp,
                                api = api,
                            )
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable(onClick = onOpenProfile),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = activeAccount.user.username.ifBlank { activeAccount.user.uid },
                                    style = MochiTheme.textStyles.titleLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFF2563EB).copy(alpha = 0.14f))
                                        .clickable(onClick = onOpenLevelGrowth)
                                        .padding(horizontal = 6.dp, vertical = 1.dp),
                                ) {
                                    Text(
                                        text = "Lv.${communityStats?.level ?: 1}",
                                        style = MochiTheme.textStyles.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = Color(0xFF2563EB),
                                    )
                                }
                            }
                            Text(
                                text = activeAccount.user.signature.ifBlank { "这个人很懒，还没有写签名" },
                                style = MochiTheme.textStyles.bodySmall,
                                color = MochiTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        // 右侧签到胶囊
                        val checked = communityStats?.checkedInToday == true
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (checked) MochiTheme.colorScheme.surfaceVariant
                                    else MochiTheme.colorScheme.primary,
                                )
                                .clickable(onClick = onOpenCheckIn)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = if (checked) "已签 #${communityStats?.todayRank ?: 1}" else "签到",
                                style = MochiTheme.textStyles.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (checked) MochiTheme.colorScheme.onSurfaceVariant else MochiTheme.colorScheme.onPrimary,
                            )
                        }
                    }

                    // 4 栏社区个人数据：关注 | 粉丝 | 积分 | 等级
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        ProfileMetricCell(
                            value = "${communityStats?.followingCount ?: 0}",
                            label = "关注",
                            onClick = onOpenFollowing,
                        )
                        ProfileMetricCell(
                            value = "${communityStats?.followerCount ?: 0}",
                            label = "粉丝",
                            onClick = onOpenFollowers,
                        )
                        ProfileMetricCell(
                            value = "${communityStats?.points ?: 0}",
                            label = "积分",
                            onClick = onOpenPointsLedger,
                        )
                        ProfileMetricCell(
                            value = "Lv.${communityStats?.level ?: 1}",
                            label = "等级",
                            onClick = onOpenLevelGrowth,
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MochiAvatar(initials = "ID", size = 58.dp)
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("点击登录风梨社区", style = MochiTheme.textStyles.titleLarge)
                            Text(
                                text = "登录开启发帖、签到与关注互动",
                                style = MochiTheme.textStyles.bodySmall,
                                color = MochiTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        MochiButton(onClick = onOpenLogin) { Text("登录") }
                    }
                }
            }
        }

        // 4 格快捷功能卡片（签到、收藏、草稿、浏览记录）
        item(key = "me_shortcuts") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MochiTheme.colorScheme.surface)
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                ProfileShortcutTile("calendar-check", "签到", onClick = onOpenCheckIn)
                ProfileShortcutTile("star", "收藏", onClick = onOpenFavorites)
                ProfileShortcutTile("file-pen", if (draftsCount > 0) "草稿($draftsCount)" else "草稿", onClick = onOpenDrafts)
                ProfileShortcutTile("clock", if (browsingCount > 0) "足迹($browsingCount)" else "足迹", onClick = onOpenBrowsingHistory)
            }
        }

        // 管理员审核中心横条（仅管理员可见）
        if (communityStats?.isAdmin == true) {
            item(key = "me_admin_review") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MochiTheme.colorScheme.primary.copy(alpha = 0.10f))
                        .clickable(onClick = onOpenAdminReview)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MochiLucideIcon("shield-alert", size = 18.dp, tint = MochiTheme.colorScheme.primary)
                    Text(
                        text = "审核中心",
                        style = MochiTheme.textStyles.subhead.copy(fontWeight = FontWeight.SemiBold),
                        color = MochiTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${communityStats.pendingReviewCount} 项待处理 ›",
                        style = MochiTheme.textStyles.bodySmall,
                        color = MochiTheme.colorScheme.primary,
                    )
                }
            }
        }

        // 个人主页内容流（我的帖子 / 我的收藏）
        if (activeAccount != null) {
            item(key = "me_feed_tabs") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    Text(
                        text = "我的帖子",
                        style = MochiTheme.textStyles.navTitle.copy(
                            fontWeight = if (feedTab == 0) FontWeight.Bold else FontWeight.Normal,
                        ),
                        color = if (feedTab == 0) MochiTheme.colorScheme.onSurface else MochiTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable { feedTab = 0 },
                    )
                    Text(
                        text = "我的收藏",
                        style = MochiTheme.textStyles.navTitle.copy(
                            fontWeight = if (feedTab == 1) FontWeight.Bold else FontWeight.Normal,
                        ),
                        color = if (feedTab == 1) MochiTheme.colorScheme.onSurface else MochiTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable { feedTab = 1 },
                    )
                }
            }

            val displayPosts = if (feedTab == 0) myPosts else favPosts
            if (loadingFeed && displayPosts.isEmpty()) {
                item(key = "me_feed_loading") {
                    MochiEmptyState(
                        title = "加载中…",
                        message = "",
                        icon = { MochiLucideIcon("file-text", size = 32.dp) },
                    )
                }
            } else if (displayPosts.isEmpty()) {
                item(key = "me_feed_empty") {
                    MochiEmptyState(
                        title = if (feedTab == 0) "还没有发过帖子" else "还没有收藏帖子",
                        message = if (feedTab == 0) "分享你的想法，发一篇帖子吧" else "在帖子详情底部点亮星标即可收藏",
                        icon = { MochiLucideIcon(if (feedTab == 0) "square-pen" else "star", size = 32.dp) },
                        action = if (feedTab == 0) {
                            { MochiButton(onClick = onOpenComposer) { Text("去发帖") } }
                        } else null,
                    )
                }
            } else {
                item(key = "me_feed_cards") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        displayPosts.forEach { post ->
                            CommunityPostCard(
                                post = post,
                                api = api,
                                onClick = { onOpenPost(post.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileMetricCell(value: String, label: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            style = MochiTheme.textStyles.navTitle.copy(fontWeight = FontWeight.Bold),
        )
        Text(
            text = label,
            style = MochiTheme.textStyles.bodySmall,
            color = MochiTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ProfileShortcutTile(icon: String, label: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        MochiLucideIcon(icon, size = 22.dp, tint = MochiTheme.colorScheme.primary)
        Text(text = label, style = MochiTheme.textStyles.bodySmall)
    }
}

@Composable
private fun SettingsScreen(
    accountsCount: Int,
    activeAccount: BrokerAccount?,
    historyCount: Int,
    updateInfo: AppUpdateInfo?,
    checkingUpdate: Boolean,
    navigationIcon: @Composable () -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenDevices: () -> Unit,
    onOpenHistory: () -> Unit,
    onCheckUpdate: () -> Unit,
) {
    MochiLazyCompactTitleScaffold(
        title = "设置",
        navigationIcon = navigationIcon,
    ) {
        item(key = "settings_account") {
            MochiListSection(header = "账号与安全") {
                MochiListRow(
                    title = "账号管理",
                    subtitle = if (accountsCount > 0) "已登录 $accountsCount 个账号，支持切换与退出" else "登录或添加账号",
                    value = if (accountsCount > 0) "$accountsCount" else "未登录",
                    chevron = true,
                    leading = { MochiLucideIcon("users") },
                    onClick = onOpenAccounts,
                )
                if (activeAccount != null) {
                    MochiListRow(
                        title = "编辑账号资料",
                        subtitle = activeAccount.user.signature.ifBlank { "修改头像、用户名、签名与手机号" },
                        chevron = true,
                        leading = { MochiLucideIcon("user-pen") },
                        onClick = onOpenProfile,
                    )
                    MochiListRow(
                        title = "账号安全",
                        subtitle = "新设备验证、修改密码与自助冻结",
                        chevron = true,
                        leading = { MochiLucideIcon("shield") },
                        onClick = onOpenSecurity,
                    )
                    MochiListRow(
                        title = "在线设备管理",
                        value = activeAccount.deviceName.ifBlank { "本机" },
                        chevron = true,
                        leading = { MochiLucideIcon("smartphone") },
                        onClick = onOpenDevices,
                    )
                }
            }
        }

        item(key = "settings_other") {
            MochiListSection(header = "代理与关于") {
                MochiListRow(
                    title = "授权记录",
                    value = "$historyCount",
                    chevron = true,
                    leading = { MochiLucideIcon("history") },
                    onClick = onOpenHistory,
                )
                MochiListRow(
                    title = "检查更新",
                    subtitle = if (updateInfo?.available == true && updateInfo.hasUpdate) {
                        "发现新版本 v${updateInfo.versionName}"
                    } else {
                        "当前版本 v${BuildConfig.VERSION_NAME}"
                    },
                    value = when {
                        checkingUpdate -> "检查中…"
                        updateInfo?.available == true && updateInfo.hasUpdate -> "有更新"
                        else -> "v${BuildConfig.VERSION_NAME}"
                    },
                    chevron = true,
                    leading = { MochiLucideIcon("download") },
                    onClick = onCheckUpdate,
                )
            }
        }
    }
}

@Composable
private fun AccountManagementScreen(
    accounts: List<BrokerAccount>,
    activeAccount: BrokerAccount?,
    navigationIcon: @Composable () -> Unit,
    onSelectAccount: (BrokerAccount) -> Unit,
    onAddAccount: () -> Unit,
    onSyncProfile: () -> Unit,
    onRequestSignOut: () -> Unit,
) {
    MochiLazyCompactTitleScaffold(
        title = "账号管理",
        navigationIcon = navigationIcon,
        actions = {
            MochiBarIconButton(
                onClick = onAddAccount,
                modifier = Modifier.semantics { contentDescription = "添加账号" },
            ) {
                MochiLucideIcon("plus")
            }
        },
    ) {
        if (accounts.isEmpty()) {
            item(key = "acc_empty") {
                MochiEmptyState(
                    title = "尚未登录任何账号",
                    message = "登录风梨社区账号后，可在本页管理多个账号并一键切换。",
                    icon = { MochiLucideIcon("users", size = 36.dp) },
                    action = {
                        MochiButton(onClick = onAddAccount) {
                            Text("立即登录")
                        }
                    },
                )
            }
        } else {
            item(key = "acc_list") {
                MochiListSection(header = "已登录账号") {
                    accounts.forEach { acc ->
                        MochiListRow(
                            title = acc.user.username.ifBlank { acc.user.uid },
                            subtitle = "UID ${acc.user.uid}",
                            value = if (acc.user.uid == activeAccount?.user?.uid) "当前" else null,
                            checked = acc.user.uid == activeAccount?.user?.uid,
                            leading = { MochiLucideIcon("user") },
                            onClick = { onSelectAccount(acc) },
                        )
                    }
                    MochiListButton("添加其他账号", onClick = onAddAccount)
                }
            }

            if (activeAccount != null) {
                item(key = "acc_actions") {
                    MochiListSection(header = "当前会话") {
                        MochiListButton("校验当前代理会话", onClick = onSyncProfile)
                        MochiListButton(
                            text = "退出当前账号",
                            destructive = true,
                            centered = true,
                            onClick = onRequestSignOut,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileEditScreen(
    activeAccount: BrokerAccount?,
    store: BrokerStore,
    api: OidcsApiClient,
    navigationIcon: @Composable () -> Unit,
    onAccountUpdated: () -> Unit,
    onSaved: () -> Unit,
    onToast: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val user = activeAccount?.user
    var username by remember(user?.uid) { mutableStateOf(user?.username.orEmpty()) }
    var signature by remember(user?.uid) { mutableStateOf(user?.signature.orEmpty()) }
    var phone by remember(user?.uid) { mutableStateOf(user?.phone.orEmpty()) }
    var avatarUrl by remember(user?.uid, user?.avatarUrl) { mutableStateOf(user?.avatarUrl.orEmpty()) }
    var saving by remember { mutableStateOf(false) }
    var uploadingAvatar by remember { mutableStateOf(false) }

    val pickAvatarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val acc = activeAccount ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        uploadingAvatar = true
        scope.launch {
            runCatching {
                val webpBytes = prepareAvatarWebPBytes(context, uri)
                api.uploadAvatar(acc, store, webpBytes, "image/webp", "avatar.webp")
            }.onSuccess { (freshUser, updatedAcc) ->
                store.upsertAccount(updatedAcc.copy(user = freshUser))
                avatarUrl = freshUser.avatarUrl
                uploadingAvatar = false
                onAccountUpdated()
                onToast("头像已更新")
            }.onFailure { e ->
                uploadingAvatar = false
                onToast("头像上传失败：${e.message}")
            }
        }
    }

    fun save() {
        val acc = activeAccount ?: return
        if (username.isBlank()) {
            onToast("用户名不能为空")
            return
        }
        saving = true
        scope.launch {
            runCatching { api.updateProfile(acc, store, username, signature, phone) }
                .onSuccess { (freshUser, updatedAcc) ->
                    store.upsertAccount(updatedAcc.copy(user = freshUser))
                    saving = false
                    onSaved()
                }
                .onFailure { e ->
                    saving = false
                    onToast("保存失败：${e.message}")
                }
        }
    }

    MochiLazyCompactTitleScaffold(
        title = "编辑资料",
        navigationIcon = navigationIcon,
        actions = {
            MochiBarButton(
                text = if (saving) "保存中" else "保存",
                onClick = { if (!saving) save() },
                enabled = !saving && activeAccount != null,
                navId = "broker.add",
            )
        },
    ) {
        if (user == null) {
            item(key = "empty") {
                MochiEmptyState(
                    title = "未登录账号",
                    message = "请先登录后再编辑账号资料。",
                    icon = { MochiLucideIcon("user", size = 36.dp) },
                )
            }
        } else {
            item(key = "avatar") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BrokerAvatar(
                        avatarUrl = avatarUrl,
                        initials = PkceUtils.initialsOf(username.ifBlank { user.uid }),
                        size = 76.dp,
                        api = api,
                    )
                    MochiButton(
                        onClick = { pickAvatarLauncher.launch("image/*") },
                        enabled = !uploadingAvatar,
                    ) {
                        Text(if (uploadingAvatar) "正在上传头像" else "更换头像")
                    }
                }
            }
            item(key = "form") {
                MochiListSection(
                    header = "基础资料",
                    footer = "绑定邮箱涉及账号安全，如需换绑请前往网页账户中心操作。",
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MochiTextField(
                            value = username,
                            onValueChange = { username = it },
                            placeholder = "用户名",
                            leading = { MochiLucideIcon("user", size = 18.dp) },
                        )
                        MochiTextField(
                            value = signature,
                            onValueChange = { signature = it },
                            placeholder = "个性签名",
                            leading = { MochiLucideIcon("pencil", size = 18.dp) },
                        )
                        MochiTextField(
                            value = phone,
                            onValueChange = { phone = it },
                            placeholder = "手机号码（选填）",
                            leading = { MochiLucideIcon("phone", size = 18.dp) },
                        )
                    }
                }
            }
            item(key = "readonly") {
                MochiListSection(header = "账号标识") {
                    MochiListRow(title = "UID", value = user.uid)
                    MochiListRow(title = "绑定邮箱", value = user.email.ifBlank { "未绑定" })
                }
            }
        }
    }
}

@Composable
private fun AccountSecurityScreen(
    activeAccount: BrokerAccount?,
    store: BrokerStore,
    api: OidcsApiClient,
    navigationIcon: @Composable () -> Unit,
    onOpenDevices: () -> Unit,
    onFrozen: (String) -> Unit,
    onToast: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var newDeviceVerifyEnabled by remember { mutableStateOf(true) }
    var maskedEmail by remember { mutableStateOf("") }
    var totpEnabled by remember { mutableStateOf(false) }
    var recoveryRemaining by remember { mutableStateOf(0) }

    var showDisableDialog by remember { mutableStateOf(false) }
    var disableEmailCode by remember { mutableStateOf("") }

    var showPasswordDialog by remember { mutableStateOf(false) }
    var oldPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }

    var showFreezeDialog by remember { mutableStateOf(false) }
    var freezePassword by remember { mutableStateOf("") }
    var freezeEmailCode by remember { mutableStateOf("") }
    var freezing by remember { mutableStateOf(false) }

    fun load() {
        val acc = activeAccount ?: return
        scope.launch {
            runCatching { api.fetchSecurity(acc, store) }
                .onSuccess { (sec, _) ->
                    newDeviceVerifyEnabled = sec.newDeviceVerificationEnabled
                    maskedEmail = sec.maskedEmail
                    totpEnabled = sec.totpEnabled
                    recoveryRemaining = sec.recoveryCodesRemaining
                }
                .onFailure { e -> onToast("加载安全设置失败：${e.message}") }
        }
    }

    LaunchedEffect(activeAccount?.user?.uid) { load() }

    MochiLazyCompactTitleScaffold(
        title = "账号安全",
        navigationIcon = navigationIcon,
    ) {
        if (activeAccount == null) {
            item(key = "empty") {
                MochiEmptyState(
                    title = "未登录账号",
                    message = "请先登录后再管理账号安全设置。",
                    icon = { MochiLucideIcon("shield", size = 36.dp) },
                )
            }
        } else {
            item(key = "protection") {
                MochiListSection(
                    header = "登录与验证保护",
                    footer = "开启新设备登录验证后，新手机端登录需验证绑定邮箱后才会加入在线设备。",
                ) {
                    MochiListRow(
                        title = "新设备登录验证",
                        subtitle = if (newDeviceVerifyEnabled) "已开启（推荐）" else "已关闭",
                        leading = { MochiLucideIcon("shield-check") },
                        trailing = {
                            MochiSwitch(
                                checked = newDeviceVerifyEnabled,
                                onCheckedChange = { wantEnable ->
                                    if (wantEnable) {
                                        scope.launch {
                                            runCatching { api.updateSecurity(activeAccount, store, true) }
                                                .onSuccess { (enabled, _) ->
                                                    newDeviceVerifyEnabled = enabled
                                                    onToast("已开启新设备登录验证")
                                                }
                                                .onFailure { e -> onToast("设置失败：${e.message}") }
                                        }
                                    } else {
                                        disableEmailCode = ""
                                        showDisableDialog = true
                                    }
                                },
                            )
                        },
                    )
                    MochiListRow(
                        title = "双因素认证 (TOTP)",
                        subtitle = if (totpEnabled) "剩余可用恢复码 $recoveryRemaining 个" else "可在网页账户中心绑定认证器",
                        value = if (totpEnabled) "已启用" else "未启用",
                        leading = { MochiLucideIcon("key-round") },
                    )
                    MochiListRow(
                        title = "修改登录密码",
                        chevron = true,
                        leading = { MochiLucideIcon("lock") },
                        onClick = {
                            oldPassword = ""
                            newPassword = ""
                            showPasswordDialog = true
                        },
                    )
                    MochiListRow(
                        title = "在线设备管理",
                        value = activeAccount.deviceName.ifBlank { "本机" },
                        chevron = true,
                        leading = { MochiLucideIcon("smartphone") },
                        onClick = onOpenDevices,
                    )
                }
            }

            item(key = "freeze") {
                MochiListSection(
                    header = "应急保护",
                    footer = "冻结后立即下线全部网页与手机设备并阻止登录，随时可在登录页验证身份自助解冻。",
                ) {
                    MochiListButton(
                        text = "自助冻结账号",
                        destructive = true,
                        centered = true,
                        onClick = {
                            freezePassword = ""
                            freezeEmailCode = ""
                            showFreezeDialog = true
                        },
                    )
                }
            }
        }
    }

    MochiDialog(
        visible = showDisableDialog,
        onDismissRequest = { showDisableDialog = false },
        title = "关闭新设备登录验证？",
        message = "关闭前需要验证绑定邮箱 ${maskedEmail.ifBlank { "验证码" }}。",
        actions = persistentListOf(
            MochiDialogAction("取消", MochiDialogActionRole.Cancel),
            MochiDialogAction("确认关闭", MochiDialogActionRole.Destructive) {
                val acc = activeAccount ?: return@MochiDialogAction
                scope.launch {
                    runCatching { api.updateSecurity(acc, store, false, disableEmailCode) }
                        .onSuccess { (enabled, _) ->
                            newDeviceVerifyEnabled = enabled
                            onToast("已关闭新设备登录验证")
                        }
                        .onFailure { e -> onToast("关闭失败：${e.message}") }
                }
            },
        ),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MochiTextField(
                value = disableEmailCode,
                onValueChange = { disableEmailCode = it.filter { ch -> ch.isDigit() }.take(6) },
                placeholder = "6 位邮箱验证码",
                leading = { MochiLucideIcon("mail", size = 18.dp) },
            )
            MochiButton(
                onClick = {
                    val acc = activeAccount ?: return@MochiButton
                    scope.launch {
                        runCatching { api.sendDisableSecurityCode(acc, store) }
                            .onSuccess { onToast("验证码已发送至 $maskedEmail") }
                            .onFailure { e -> onToast("发送失败：${e.message}") }
                    }
                },
            ) {
                Text("发送邮箱验证码")
            }
        }
    }

    MochiDialog(
        visible = showPasswordDialog,
        onDismissRequest = { showPasswordDialog = false },
        title = "修改登录密码",
        message = "新密码长度至少 6 位。",
        actions = persistentListOf(
            MochiDialogAction("取消", MochiDialogActionRole.Cancel),
            MochiDialogAction("确认修改", MochiDialogActionRole.Primary) {
                val acc = activeAccount ?: return@MochiDialogAction
                if (oldPassword.isBlank() || newPassword.length < 6) {
                    onToast("请填写旧密码且新密码不少于 6 位")
                    return@MochiDialogAction
                }
                scope.launch {
                    runCatching { api.changePassword(acc, store, oldPassword, newPassword) }
                        .onSuccess { onToast("密码已修改") }
                        .onFailure { e -> onToast("修改失败：${e.message}") }
                }
            },
        ),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MochiTextField(
                value = oldPassword,
                onValueChange = { oldPassword = it },
                placeholder = "当前密码",
                secure = true,
                leading = { MochiLucideIcon("lock", size = 18.dp) },
            )
            MochiTextField(
                value = newPassword,
                onValueChange = { newPassword = it },
                placeholder = "新密码（至少 6 位）",
                secure = true,
                leading = { MochiLucideIcon("key-round", size = 18.dp) },
            )
        }
    }

    MochiDialog(
        visible = showFreezeDialog,
        onDismissRequest = { if (!freezing) showFreezeDialog = false },
        title = "确认自助冻结账号？",
        message = "冻结后立即强制退出所有设备并禁止登录，验证当前密码和邮箱 ${maskedEmail.ifBlank { "" }} 后执行。",
        actions = persistentListOf(
            MochiDialogAction("取消", MochiDialogActionRole.Cancel),
            MochiDialogAction(if (freezing) "冻结中" else "确认冻结", MochiDialogActionRole.Destructive) {
                val acc = activeAccount ?: return@MochiDialogAction
                if (freezePassword.isBlank() || freezeEmailCode.length != 6) {
                    onToast("请输入当前密码和 6 位邮箱验证码")
                    return@MochiDialogAction
                }
                freezing = true
                scope.launch {
                    runCatching { api.selfFreezeAccount(acc, store, freezePassword, freezeEmailCode) }
                        .onSuccess {
                            freezing = false
                            showFreezeDialog = false
                            onFrozen(acc.user.uid)
                        }
                        .onFailure { e ->
                            freezing = false
                            onToast("冻结失败：${e.message}")
                        }
                }
            },
        ),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MochiTextField(
                value = freezePassword,
                onValueChange = { freezePassword = it },
                placeholder = "当前账号密码",
                secure = true,
                leading = { MochiLucideIcon("lock", size = 18.dp) },
            )
            MochiTextField(
                value = freezeEmailCode,
                onValueChange = { freezeEmailCode = it.filter { ch -> ch.isDigit() }.take(6) },
                placeholder = "6 位邮箱验证码",
                leading = { MochiLucideIcon("mail", size = 18.dp) },
            )
            MochiButton(
                onClick = {
                    val acc = activeAccount ?: return@MochiButton
                    scope.launch {
                        runCatching { api.sendFreezeCode(acc, store) }
                            .onSuccess { (email, _) ->
                                if (email.isNotBlank()) maskedEmail = email
                                onToast("验证码已发送至 ${email.ifBlank { maskedEmail }}")
                            }
                            .onFailure { e -> onToast("发送失败：${e.message}") }
                    }
                },
            ) {
                Text("发送邮箱验证码")
            }
        }
    }
}

@Composable
private fun DevicesScreen(
    activeAccount: BrokerAccount?,
    store: BrokerStore,
    api: OidcsApiClient,
    navigationIcon: @Composable () -> Unit,
    onToast: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var devices by remember { mutableStateOf<List<BrokerDevice>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var newDeviceVerifyEnabled by remember { mutableStateOf(true) }
    var maskedEmail by remember { mutableStateOf("") }
    var showDisableDialog by remember { mutableStateOf(false) }
    var disableEmailCode by remember { mutableStateOf("") }
    var pendingRevoke by remember { mutableStateOf<BrokerDevice?>(null) }

    fun load() {
        val acc = activeAccount ?: run {
            loading = false
            return
        }
        loading = true
        scope.launch {
            runCatching {
                val (list, updatedAcc) = api.listDevices(acc, store)
                val (sec, _) = api.fetchSecurity(updatedAcc, store)
                list to sec
            }.onSuccess { (list, sec) ->
                devices = list
                newDeviceVerifyEnabled = sec.newDeviceVerificationEnabled
                maskedEmail = sec.maskedEmail
                loading = false
            }.onFailure { err ->
                loading = false
                onToast("加载设备失败：${err.message}")
            }
        }
    }

    LaunchedEffect(activeAccount?.user?.uid) { load() }

    MochiLazyCompactTitleScaffold(
        title = "在线设备与安全",
        navigationIcon = navigationIcon,
        actions = {
            MochiBarIconButton(
                onClick = { load() },
                modifier = Modifier.semantics { contentDescription = "刷新" },
            ) {
                MochiLucideIcon("rotate-cw")
            }
        },
    ) {
        if (activeAccount != null) {
            item(key = "security") {
                MochiListSection(
                    header = "安全策略",
                    footer = "开启后，新手机端登录该账号时需通过邮箱验证码确认后才会加入在线设备。",
                ) {
                    MochiListRow(
                        title = "新设备登录验证",
                        subtitle = if (newDeviceVerifyEnabled) "已开启（推荐）" else "已关闭",
                        leading = { MochiLucideIcon("shield-check") },
                        trailing = {
                            MochiSwitch(
                                checked = newDeviceVerifyEnabled,
                                onCheckedChange = { wantEnable ->
                                    if (wantEnable) {
                                        scope.launch {
                                            runCatching { api.updateSecurity(activeAccount, store, true) }
                                                .onSuccess { (enabled, _) ->
                                                    newDeviceVerifyEnabled = enabled
                                                    onToast("已开启新设备登录验证")
                                                }
                                                .onFailure { e -> onToast("设置失败：${e.message}") }
                                        }
                                    } else {
                                        disableEmailCode = ""
                                        showDisableDialog = true
                                    }
                                },
                            )
                        },
                    )
                }
            }
        }

        if (!loading && devices.isEmpty()) {
            item(key = "empty") {
                MochiEmptyState(
                    title = "暂无在线设备",
                    message = "通过内嵌浏览器登录后，当前手机会自动计入在线设备。",
                    icon = { MochiLucideIcon("smartphone", size = 36.dp) },
                )
            }
        } else {
            item(key = "list") {
                MochiListSection(header = "在线设备") {
                    devices.forEach { device ->
                        val isCurrent = device.id == activeAccount?.deviceId
                        MochiListRow(
                            title = device.deviceName.ifBlank { device.id.take(10) },
                            subtitle = device.ip.ifBlank { "已受信任" },
                            value = when {
                                device.revoked -> "已下线"
                                isCurrent -> "本机"
                                else -> "在线"
                            },
                            leading = { MochiLucideIcon("smartphone") },
                            onClick = if (!device.revoked) {
                                { pendingRevoke = device }
                            } else null,
                        )
                    }
                }
            }
        }
    }

    MochiDialog(
        visible = showDisableDialog,
        onDismissRequest = { showDisableDialog = false },
        title = "关闭新设备登录验证？",
        message = "关闭前需要验证绑定邮箱 ${maskedEmail.ifBlank { "验证码" }}。",
        actions = persistentListOf(
            MochiDialogAction("取消", MochiDialogActionRole.Cancel),
            MochiDialogAction("确认关闭", MochiDialogActionRole.Destructive) {
                val acc = activeAccount ?: return@MochiDialogAction
                scope.launch {
                    runCatching { api.updateSecurity(acc, store, false, disableEmailCode) }
                        .onSuccess { (enabled, _) ->
                            newDeviceVerifyEnabled = enabled
                            onToast("已关闭新设备登录验证")
                        }
                        .onFailure { e -> onToast("关闭失败：${e.message}") }
                }
            },
        ),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MochiTextField(
                value = disableEmailCode,
                onValueChange = { disableEmailCode = it.filter { ch -> ch.isDigit() }.take(6) },
                placeholder = "6 位邮箱验证码",
                leading = { MochiLucideIcon("mail", size = 18.dp) },
            )
            MochiButton(
                onClick = {
                    val acc = activeAccount ?: return@MochiButton
                    scope.launch {
                        runCatching { api.sendDisableSecurityCode(acc, store) }
                            .onSuccess { onToast("验证码已发送至 $maskedEmail") }
                            .onFailure { e -> onToast("发送失败：${e.message}") }
                    }
                },
            ) {
                Text("发送邮箱验证码")
            }
        }
    }

    MochiDialog(
        visible = pendingRevoke != null,
        onDismissRequest = { pendingRevoke = null },
        title = "吊销该设备？",
        message = "吊销后该设备的刷新令牌立即失效，无法继续进行代理授权。",
        actions = persistentListOf(
            MochiDialogAction("取消", MochiDialogActionRole.Cancel),
            MochiDialogAction("吊销", MochiDialogActionRole.Destructive) {
                val target = pendingRevoke ?: return@MochiDialogAction
                val acc = activeAccount ?: return@MochiDialogAction
                scope.launch {
                    runCatching { api.revokeDevice(acc, store, target.id) }
                        .onSuccess {
                            onToast("设备已吊销")
                            load()
                        }
                        .onFailure { e -> onToast("吊销失败：${e.message}") }
                }
            },
        ),
    )
}

@Composable
private fun HistoryScreen(
    items: List<AuthHistoryItem>,
    navigationIcon: @Composable () -> Unit,
    onClear: () -> Unit,
) {
    val formatter = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }

    MochiLazyCompactTitleScaffold(
        title = "授权记录",
        navigationIcon = navigationIcon,
        actions = {
            if (items.isNotEmpty()) {
                MochiBarIconButton(
                    onClick = onClear,
                    modifier = Modifier.semantics { contentDescription = "清空记录" },
                ) {
                    MochiLucideIcon("trash-2")
                }
            }
        },
    ) {
        if (items.isEmpty()) {
            item(key = "empty") {
                MochiEmptyState(
                    title = "暂无授权记录",
                    message = "当其他应用调用本应用完成代理登录时，记录会显示在这里。",
                    icon = { MochiLucideIcon("history", size = 36.dp) },
                )
            }
        } else {
            item(key = "records") {
                MochiListSection(header = "最近代理授权") {
                    items.forEach { rec ->
                        MochiListRow(
                            title = rec.targetName,
                            subtitle = "${rec.username} (${rec.scope})",
                            value = formatter.format(Date(rec.timestampMs)),
                            leading = { MochiLucideIcon("key-round") },
                        )
                    }
                }
            }
        }
    }
}

private fun routeTitle(route: String): String = when (route) {
    RouteHome -> "风梨社区"
    RouteBoard -> "社区栏目"
    RoutePostDetail -> "帖子详情"
    RouteComposer -> "发布帖子"
    RouteSearch -> "搜索帖子"
    RouteFavorites -> "我的收藏"
    RouteFollows -> "关注与粉丝"
    RouteUserProfile -> "用户主页"
    RouteDrafts -> "我的草稿"
    RouteBrowsingHistory -> "浏览记录"
    RouteAdminReview -> "审核中心"
    RouteCheckIn -> "每日签到"
    RouteLevelGrowth -> "等级成长"
    RoutePointsLedger -> "积分明细"
    RouteSettings -> "设置"
    RouteAccounts -> "账号管理"
    RouteProfile -> "编辑资料"
    RouteSecurity -> "账号安全"
    RouteDevices -> "在线设备"
    RouteHistory -> "授权记录"
    else -> route
}

private data class InstalledAppStatus(
    val installed: Boolean,
    val versionCode: Int,
    val versionName: String,
)

private fun queryInstalledAppStatus(context: Context, packageName: String): InstalledAppStatus {
    if (packageName.isBlank()) return InstalledAppStatus(false, 0, "")
    return runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(packageName, 0)
        }
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            info.versionCode
        }
        InstalledAppStatus(true, code, info.versionName.orEmpty())
    }.getOrElse {
        InstalledAppStatus(false, 0, "")
    }
}

private fun installApkFile(context: Context, apkFile: File, onToast: (String) -> Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
        onToast("请先授予“安装未知应用”权限后重试")
        val settingsIntent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(settingsIntent) }
        return
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
    val installIntent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(installIntent) }
        .onFailure { onToast("无法拉起系统安装器：${it.message}") }
}
