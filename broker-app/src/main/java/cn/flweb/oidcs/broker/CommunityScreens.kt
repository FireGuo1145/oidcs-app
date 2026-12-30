package cn.flweb.oidcs.broker

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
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
    onOpenQrScan: () -> Unit,
    onOpenBoard: (CommunityBoard) -> Unit,
    onOpenPost: (String) -> Unit,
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
                MochiBarGroupItem(
                    onClick = { loadAll(showError = true) },
                    modifier = Modifier.semantics { contentDescription = "刷新" },
                    navId = "community.refresh",
                    contentKey = "refresh",
                ) {
                    MochiLucideIcon("refresh-cw")
                }
            }
        },
    ) {
        if (boards.isNotEmpty()) {
            item(key = "boards_section") {
                MochiListSection(header = "社区栏目") {
                    boards.forEach { board ->
                        val iconUrl = resolveCommunityUrl(serverUrl, board.iconUrl)
                        MochiListRow(
                            title = board.name,
                            subtitle = buildString {
                                if (board.description.isNotBlank()) append(board.description)
                                if (board.categories.isNotEmpty()) {
                                    if (isNotEmpty()) append(" · ")
                                    append(board.categories.joinToString(" / ") { it.name })
                                }
                            },
                            value = "${board.postCount} 帖",
                            chevron = true,
                            leading = {
                                if (iconUrl.isNotBlank()) {
                                    BrokerAvatar(
                                        avatarUrl = iconUrl,
                                        initials = board.name.take(1),
                                        size = 36.dp,
                                        api = api,
                                    )
                                } else {
                                    MochiAvatar(initials = board.name.take(1), size = 36.dp)
                                }
                            },
                            onClick = { onOpenBoard(board) },
                        )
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
                    message = "点击右上角发帖按钮，发布第一篇 Markdown 帖子吧。",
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
                MochiListSection(header = "最新帖子") {
                    posts.forEach { post ->
                        PostRowItem(post = post, onClick = { onOpenPost(post.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun PostRowItem(post: CommunityPost, onClick: () -> Unit) {
    val prefix = if (post.pinned) "[置顶] " else ""
    val adminTag = if (post.authorIsAdmin) " · 管理员" else ""
    MochiListRow(
        title = "$prefix${post.title}",
        subtitle = "${post.boardName} / ${post.categoryName} · ${post.authorUsername} Lv.${post.authorLevel}$adminTag",
        value = "${post.replyCount} 回复",
        chevron = true,
        leading = {
            MochiLucideIcon(if (post.pinned) "pin" else "file-text")
        },
        onClick = onClick,
    )
}

@Composable
fun BoardDetailScreen(
    serverUrl: String,
    board: CommunityBoard,
    activeAccount: BrokerAccount?,
    api: OidcsApiClient,
    navigationIcon: @Composable () -> Unit,
    onOpenPost: (String) -> Unit,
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

                // 分类筛选栏（贴吧吧内分类）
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
                MochiListSection(header = "帖子列表 (${posts.size})") {
                    posts.forEach { post ->
                        PostRowItem(post = post, onClick = { onOpenPost(post.id) })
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

@Composable
fun PostDetailScreen(
    serverUrl: String,
    postId: String,
    activeAccount: BrokerAccount?,
    isAdmin: Boolean,
    store: BrokerStore,
    api: OidcsApiClient,
    navigationIcon: @Composable () -> Unit,
    onRequireLogin: () -> Unit,
    onDeleted: () -> Unit,
    onAccountUpdated: () -> Unit,
    onToast: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var detail by remember { mutableStateOf<CommunityPostDetail?>(null) }
    var loading by remember { mutableStateOf(true) }
    var replyText by remember { mutableStateOf("") }
    var sendingReply by remember { mutableStateOf(false) }
    var pendingExternalUrl by remember { mutableStateOf<String?>(null) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    fun loadDetail() {
        loading = true
        scope.launch {
            runCatching { api.fetchCommunityPostDetail(serverUrl, postId) }
                .onSuccess { detail = it }
                .onFailure { onToast("加载帖子失败：${it.message}") }
            loading = false
        }
    }

    LaunchedEffect(postId) {
        loadDetail()
    }

    val post = detail?.post
    val canDelete = post != null && activeAccount != null && (post.authorUid == activeAccount.user.uid || isAdmin)

    MochiLazyCompactTitleScaffold(
        title = "帖子详情",
        navigationIcon = navigationIcon,
        actions = {
            if (canDelete) {
                MochiBarIconButton(
                    onClick = { showDeleteDialog = true },
                    modifier = Modifier.semantics { contentDescription = "删除帖子" },
                ) {
                    MochiLucideIcon("trash-2")
                }
            }
        },
    ) {
        if (loading && post == null) {
            item(key = "post_loading") {
                MochiEmptyState(
                    title = "正在加载帖子…",
                    message = "请稍候",
                    icon = { MochiLucideIcon("file-text", size = 36.dp) },
                )
            }
        } else if (post != null) {
            item(key = "post_content") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "${post.boardName} / ${post.categoryName}",
                        style = MochiTheme.textStyles.bodySmall,
                        color = MochiTheme.colorScheme.primary,
                    )
                    Text(
                        text = post.title,
                        style = MochiTheme.textStyles.titleLarge,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        BrokerAvatar(
                            avatarUrl = post.authorAvatarUrl,
                            initials = PkceUtils.initialsOf(post.authorUsername),
                            size = 36.dp,
                            api = api,
                        )
                        Column {
                            val badge = if (post.authorIsAdmin) " · 管理员" else ""
                            Text(
                                text = "${post.authorUsername}  Lv.${post.authorLevel}$badge",
                                style = MochiTheme.textStyles.subhead.copy(fontWeight = FontWeight.Medium),
                            )
                            Text(
                                text = post.createdAt.replace("T", " ").take(19),
                                style = MochiTheme.textStyles.bodySmall,
                                color = MochiTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MochiTheme.colorScheme.surface)
                            .padding(14.dp),
                    ) {
                        SafeMarkdownContent(
                            markdown = post.content,
                            onLinkClick = { url -> pendingExternalUrl = url },
                        )
                    }
                }
            }

            item(key = "replies_section") {
                val replies = detail?.replies.orEmpty()
                MochiListSection(header = "全部回复 (${replies.size})") {
                    if (replies.isEmpty()) {
                        MochiListRow(
                            title = "暂无回复",
                            subtitle = "快来发表第一条评论吧",
                        )
                    } else {
                        replies.forEach { rep ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                val badge = if (rep.authorIsAdmin) " · 管理员" else ""
                                Text(
                                    text = "${rep.authorUsername}  Lv.${rep.authorLevel}$badge · ${rep.createdAt.replace("T", " ").take(16)}",
                                    style = MochiTheme.textStyles.bodySmall,
                                    color = MochiTheme.colorScheme.onSurfaceVariant,
                                )
                                SafeMarkdownContent(
                                    markdown = rep.content,
                                    onLinkClick = { url -> pendingExternalUrl = url },
                                )
                            }
                        }
                    }
                }
            }

            item(key = "reply_box") {
                MochiListSection(header = "发表回复（支持 Markdown，不解析 HTML）") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MochiTextField(
                            value = replyText,
                            onValueChange = { replyText = it },
                            placeholder = if (activeAccount == null) "请先登录后再发表回复" else "输入回复内容…",
                            modifier = Modifier.fillMaxWidth(),
                        )
                        MochiButton(
                            onClick = {
                                val acc = activeAccount
                                if (acc == null) {
                                    onRequireLogin()
                                    return@MochiButton
                                }
                                if (replyText.isBlank() || sendingReply) return@MochiButton
                                sendingReply = true
                                scope.launch {
                                    runCatching { api.createCommunityReply(acc, store, postId, replyText) }
                                        .onSuccess { (_, updatedAcc) ->
                                            store.upsertAccount(updatedAcc)
                                            onAccountUpdated()
                                            replyText = ""
                                            onToast("回复成功")
                                            loadDetail()
                                        }
                                        .onFailure { e ->
                                            onToast("回复失败：${e.message}")
                                        }
                                    sendingReply = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (sendingReply) "发送中…" else if (activeAccount == null) "登录后回复" else "发送回复")
                        }
                    }
                }
            }
        }
    }

    // 外链安全风险提示弹窗（确认后才打开无 Cookie 的内置隔离浏览器）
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
fun MarkdownComposerScreen(
    serverUrl: String,
    initialBoardId: String,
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
    var selectedBoardId by remember { mutableStateOf(initialBoardId) }
    var selectedCategoryId by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var previewOnly by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var uploadingImg by remember { mutableStateOf(false) }
    var showExternalImgDialog by remember { mutableStateOf(false) }
    var externalImgUrl by remember { mutableStateOf("") }
    var showLinkDialog by remember { mutableStateOf(false) }
    var linkLabel by remember { mutableStateOf("") }
    var linkUrl by remember { mutableStateOf("") }

    LaunchedEffect(serverUrl, activeAccount?.user?.uid) {
        runCatching { api.fetchCommunityBoards(serverUrl, activeAccount?.accessToken.orEmpty()) }
            .onSuccess { (list, admin) ->
                boards = list
                isAdmin = admin
                val defaultBoard = list.firstOrNull { it.id == selectedBoardId } ?: list.firstOrNull()
                if (defaultBoard != null) {
                    selectedBoardId = defaultBoard.id
                    val firstAllowedCat = defaultBoard.categories.firstOrNull { !it.adminOnlyPost || admin }
                        ?: defaultBoard.categories.firstOrNull()
                    selectedCategoryId = firstAllowedCat?.id.orEmpty()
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
                content = if (content.isBlank()) "![图片]($url)\n" else "$content\n![图片]($url)\n"
                onToast("图片已上传并插入")
            }.onFailure { e ->
                onToast("上传失败：${e.message}")
            }
            uploadingImg = false
        }
    }

    MochiLazyCompactTitleScaffold(
        title = "发布帖子",
        navigationIcon = navigationIcon,
        actions = {
            MochiBarIconButton(
                onClick = { previewOnly = !previewOnly },
                modifier = Modifier.semantics { contentDescription = if (previewOnly) "返回编辑" else "全屏预览" },
            ) {
                MochiLucideIcon(if (previewOnly) "pencil" else "eye")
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
            MochiListSection(header = if (previewOnly) "所见即所得预览" else "Markdown 编辑器（不支持任意 HTML）") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!previewOnly) {
                        MochiTextField(
                            value = title,
                            onValueChange = { title = it },
                            placeholder = "输入帖子标题",
                            modifier = Modifier.fillMaxWidth(),
                        )

                        // Markdown 快捷格式工具栏
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FormatToolChip("标题") { content += "\n## 标题\n" }
                            FormatToolChip("加粗") { content += "**加粗文字**" }
                            FormatToolChip("斜体") { content += "*斜体文字*" }
                            FormatToolChip("引用") { content += "\n> 引用内容\n" }
                            FormatToolChip("代码") { content += "\n```\n代码\n```\n" }
                            FormatToolChip("列表") { content += "\n- 列表项\n" }
                            FormatToolChip("链接") { showLinkDialog = true }
                            FormatToolChip("外站图片") { showExternalImgDialog = true }
                            if (isAdmin) {
                                FormatToolChip(if (uploadingImg) "上传中…" else "上传图片") {
                                    if (!uploadingImg) adminImagePicker.launch("image/*")
                                }
                            }
                        }

                        MochiTextField(
                            value = content,
                            onValueChange = { content = it },
                            placeholder = "支持 Markdown 语法；普通用户请通过「外站图片」插入 https:// 图片链接",
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    // 实时所见即所得渲染预览
                    Text(
                        text = "实时预览",
                        style = MochiTheme.textStyles.bodySmall,
                        color = MochiTheme.colorScheme.onSurfaceVariant,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MochiTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                            .padding(12.dp),
                    ) {
                        if (content.isBlank()) {
                            Text(
                                text = "输入内容后将在此实时呈现排版效果…",
                                style = MochiTheme.textStyles.bodySmall,
                                color = MochiTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            SafeMarkdownContent(
                                markdown = content,
                                onLinkClick = { onToast("预览模式下链接将在发布后支持点击") },
                            )
                        }
                    }

                    MochiButton(
                        onClick = {
                            if (submitting) return@MochiButton
                            if (selectedBoard == null || selectedCategory == null) {
                                onToast("必须选择栏目和分类")
                                return@MochiButton
                            }
                            if ((selectedBoard.adminOnlyPost || selectedCategory.adminOnlyPost) && !isAdmin) {
                                onToast("当前所选栏目或分类仅限管理员发帖")
                                return@MochiButton
                            }
                            if (title.isBlank() || content.isBlank()) {
                                onToast("请填写标题和正文")
                                return@MochiButton
                            }
                            submitting = true
                            scope.launch {
                                runCatching {
                                    api.createCommunityPost(
                                        account = activeAccount,
                                        store = store,
                                        boardId = selectedBoard.id,
                                        categoryId = selectedCategory.id,
                                        title = title,
                                        content = content,
                                    )
                                }.onSuccess { (created, updatedAcc) ->
                                    store.upsertAccount(updatedAcc)
                                    onAccountUpdated()
                                    onToast("发布成功")
                                    onPublished(created.id)
                                }.onFailure { e ->
                                    onToast("发布失败：${e.message}")
                                }
                                submitting = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (submitting) "发布中…" else "发布帖子")
                    }
                }
            }
        }
    }

    // 插入外站图片弹窗
    MochiDialog(
        visible = showExternalImgDialog,
        onDismissRequest = { showExternalImgDialog = false },
        title = "插入外站图片",
        message = "请输入以 https:// 或 http:// 开头的图片直链地址。",
        actions = persistentListOf(
            MochiDialogAction("取消", MochiDialogActionRole.Cancel) { showExternalImgDialog = false },
            MochiDialogAction("插入", MochiDialogActionRole.Default) {
                val u = externalImgUrl.trim()
                if (u.startsWith("http://") || u.startsWith("https://")) {
                    content = if (content.isBlank()) "![图片]($u)\n" else "$content\n![图片]($u)\n"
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

    // 插入外链弹窗
    MochiDialog(
        visible = showLinkDialog,
        onDismissRequest = { showLinkDialog = false },
        title = "插入链接",
        message = "链接将通过无 Cookie 的隔离浏览器打开。",
        actions = persistentListOf(
            MochiDialogAction("取消", MochiDialogActionRole.Cancel) { showLinkDialog = false },
            MochiDialogAction("插入", MochiDialogActionRole.Default) {
                val u = linkUrl.trim()
                if (u.startsWith("http://") || u.startsWith("https://")) {
                    val label = linkLabel.trim().ifBlank { u }
                    content += "[$label]($u)"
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

@Composable
private fun FormatToolChip(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MochiTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(text = label, style = MochiTheme.textStyles.bodySmall)
    }
}

private fun resolveCommunityUrl(serverUrl: String, raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return ""
    if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
    return BrokerStore.normalizeServerUrl(serverUrl) + if (trimmed.startsWith("/")) trimmed else "/$trimmed"
}
