package cn.flweb.oidcs.broker

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiAvatar
import ui.feice.mochi.basic.MochiBarGroup
import ui.feice.mochi.basic.MochiBarGroupItem
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiEmptyState
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.basic.Text
import ui.feice.mochi.effect.glass.MochiGlassSurface
import ui.feice.mochi.effect.glass.mochiBackdropSource
import ui.feice.mochi.effect.glass.rememberMochiBackdrop
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiLazyCompactTitleScaffold
import ui.feice.mochi.theme.MochiTheme

@Composable
fun CommunityHomeTab(
    serverUrl: String,
    activeAccount: BrokerAccount?,
    api: OidcsApiClient,
    onOpenSearch: () -> Unit,
    onOpenQrScan: () -> Unit,
    onOpenBoard: (CommunityBoard) -> Unit,
    onOpenPost: (String) -> Unit,
    onOpenUserProfile: (String) -> Unit = {},
    onOpenComposer: () -> Unit,
    onToast: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var boards by remember { mutableStateOf<List<CommunityBoard>>(emptyList()) }
    var posts by remember { mutableStateOf<List<CommunityPost>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    fun loadAll(showError: Boolean) {
        loading = true
        scope.launch {
            runCatching {
                val (b, _) = api.fetchCommunityBoards(serverUrl, activeAccount?.accessToken.orEmpty())
                val p = api.fetchCommunityPosts(serverUrl)
                b to p
            }.onSuccess { (b, p) ->
                boards = b
                posts = p
            }.onFailure { e ->
                if (showError) onToast("加载社区失败：${e.message}")
            }
            loading = false
        }
    }

    LaunchedEffect(serverUrl, activeAccount?.user?.uid) {
        loadAll(showError = false)
    }

    MochiLazyCompactTitleScaffold(
        title = "风梨社区",
        actions = {
            MochiBarGroup(navId = "community.actions") {
                MochiBarGroupItem(
                    onClick = onOpenSearch,
                    modifier = Modifier.semantics { contentDescription = "搜索" },
                    navId = "community.search",
                    contentKey = "search",
                ) {
                    MochiLucideIcon("search")
                }
                MochiBarGroupItem(
                    onClick = onOpenComposer,
                    modifier = Modifier.semantics { contentDescription = "发帖" },
                    navId = "community.compose",
                    contentKey = "compose",
                ) {
                    MochiLucideIcon("square-pen")
                }
                MochiBarGroupItem(
                    onClick = onOpenQrScan,
                    modifier = Modifier.semantics { contentDescription = "扫一扫" },
                    navId = "community.scan",
                    contentKey = "scan",
                ) {
                    MochiLucideIcon("scan-line")
                }
            }
        },
    ) {
        if (boards.isNotEmpty()) {
            item(key = "boards_strip") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "社区栏目",
                        style = MochiTheme.textStyles.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MochiTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        boards.forEach { board ->
                            val iconUrl = resolveCommunityUrl(serverUrl, board.iconUrl)
                            Column(
                                modifier = Modifier
                                    .width(96.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(MochiTheme.colorScheme.surface)
                                    .clickable { onOpenBoard(board) }
                                    .padding(horizontal = 10.dp, vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (iconUrl.isNotBlank()) {
                                    BrokerAvatar(
                                        avatarUrl = iconUrl,
                                        initials = board.name.take(1),
                                        size = 42.dp,
                                        api = api,
                                    )
                                } else {
                                    MochiAvatar(initials = board.name.take(1), size = 42.dp)
                                }
                                Text(
                                    text = board.name,
                                    style = MochiTheme.textStyles.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${board.postCount} 帖",
                                    style = MochiTheme.textStyles.bodySmall,
                                    color = MochiTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (loading && posts.isEmpty()) {
            item(key = "posts_loading") {
                MochiEmptyState(
                    title = "正在加载帖子…",
                    message = "正在获取风梨社区最新动态",
                    icon = { MochiLucideIcon("message-square", size = 36.dp) },
                )
            }
        } else if (posts.isEmpty()) {
            item(key = "posts_empty") {
                MochiEmptyState(
                    title = "暂无帖子",
                    message = "点击右上角发帖按钮，发布第一篇帖子吧。",
                    icon = { MochiLucideIcon("message-square", size = 36.dp) },
                    action = {
                        MochiButton(onClick = onOpenComposer) {
                            Text("发布第一篇帖子")
                        }
                    },
                )
            }
        } else {
            item(key = "posts_feed") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    posts.forEach { post ->
                        CommunityPostCard(
                            post = post,
                            api = api,
                            onAuthorClick = onOpenUserProfile,
                            onClick = { onOpenPost(post.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CommunityPostCard(
    post: CommunityPost,
    api: OidcsApiClient,
    onAuthorClick: (String) -> Unit = {},
    onClick: () -> Unit,
) {
    val excerpt = remember(post.content) { stripMarkdownExcerpt(post.content) }
    val firstImgUrl = remember(post.content) { extractFirstMarkdownImage(post.content) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MochiTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 作者头栏（点击作者进入用户主页）
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable { if (post.authorUid.isNotBlank()) onAuthorClick(post.authorUid) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BrokerAvatar(
                    avatarUrl = post.authorAvatarUrl,
                    initials = PkceUtils.initialsOf(post.authorUsername.ifBlank { post.authorUid }),
                    size = 30.dp,
                    api = api,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = post.authorUsername.ifBlank { post.authorUid },
                        style = MochiTheme.textStyles.subhead.copy(fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    LevelBadgePill(level = post.authorLevel)
                    if (post.authorIsAdmin) {
                        SmallTagPill("管理", MochiTheme.colorScheme.primary)
                    }
                }
            }
            if (post.pinned) {
                SmallTagPill("置顶", Color(0xFFD97706))
            } else if (post.status == "pending_review") {
                SmallTagPill("审核中", MochiTheme.colorScheme.primary)
            }
            Text(
                text = formatShortDate(post.createdAt),
                style = MochiTheme.textStyles.bodySmall,
                color = MochiTheme.colorScheme.onSurfaceVariant,
            )
        }

        // 帖子标题
        Text(
            text = post.title,
            style = MochiTheme.textStyles.navTitle.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        // 正文摘要
        if (excerpt.isNotBlank()) {
            Text(
                text = excerpt,
                style = MochiTheme.textStyles.subhead,
                color = MochiTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // 首图预览
        if (firstImgUrl != null) {
            SafeMarkdownContent(
                markdown = "![图片]($firstImgUrl)",
                onLinkClick = {},
            )
        }

        // 底部标签 + 互动计数
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (post.boardName.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(MochiTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = if (post.categoryName.isNotBlank()) "# ${post.boardName} · ${post.categoryName}" else "# ${post.boardName}",
                        style = MochiTheme.textStyles.bodySmall,
                        color = MochiTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FeedStatChip("message-circle", post.replyCount)
                FeedStatChip("thumbs-up", post.likeCount)
                if (post.favoriteCount > 0) {
                    FeedStatChip("star", post.favoriteCount)
                }
            }
        }
    }
}

@Composable
private fun FeedStatChip(icon: String, count: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        MochiLucideIcon(icon, size = 14.dp, tint = MochiTheme.colorScheme.onSurfaceVariant)
        Text(
            text = "$count",
            style = MochiTheme.textStyles.bodySmall,
            color = MochiTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private val previewImgRegex = Regex("""!\[[^\]]*\]\((https?://[^\s)]+)\)""")
private val previewLinkRegex = Regex("""\[([^\]]+)\]\(https?://[^\s)]+\)""")

private fun extractFirstMarkdownImage(md: String): String? =
    previewImgRegex.find(md)?.groupValues?.getOrNull(1)

private fun stripMarkdownExcerpt(md: String): String {
    return md
        .replace(previewImgRegex, "")
        .replace(previewLinkRegex, "$1")
        .replace(Regex("""```[\s\S]*?```"""), "[代码]")
        .replace(Regex("""[#>*`~_-]+"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()
        .take(120)
}

@Composable
fun BoardDetailScreen(
    serverUrl: String,
    board: CommunityBoard,
    activeAccount: BrokerAccount?,
    api: OidcsApiClient,
    navigationIcon: @Composable () -> Unit,
    onOpenPost: (String) -> Unit,
    onOpenUserProfile: (String) -> Unit = {},
    onOpenComposerForBoard: (String) -> Unit,
    onToast: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var selectedCategoryId by remember(board.id) { mutableStateOf("") }
    var posts by remember { mutableStateOf<List<CommunityPost>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    fun loadPosts() {
        loading = true
        scope.launch {
            runCatching { api.fetchCommunityPosts(serverUrl, board.id, selectedCategoryId) }
                .onSuccess { posts = it }
                .onFailure { onToast("加载失败：${it.message}") }
            loading = false
        }
    }

    LaunchedEffect(board.id, selectedCategoryId) {
        loadPosts()
    }

    MochiLazyCompactTitleScaffold(
        title = board.name,
        navigationIcon = navigationIcon,
        actions = {
            MochiBarIconButton(
                onClick = { onOpenComposerForBoard(board.id) },
                modifier = Modifier.semantics { contentDescription = "发帖" },
            ) {
                MochiLucideIcon("square-pen")
            }
        },
    ) {
        item(key = "board_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val iconUrl = resolveCommunityUrl(serverUrl, board.iconUrl)
                    if (iconUrl.isNotBlank()) {
                        BrokerAvatar(
                            avatarUrl = iconUrl,
                            initials = board.name.take(1),
                            size = 52.dp,
                            api = api,
                        )
                    } else {
                        MochiAvatar(initials = board.name.take(1), size = 52.dp)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(board.name, style = MochiTheme.textStyles.titleLarge)
                        Text(
                            text = board.description.ifBlank { "欢迎来到 ${board.name}" },
                            style = MochiTheme.textStyles.subhead,
                            color = MochiTheme.colorScheme.onSurfaceVariant,
                        )
                        if (board.adminOnlyPost) {
                            Text(
                                text = "本栏目仅限管理员发帖",
                                style = MochiTheme.textStyles.bodySmall,
                                color = MochiTheme.colorScheme.primary,
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CategoryChip(
                        label = "全部",
                        selected = selectedCategoryId.isEmpty(),
                        onClick = { selectedCategoryId = "" },
                    )
                    board.categories.forEach { cat ->
                        val label = if (cat.adminOnlyPost) "${cat.name} (管理)" else cat.name
                        CategoryChip(
                            label = label,
                            selected = selectedCategoryId == cat.id,
                            onClick = { selectedCategoryId = cat.id },
                        )
                    }
                }
            }
        }

        if (loading && posts.isEmpty()) {
            item(key = "board_loading") {
                MochiEmptyState(
                    title = "正在加载帖子…",
                    message = "正在获取栏目内容",
                    icon = { MochiLucideIcon("message-square", size = 36.dp) },
                )
            }
        } else if (posts.isEmpty()) {
            item(key = "board_empty") {
                MochiEmptyState(
                    title = "本分类暂无帖子",
                    message = if (activeAccount == null) "登录后可参与发帖和讨论" else "点击右上角按钮发表新帖",
                    icon = { MochiLucideIcon("message-square", size = 36.dp) },
                    action = {
                        MochiButton(onClick = { onOpenComposerForBoard(board.id) }) {
                            Text("去发帖")
                        }
                    },
                )
            }
        } else {
            item(key = "board_posts") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    posts.forEach { post ->
                        CommunityPostCard(
                            post = post,
                            api = api,
                            onAuthorClick = onOpenUserProfile,
                            onClick = { onOpenPost(post.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (selected) MochiTheme.colorScheme.primary else MochiTheme.colorScheme.surfaceVariant
    val fg = if (selected) MochiTheme.colorScheme.onPrimary else MochiTheme.colorScheme.onSurface
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = MochiTheme.textStyles.bodySmall.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            color = fg,
        )
    }
}

/**
 * 帖子详情页（参考贴吧现代排版）：
 * - 顶栏：返回 + 栏目胶囊 + 搜索 + 发帖 + 三点菜单（分享/编辑/删除/举报）
 * - 作者行：头像 + 昵称 + Lv.X 胶囊 + 时间 + 右侧关注按钮
 * - 正文 + 分享/评论/点赞三栏操作条
 * - 回复区：全部回复 / 只看楼主 + 正序/倒序 + 楼层回复（含点赞与举报）
 * - 底部常驻栏：评论输入框 + 评论数 + 点赞 + 收藏
 */
@Composable
fun PostDetailScreen(
    serverUrl: String,
    postId: String,
    activeAccount: BrokerAccount?,
    isAdmin: Boolean,
    store: BrokerStore,
    api: OidcsApiClient,
    onBack: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenComposer: () -> Unit,
    onOpenUserProfile: (String) -> Unit = {},
    onEditPost: (CommunityPost) -> Unit,
    onRequireLogin: () -> Unit,
    onDeleted: () -> Unit,
    onAccountUpdated: () -> Unit,
    onToast: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var detail by remember { mutableStateOf<CommunityPostDetail?>(null) }
    var loading by remember { mutableStateOf(true) }
    var onlyAuthor by remember { mutableStateOf(false) }
    var reverseOrder by remember { mutableStateOf(false) }

    var showMoreMenu by remember { mutableStateOf(false) }
    var showReplyDialog by remember { mutableStateOf(false) }
    var replyText by remember { mutableStateOf("") }
    var sendingReply by remember { mutableStateOf(false) }

    var reportTarget by remember { mutableStateOf<Pair<String, String>?>(null) } // type to id
    var reportReason by remember { mutableStateOf("") }

    var pendingExternalUrl by remember { mutableStateOf<String?>(null) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    // 人机验证重试上下文
    var pendingCaptchaAction by remember { mutableStateOf<((String) -> Unit)?>(null) }
    val captchaLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val action = pendingCaptchaAction
        pendingCaptchaAction = null
        if (res.resultCode == Activity.RESULT_OK && action != null) {
            val token = res.data?.getStringExtra(CaptchaWebViewActivity.RESULT_TOKEN).orEmpty()
            if (token.isNotBlank()) action(token)
        }
    }

    fun launchCaptchaFor(captchaUrl: String, retry: (String) -> Unit) {
        pendingCaptchaAction = retry
        val intent = Intent(context, CaptchaWebViewActivity::class.java).apply {
            putExtra(CaptchaWebViewActivity.EXTRA_CAPTCHA_URL, captchaUrl.ifBlank { "${BrokerStore.normalizeServerUrl(serverUrl)}/api/broker/captcha" })
        }
        captchaLauncher.launch(intent)
    }

    fun loadDetail() {
        loading = true
        scope.launch {
            runCatching { api.fetchCommunityPostDetail(serverUrl, postId, activeAccount?.accessToken.orEmpty()) }
                .onSuccess { d ->
                    detail = d
                    store.recordBrowsingHistory(
                        BrowsingHistoryItem(
                            postId = d.post.id,
                            title = d.post.title,
                            boardName = d.post.boardName,
                            categoryName = d.post.categoryName,
                            authorUsername = d.post.authorUsername,
                        ),
                    )
                }
                .onFailure { onToast("加载帖子失败：${it.message}") }
            loading = false
        }
    }

    LaunchedEffect(postId, activeAccount?.user?.uid) {
        loadDetail()
    }

    fun sharePost(p: CommunityPost) {
        val shareUrl = p.shareUrl.ifBlank { "${BrokerStore.normalizeServerUrl(serverUrl)}/s/post/${p.id}" }
        val shareText = "【${p.title}】\n$shareUrl\n（下载风梨社区 APP 参与讨论）"
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("share_url", shareUrl))
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "分享帖子"))
        }.onFailure {
            onToast("已复制分享链接")
        }
    }

    fun submitReply(captchaToken: String = "") {
        val acc = activeAccount
        if (acc == null) {
            showReplyDialog = false
            onRequireLogin()
            return
        }
        if (replyText.isBlank() || sendingReply) return
        sendingReply = true
        scope.launch {
            runCatching { api.createCommunityReply(acc, store, postId, replyText, captchaToken) }
                .onSuccess { (_, updatedAcc) ->
                    store.upsertAccount(updatedAcc)
                    onAccountUpdated()
                    replyText = ""
                    showReplyDialog = false
                    onToast("回复成功")
                    loadDetail()
                }
                .onFailure { e ->
                    if (e is OidcsApiException && e.captchaRequired) {
                        onToast("操作较频繁，请完成人机验证")
                        launchCaptchaFor(e.captchaUrl) { token -> submitReply(token) }
                    } else {
                        onToast(e.message ?: "回复失败")
                    }
                }
            sendingReply = false
        }
    }

    fun submitReport(targetType: String, targetId: String, reason: String, captchaToken: String = "") {
        val acc = activeAccount
        if (acc == null) {
            reportTarget = null
            onRequireLogin()
            return
        }
        scope.launch {
            runCatching { api.createReport(acc, store, targetType, targetId, reason, captchaToken) }
                .onSuccess { updatedAcc ->
                    store.upsertAccount(updatedAcc)
                    onAccountUpdated()
                    reportTarget = null
                    reportReason = ""
                    onToast("举报已提交，感谢反馈")
                }
                .onFailure { e ->
                    if (e is OidcsApiException && e.captchaRequired) {
                        onToast("举报较频繁，请完成人机验证")
                        launchCaptchaFor(e.captchaUrl) { token -> submitReport(targetType, targetId, reason, token) }
                    } else {
                        onToast(e.message ?: "举报失败")
                    }
                }
        }
    }

    val post = detail?.post
    val canManage = post != null && activeAccount != null && (post.authorUid == activeAccount.user.uid || isAdmin)
    val rawReplies = detail?.replies.orEmpty()
    val displayedReplies = remember(rawReplies, onlyAuthor, reverseOrder, post?.authorUid) {
        val filtered = if (onlyAuthor && post != null) rawReplies.filter { it.authorUid == post.authorUid } else rawReplies
        if (reverseOrder) filtered.reversed() else filtered
    }

    val pageBg = MochiTheme.colorScheme.background
    val detailBackdrop = rememberMochiBackdrop(pageBg)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBg),
    ) {
        if (loading && post == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("正在加载帖子…", style = MochiTheme.textStyles.subhead, color = MochiTheme.colorScheme.onSurfaceVariant)
            }
        } else if (post != null) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .mochiBackdropSource(detailBackdrop),
                contentPadding = PaddingValues(top = 96.dp, bottom = 104.dp),
            ) {
                // 主帖区域
                item(key = "main_post") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MochiTheme.colorScheme.surface)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (post.status == "pending_review") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MochiTheme.colorScheme.primary.copy(alpha = 0.12f))
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = "该帖子包含外站图片，正在等待管理员人工审核",
                                    style = MochiTheme.textStyles.bodySmall,
                                    color = MochiTheme.colorScheme.primary,
                                )
                            }
                        }

                        // 作者行 + 关注按钮（点击作者进入用户主页）
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { if (post.authorUid.isNotBlank()) onOpenUserProfile(post.authorUid) },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                BrokerAvatar(
                                    avatarUrl = post.authorAvatarUrl,
                                    initials = PkceUtils.initialsOf(post.authorUsername),
                                    size = 40.dp,
                                    api = api,
                                )
                                Column {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = post.authorUsername,
                                            style = MochiTheme.textStyles.body.copy(fontWeight = FontWeight.SemiBold),
                                        )
                                        LevelBadgePill(level = post.authorLevel)
                                        if (post.authorIsAdmin) {
                                            SmallTagPill("管理", MochiTheme.colorScheme.primary)
                                        }
                                    }
                                    Text(
                                        text = "${formatShortDate(post.createdAt)} · ${post.categoryName}",
                                        style = MochiTheme.textStyles.bodySmall,
                                        color = MochiTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (activeAccount == null || activeAccount.user.uid != post.authorUid) {
                                val following = post.authorFollowing
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(
                                            if (following) MochiTheme.colorScheme.surfaceVariant
                                            else MochiTheme.colorScheme.primary.copy(alpha = 0.12f),
                                        )
                                        .clickable {
                                            val acc = activeAccount
                                            if (acc == null) {
                                                onRequireLogin()
                                                return@clickable
                                            }
                                            scope.launch {
                                                runCatching { api.toggleFollow(acc, store, post.authorUid) }
                                                    .onSuccess { (res, updatedAcc) ->
                                                        store.upsertAccount(updatedAcc)
                                                        onAccountUpdated()
                                                        detail = detail?.copy(post = post.copy(authorFollowing = res.first))
                                                        onToast(if (res.first) "已关注" else "已取消关注")
                                                    }
                                                    .onFailure { onToast(it.message ?: "操作失败") }
                                            }
                                        }
                                        .padding(horizontal = 14.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = if (following) "已关注" else "关注",
                                        style = MochiTheme.textStyles.bodySmall.copy(fontWeight = FontWeight.Medium),
                                        color = if (following) MochiTheme.colorScheme.onSurfaceVariant else MochiTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }

                        // 标题 + 正文
                        Text(
                            text = post.title,
                            style = MochiTheme.textStyles.titleLarge.copy(fontWeight = FontWeight.Bold),
                        )
                        SafeMarkdownContent(
                            markdown = post.content,
                            onLinkClick = { url -> pendingExternalUrl = url },
                        )

                        // 三栏操作行：分享 | 评论 | 点赞
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            horizontalArrangement = Arrangement.SpaceAround,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ActionStatButton(
                                icon = "share",
                                label = "分享",
                                active = false,
                                onClick = { sharePost(post) },
                            )
                            ActionStatButton(
                                icon = "message-circle",
                                label = if (post.replyCount > 0) "${post.replyCount}" else "回复",
                                active = false,
                                onClick = {
                                    if (activeAccount == null) onRequireLogin() else showReplyDialog = true
                                },
                            )
                            ActionStatButton(
                                icon = "thumbs-up",
                                label = if (post.likeCount > 0) "${post.likeCount}" else "赞",
                                active = post.liked,
                                onClick = {
                                    val acc = activeAccount
                                    if (acc == null) {
                                        onRequireLogin()
                                        return@ActionStatButton
                                    }
                                    scope.launch {
                                        runCatching { api.togglePostLike(acc, store, post.id) }
                                            .onSuccess { (res, updatedAcc) ->
                                                store.upsertAccount(updatedAcc)
                                                onAccountUpdated()
                                                detail = detail?.copy(post = post.copy(liked = res.first, likeCount = res.second))
                                            }
                                            .onFailure { onToast(it.message ?: "点赞失败") }
                                    }
                                },
                            )
                        }
                    }
                }

                // 分隔与回复栏头（全部回复 / 只看楼主 + 正序/倒序）
                item(key = "replies_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .background(MochiTheme.colorScheme.surface)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "全部回复",
                            style = MochiTheme.textStyles.body.copy(
                                fontWeight = if (!onlyAuthor) FontWeight.Bold else FontWeight.Normal,
                            ),
                            color = if (!onlyAuthor) MochiTheme.colorScheme.onSurface else MochiTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.clickable { onlyAuthor = false },
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                        Text(
                            text = "只看楼主",
                            style = MochiTheme.textStyles.body.copy(
                                fontWeight = if (onlyAuthor) FontWeight.Bold else FontWeight.Normal,
                            ),
                            color = if (onlyAuthor) MochiTheme.colorScheme.onSurface else MochiTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.clickable { onlyAuthor = true },
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(MochiTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                                .padding(2.dp),
                        ) {
                            SortOptionPill("正序", !reverseOrder) { reverseOrder = false }
                            SortOptionPill("倒序", reverseOrder) { reverseOrder = true }
                        }
                    }
                }

                if (displayedReplies.isEmpty()) {
                    item(key = "replies_empty") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MochiTheme.colorScheme.surface)
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "暂无回复，来抢沙发吧",
                                style = MochiTheme.textStyles.subhead,
                                color = MochiTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    itemsIndexed(displayedReplies, key = { _, r -> r.id }) { idx, rep ->
                        val floorNum = if (reverseOrder) (displayedReplies.size - idx + 1) else (idx + 2)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MochiTheme.colorScheme.surface)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { if (rep.authorUid.isNotBlank()) onOpenUserProfile(rep.authorUid) },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    BrokerAvatar(
                                        avatarUrl = rep.authorAvatarUrl,
                                        initials = PkceUtils.initialsOf(rep.authorUsername),
                                        size = 34.dp,
                                        api = api,
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Text(
                                            text = rep.authorUsername,
                                            style = MochiTheme.textStyles.subhead.copy(fontWeight = FontWeight.Medium),
                                        )
                                        if (rep.authorUid == post.authorUid) {
                                            SmallTagPill("楼主", MochiTheme.colorScheme.primary)
                                        }
                                        LevelBadgePill(level = rep.authorLevel)
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.clickable {
                                        val acc = activeAccount
                                        if (acc == null) {
                                            onRequireLogin()
                                            return@clickable
                                        }
                                        scope.launch {
                                            runCatching { api.toggleReplyLike(acc, store, rep.id) }
                                                .onSuccess { (res, updatedAcc) ->
                                                    store.upsertAccount(updatedAcc)
                                                    onAccountUpdated()
                                                    val updatedList = rawReplies.map {
                                                        if (it.id == rep.id) it.copy(liked = res.first, likeCount = res.second) else it
                                                    }
                                                    detail = detail?.copy(replies = updatedList)
                                                }
                                        }
                                    },
                                ) {
                                    MochiLucideIcon(
                                        "thumbs-up",
                                        size = 16.dp,
                                        tint = if (rep.liked) MochiTheme.colorScheme.primary else MochiTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = if (rep.likeCount > 0) "${rep.likeCount}" else "赞",
                                        style = MochiTheme.textStyles.bodySmall,
                                        color = if (rep.liked) MochiTheme.colorScheme.primary else MochiTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clickable {
                                            if (activeAccount == null) onRequireLogin()
                                            else reportTarget = "reply" to rep.id
                                        }
                                        .padding(start = 6.dp),
                                ) {
                                    MochiLucideIcon("ellipsis-vertical", size = 16.dp, tint = MochiTheme.colorScheme.onSurfaceVariant)
                                }
                            }

                            Column(modifier = Modifier.padding(start = 42.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SafeMarkdownContent(
                                    markdown = rep.content,
                                    onLinkClick = { url -> pendingExternalUrl = url },
                                )
                                Text(
                                    text = "第${floorNum}楼  ${formatShortDate(rep.createdAt)}",
                                    style = MochiTheme.textStyles.bodySmall,
                                    color = MochiTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // 底部浮空液态玻璃互动栏（输入框 + 评论 + 点赞 + 收藏）
            MochiGlassSurface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                backdrop = detailBackdrop,
                cornerRadius = 26.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(MochiTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .clickable {
                                if (activeAccount == null) onRequireLogin() else showReplyDialog = true
                            }
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                    ) {
                        Text(
                            text = if (activeAccount == null) "登录后发表回复…" else "说点什么…",
                            style = MochiTheme.textStyles.subhead,
                            color = MochiTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    BottomIconStat(
                        icon = "message-circle",
                        count = post.replyCount,
                        active = false,
                        onClick = { if (activeAccount == null) onRequireLogin() else showReplyDialog = true },
                    )
                    BottomIconStat(
                        icon = "thumbs-up",
                        count = post.likeCount,
                        active = post.liked,
                        onClick = {
                            val acc = activeAccount
                            if (acc == null) {
                                onRequireLogin()
                                return@BottomIconStat
                            }
                            scope.launch {
                                runCatching { api.togglePostLike(acc, store, post.id) }
                                    .onSuccess { (res, updatedAcc) ->
                                        store.upsertAccount(updatedAcc)
                                        onAccountUpdated()
                                        detail = detail?.copy(post = post.copy(liked = res.first, likeCount = res.second))
                                    }
                            }
                        },
                    )
                    BottomIconStat(
                        icon = "star",
                        count = post.favoriteCount,
                        active = post.favorited,
                        onClick = {
                            val acc = activeAccount
                            if (acc == null) {
                                onRequireLogin()
                                return@BottomIconStat
                            }
                            scope.launch {
                                runCatching { api.togglePostFavorite(acc, store, post.id) }
                                    .onSuccess { (res, updatedAcc) ->
                                        store.upsertAccount(updatedAcc)
                                        onAccountUpdated()
                                        detail = detail?.copy(post = post.copy(favorited = res.first, favoriteCount = res.second))
                                        onToast(if (res.first) "已收藏" else "已取消收藏")
                                    }
                            }
                        },
                    )
                }
            }
        }

        // 顶部浮空液态玻璃栏（返回 + 栏目胶囊 + 搜索/发帖/三点菜单）
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MochiGlassSurface(
                backdrop = detailBackdrop,
                cornerRadius = null,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clickable(onClick = onBack)
                            .padding(8.dp),
                    ) {
                        MochiLucideIcon("chevron-left", size = 20.dp)
                    }
                    if (post != null) {
                        Text(
                            text = "${post.boardName} ›",
                            style = MochiTheme.textStyles.bodySmall.copy(fontWeight = FontWeight.Medium),
                            modifier = Modifier.padding(end = 10.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            MochiGlassSurface(
                backdrop = detailBackdrop,
                cornerRadius = null,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .semantics { contentDescription = "搜索" }
                            .clickable(onClick = onOpenSearch)
                            .padding(8.dp),
                    ) {
                        MochiLucideIcon("search", size = 19.dp)
                    }
                    Box(
                        modifier = Modifier
                            .semantics { contentDescription = "发帖" }
                            .clickable(onClick = onOpenComposer)
                            .padding(8.dp),
                    ) {
                        MochiLucideIcon("square-pen", size = 19.dp)
                    }
                    Box(
                        modifier = Modifier
                            .semantics { contentDescription = "更多操作" }
                            .clickable { showMoreMenu = true }
                            .padding(8.dp),
                    ) {
                        MochiLucideIcon("ellipsis", size = 19.dp)
                    }
                }
            }
        }
    }

    // 右上角三点弹出菜单（分享、编辑、删除、举报）
    MochiDialog(
        visible = showMoreMenu && post != null,
        onDismissRequest = { showMoreMenu = false },
        title = "更多操作",
        message = "",
        actions = buildList {
            if (post != null) {
                add(
                    MochiDialogAction("分享", MochiDialogActionRole.Default) {
                        showMoreMenu = false
                        sharePost(post)
                    },
                )
                if (canManage) {
                    add(
                        MochiDialogAction("编辑", MochiDialogActionRole.Default) {
                            showMoreMenu = false
                            onEditPost(post)
                        },
                    )
                    add(
                        MochiDialogAction("删除", MochiDialogActionRole.Destructive) {
                            showMoreMenu = false
                            showDeleteDialog = true
                        },
                    )
                }
                add(
                    MochiDialogAction("举报", MochiDialogActionRole.Default) {
                        showMoreMenu = false
                        if (activeAccount == null) onRequireLogin()
                        else reportTarget = "post" to post.id
                    },
                )
            }
            add(MochiDialogAction("取消", MochiDialogActionRole.Cancel) { showMoreMenu = false })
        }.toPersistentList(),
    )

    // 发表回复弹窗
    MochiDialog(
        visible = showReplyDialog,
        onDismissRequest = { if (!sendingReply) showReplyDialog = false },
        title = "发表回复",
        message = "",
        actions = persistentListOf(
            MochiDialogAction("取消", MochiDialogActionRole.Cancel) { showReplyDialog = false },
            MochiDialogAction(if (sendingReply) "发送中…" else "发送", MochiDialogActionRole.Default) {
                submitReply()
            },
        ),
    ) {
        MochiTextField(
            value = replyText,
            onValueChange = { replyText = it },
            placeholder = "输入回复内容…",
            modifier = Modifier.fillMaxWidth(),
        )
    }

    // 举报弹窗
    MochiDialog(
        visible = reportTarget != null,
        onDismissRequest = { reportTarget = null },
        title = "举报内容",
        message = "请填写举报原因，管理员将尽快处理。",
        actions = persistentListOf(
            MochiDialogAction("取消", MochiDialogActionRole.Cancel) { reportTarget = null },
            MochiDialogAction("提交举报", MochiDialogActionRole.Destructive) {
                val t = reportTarget ?: return@MochiDialogAction
                if (reportReason.isBlank()) {
                    onToast("请填写举报原因")
                } else {
                    submitReport(t.first, t.second, reportReason)
                }
            },
        ),
    ) {
        MochiTextField(
            value = reportReason,
            onValueChange = { reportReason = it },
            placeholder = "例如：涉政 / 违规 / 广告 / 人身攻击",
            modifier = Modifier.fillMaxWidth(),
        )
    }

    // 外链安全风险提示弹窗
    MochiDialog(
        visible = pendingExternalUrl != null,
        onDismissRequest = { pendingExternalUrl = null },
        title = "即将访问外部链接",
        message = "您即将打开外部网页，请注意辨别风险、保护账号与财产安全。内置浏览器已隔离，不会携带您的任何登录 Cookie。\n\n目标地址：\n${pendingExternalUrl.orEmpty()}",
        actions = persistentListOf(
            MochiDialogAction("取消", MochiDialogActionRole.Cancel) { pendingExternalUrl = null },
            MochiDialogAction("继续访问", MochiDialogActionRole.Default) {
                val url = pendingExternalUrl ?: return@MochiDialogAction
                pendingExternalUrl = null
                ExternalLinkWebViewActivity.launch(context, url)
            },
        ),
    )

    // 删除确认弹窗
    MochiDialog(
        visible = showDeleteDialog,
        onDismissRequest = { showDeleteDialog = false },
        title = "删除这篇帖子？",
        message = "删除后帖子及所有回复将无法恢复。",
        actions = persistentListOf(
            MochiDialogAction("取消", MochiDialogActionRole.Cancel) { showDeleteDialog = false },
            MochiDialogAction("确认删除", MochiDialogActionRole.Destructive) {
                val acc = activeAccount ?: return@MochiDialogAction
                scope.launch {
                    runCatching { api.deleteCommunityPost(acc, store, postId) }
                        .onSuccess { updatedAcc ->
                            store.upsertAccount(updatedAcc)
                            onAccountUpdated()
                            onToast("帖子已删除")
                            onDeleted()
                        }
                        .onFailure { onToast("删除失败：${it.message}") }
                }
            },
        ),
    )
}

@Composable
private fun LevelBadgePill(level: Int) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF2563EB).copy(alpha = 0.14f))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    ) {
        Text(
            text = "Lv.$level",
            style = MochiTheme.textStyles.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = Color(0xFF2563EB),
        )
    }
}

@Composable
private fun SmallTagPill(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    ) {
        Text(text = text, style = MochiTheme.textStyles.bodySmall, color = color)
    }
}

@Composable
private fun ActionStatButton(icon: String, label: String, active: Boolean, onClick: () -> Unit) {
    val tint = if (active) MochiTheme.colorScheme.primary else MochiTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        MochiLucideIcon(icon, size = 18.dp, tint = tint)
        Text(text = label, style = MochiTheme.textStyles.subhead, color = tint)
    }
}

@Composable
private fun SortOptionPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) MochiTheme.colorScheme.surface else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MochiTheme.textStyles.bodySmall.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            color = if (selected) MochiTheme.colorScheme.onSurface else MochiTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BottomIconStat(icon: String, count: Int, active: Boolean, onClick: () -> Unit) {
    val tint = if (active) MochiTheme.colorScheme.primary else MochiTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MochiLucideIcon(icon, size = 20.dp, tint = tint)
        if (count > 0) {
            Text(text = "$count", style = MochiTheme.textStyles.bodySmall, color = tint)
        }
    }
}

private fun formatShortDate(raw: String): String {
    if (raw.length >= 10) return raw.substring(5, 10)
    return raw
}

@Composable
fun MarkdownComposerScreen(
    serverUrl: String,
    initialBoardId: String,
    editingPost: CommunityPost? = null,
    editingDraft: DraftPost? = null,
    activeAccount: BrokerAccount?,
    store: BrokerStore,
    api: OidcsApiClient,
    navigationIcon: @Composable () -> Unit,
    onRequireLogin: () -> Unit,
    onPublished: (String) -> Unit,
    onAccountUpdated: () -> Unit,
    onToast: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var boards by remember { mutableStateOf<List<CommunityBoard>>(emptyList()) }
    var isAdmin by remember { mutableStateOf(false) }
    var selectedBoardId by remember {
        mutableStateOf(editingPost?.boardId ?: editingDraft?.boardId ?: initialBoardId)
    }
    var selectedCategoryId by remember {
        mutableStateOf(editingPost?.categoryId ?: editingDraft?.categoryId ?: "")
    }
    var title by remember {
        mutableStateOf(editingPost?.title ?: editingDraft?.title ?: "")
    }
    val editorState = remember {
        WysiwygEditorState().apply {
            val initialMd = editingPost?.content ?: editingDraft?.content ?: ""
            if (initialMd.isNotBlank()) loadFromMarkdown(initialMd)
        }
    }
    var submitting by remember { mutableStateOf(false) }
    var uploadingImg by remember { mutableStateOf(false) }
    var showExternalImgDialog by remember { mutableStateOf(false) }
    var externalImgUrl by remember { mutableStateOf("") }
    var showLinkDialog by remember { mutableStateOf(false) }
    var linkLabel by remember { mutableStateOf("") }
    var linkUrl by remember { mutableStateOf("") }
    var moderationRejectDialog by remember { mutableStateOf<String?>(null) }

    var pendingCaptchaRetry by remember { mutableStateOf<((String) -> Unit)?>(null) }
    val captchaLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val retry = pendingCaptchaRetry
        pendingCaptchaRetry = null
        if (res.resultCode == Activity.RESULT_OK && retry != null) {
            val token = res.data?.getStringExtra(CaptchaWebViewActivity.RESULT_TOKEN).orEmpty()
            if (token.isNotBlank()) retry(token)
        }
    }

    LaunchedEffect(serverUrl, activeAccount?.user?.uid) {
        runCatching { api.fetchCommunityBoards(serverUrl, activeAccount?.accessToken.orEmpty()) }
            .onSuccess { (list, admin) ->
                boards = list
                isAdmin = admin
                val defaultBoard = list.firstOrNull { it.id == selectedBoardId } ?: list.firstOrNull()
                if (defaultBoard != null) {
                    selectedBoardId = defaultBoard.id
                    if (selectedCategoryId.isBlank() || defaultBoard.categories.none { it.id == selectedCategoryId }) {
                        val firstAllowedCat = defaultBoard.categories.firstOrNull { !it.adminOnlyPost || admin }
                            ?: defaultBoard.categories.firstOrNull()
                        selectedCategoryId = firstAllowedCat?.id.orEmpty()
                    }
                }
            }
    }

    val selectedBoard = boards.firstOrNull { it.id == selectedBoardId }
    val selectedCategory = selectedBoard?.categories?.firstOrNull { it.id == selectedCategoryId }

    val adminImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val acc = activeAccount ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        uploadingImg = true
        scope.launch {
            runCatching {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("无法读取图片")
                val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                api.uploadCommunityImage(acc, store, bytes, mime, "upload.jpg")
            }.onSuccess { (url, updatedAcc) ->
                store.upsertAccount(updatedAcc)
                onAccountUpdated()
                editorState.insertImage(url, "图片")
                onToast("图片已上传并插入")
            }.onFailure { e ->
                onToast("上传失败：${e.message}")
            }
            uploadingImg = false
        }
    }

    fun saveManualDraft() {
        val md = editorState.toMarkdown()
        if (title.isBlank() && md.isBlank()) {
            onToast("内容为空，无需保存草稿")
            return
        }
        val ok = store.saveDraft(
            DraftPost(
                id = editingDraft?.id.orEmpty(),
                boardId = selectedBoardId,
                categoryId = selectedCategoryId,
                title = title,
                content = md,
                rejectReason = editingDraft?.rejectReason.orEmpty(),
            ),
            forceEvictOldest = false,
        )
        if (ok) {
            onToast("已保存至草稿箱")
        } else {
            onToast("草稿箱已满（最多 ${BrokerStore.MAX_DRAFTS} 个），请先清理旧草稿")
        }
    }

    fun submitPost(captchaToken: String = "") {
        val acc = activeAccount ?: return
        if (submitting) return
        if (selectedBoard == null || selectedCategory == null) {
            onToast("必须选择栏目和分类")
            return
        }
        if ((selectedBoard.adminOnlyPost || selectedCategory.adminOnlyPost) && !isAdmin) {
            onToast("当前所选栏目或分类仅限管理员发帖")
            return
        }
        val markdownBody = editorState.toMarkdown()
        if (title.isBlank() || markdownBody.isBlank()) {
            onToast("请填写标题和正文")
            return
        }
        submitting = true
        scope.launch {
            runCatching {
                if (editingPost != null) {
                    api.updateCommunityPost(
                        account = acc,
                        store = store,
                        postId = editingPost.id,
                        boardId = selectedBoard.id,
                        categoryId = selectedCategory.id,
                        title = title,
                        content = markdownBody,
                        recaptchaToken = captchaToken,
                    )
                } else {
                    api.createCommunityPost(
                        account = acc,
                        store = store,
                        boardId = selectedBoard.id,
                        categoryId = selectedCategory.id,
                        title = title,
                        content = markdownBody,
                        recaptchaToken = captchaToken,
                    )
                }
            }.onSuccess { (res, updatedAcc) ->
                store.upsertAccount(updatedAcc)
                onAccountUpdated()
                if (editingDraft != null) {
                    store.deleteDraft(editingDraft.id)
                }
                if (res.pendingReview) {
                    onToast("帖子含外站图片，已提交管理员人工审核")
                } else {
                    onToast(if (editingPost != null) "修改已保存" else "发布成功")
                }
                onPublished(res.post.id)
            }.onFailure { e ->
                if (e is OidcsApiException && e.captchaRequired) {
                    onToast("发帖较频繁，请完成人机验证")
                    pendingCaptchaRetry = { tok -> submitPost(tok) }
                    val intent = Intent(context, CaptchaWebViewActivity::class.java).apply {
                        putExtra(CaptchaWebViewActivity.EXTRA_CAPTCHA_URL, e.captchaUrl.ifBlank { "${BrokerStore.normalizeServerUrl(serverUrl)}/api/broker/captcha" })
                    }
                    captchaLauncher.launch(intent)
                } else if (e is OidcsApiException && e.errorCode == "CONTENT_MODERATION_REJECTED") {
                    // 审核失败自动存入草稿，允许用户修改后重发
                    store.saveDraft(
                        DraftPost(
                            id = editingDraft?.id.orEmpty(),
                            boardId = selectedBoardId,
                            categoryId = selectedCategoryId,
                            title = title,
                            content = markdownBody,
                            rejectReason = e.message.orEmpty(),
                        ),
                        forceEvictOldest = true,
                    )
                    moderationRejectDialog = e.message ?: "内容未通过审核"
                } else {
                    onToast("发布失败：${e.message}")
                }
            }
            submitting = false
        }
    }

    MochiLazyCompactTitleScaffold(
        title = if (editingPost != null) "编辑帖子" else "发布帖子",
        navigationIcon = navigationIcon,
        actions = {
            if (activeAccount != null && editingPost == null) {
                MochiBarIconButton(
                    onClick = { saveManualDraft() },
                    modifier = Modifier.semantics { contentDescription = "保存草稿" },
                ) {
                    MochiLucideIcon("save")
                }
            }
        },
    ) {
        if (activeAccount == null) {
            item(key = "composer_need_login") {
                MochiEmptyState(
                    title = "发帖需要先登录账号",
                    message = "请先登录风梨社区账号再发表帖子。",
                    icon = { MochiLucideIcon("log-in", size = 36.dp) },
                    action = {
                        MochiButton(onClick = onRequireLogin) { Text("立即登录") }
                    },
                )
            }
            return@MochiLazyCompactTitleScaffold
        }

        item(key = "composer_board_cat") {
            MochiListSection(header = "选择栏目与分类（必选）") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("栏目", style = MochiTheme.textStyles.bodySmall, color = MochiTheme.colorScheme.onSurfaceVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        boards.forEach { b ->
                            val locked = b.adminOnlyPost && !isAdmin
                            CategoryChip(
                                label = if (locked) "${b.name} (仅管理)" else b.name,
                                selected = b.id == selectedBoardId,
                                onClick = {
                                    if (locked) {
                                        onToast("该栏目仅限管理员发帖")
                                    } else {
                                        selectedBoardId = b.id
                                        val firstCat = b.categories.firstOrNull { !it.adminOnlyPost || isAdmin }
                                        selectedCategoryId = firstCat?.id.orEmpty()
                                    }
                                },
                            )
                        }
                    }

                    Text("分类", style = MochiTheme.textStyles.bodySmall, color = MochiTheme.colorScheme.onSurfaceVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        selectedBoard?.categories.orEmpty().forEach { c ->
                            val locked = c.adminOnlyPost && !isAdmin
                            CategoryChip(
                                label = if (locked) "${c.name} (仅管理)" else c.name,
                                selected = c.id == selectedCategoryId,
                                onClick = {
                                    if (locked) {
                                        onToast("该分类仅限管理员发帖")
                                    } else {
                                        selectedCategoryId = c.id
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        item(key = "composer_editor") {
            MochiListSection(header = "正文内容") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MochiTextField(
                        value = title,
                        onValueChange = { title = it },
                        placeholder = "输入帖子标题",
                        modifier = Modifier.fillMaxWidth(),
                    )

                    WysiwygMarkdownEditor(
                        state = editorState,
                        isAdmin = isAdmin,
                        uploadingImg = uploadingImg,
                        onInsertExternalImage = { showExternalImgDialog = true },
                        onUploadAdminImage = {
                            if (!uploadingImg) adminImagePicker.launch("image/*")
                        },
                        onInsertLink = { showLinkDialog = true },
                    )

                    MochiButton(
                        onClick = { submitPost() },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (submitting) "审核与发布中…" else if (editingPost != null) "保存修改" else "发布帖子")
                    }
                }
            }
        }
    }

    MochiDialog(
        visible = moderationRejectDialog != null,
        onDismissRequest = { moderationRejectDialog = null },
        title = "内容审核未通过",
        message = "${moderationRejectDialog.orEmpty()}\n\n已为您自动保存至草稿箱，修改后可重新发布。",
        actions = persistentListOf(
            MochiDialogAction("修改内容", MochiDialogActionRole.Default) { moderationRejectDialog = null },
        ),
    )

    MochiDialog(
        visible = showExternalImgDialog,
        onDismissRequest = { showExternalImgDialog = false },
        title = "插入外站图片",
        message = "请输入图片链接地址（含外站图片的帖子将进入人工审核）。",
        actions = persistentListOf(
            MochiDialogAction("取消", MochiDialogActionRole.Cancel) { showExternalImgDialog = false },
            MochiDialogAction("插入", MochiDialogActionRole.Default) {
                val u = externalImgUrl.trim()
                if (u.startsWith("http://") || u.startsWith("https://")) {
                    editorState.insertImage(u, "图片")
                    externalImgUrl = ""
                    showExternalImgDialog = false
                } else {
                    onToast("请输入合法的 http:// 或 https:// 图片地址")
                }
            },
        ),
    ) {
        MochiTextField(
            value = externalImgUrl,
            onValueChange = { externalImgUrl = it },
            placeholder = "https://example.com/photo.jpg",
            modifier = Modifier.fillMaxWidth(),
        )
    }

    MochiDialog(
        visible = showLinkDialog,
        onDismissRequest = { showLinkDialog = false },
        title = "插入链接",
        message = "输入链接显示文字与网址。",
        actions = persistentListOf(
            MochiDialogAction("取消", MochiDialogActionRole.Cancel) { showLinkDialog = false },
            MochiDialogAction("插入", MochiDialogActionRole.Default) {
                val u = linkUrl.trim()
                if (u.startsWith("http://") || u.startsWith("https://")) {
                    editorState.insertLink(linkLabel.trim(), u)
                    linkLabel = ""
                    linkUrl = ""
                    showLinkDialog = false
                } else {
                    onToast("请输入合法的 http:// 或 https:// 链接")
                }
            },
        ),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MochiTextField(
                value = linkLabel,
                onValueChange = { linkLabel = it },
                placeholder = "链接文字（可选）",
                modifier = Modifier.fillMaxWidth(),
            )
            MochiTextField(
                value = linkUrl,
                onValueChange = { linkUrl = it },
                placeholder = "https://example.com",
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun resolveCommunityUrl(serverUrl: String, raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return ""
    if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
    return BrokerStore.normalizeServerUrl(serverUrl) + if (trimmed.startsWith("/")) trimmed else "/$trimmed"
}
