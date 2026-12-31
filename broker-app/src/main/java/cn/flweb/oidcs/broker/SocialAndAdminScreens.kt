package cn.flweb.oidcs.broker

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiEmptyState
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiLazyCompactTitleScaffold
import ui.feice.mochi.theme.MochiTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CommunitySearchScreen(
    serverUrl: String,
    api: OidcsApiClient,
    navigationIcon: @Composable () -> Unit,
    onOpenPost: (String) -> Unit,
    onOpenUserProfile: (String) -> Unit = {},
    onToast: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<CommunityPost>>(emptyList()) }
    var searched by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }

    fun doSearch() {
        val q = query.trim()
        if (q.isEmpty()) return
        loading = true
        searched = true
        scope.launch {
            runCatching { api.fetchCommunityPosts(serverUrl = serverUrl, query = q) }
                .onSuccess { results = it }
                .onFailure { onToast("搜索失败：${it.message}") }
            loading = false
        }
    }

    MochiLazyCompactTitleScaffold(
        title = "搜索帖子",
        navigationIcon = navigationIcon,
    ) {
        item(key = "search_bar") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MochiTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "输入关键词搜索标题或正文…",
                    modifier = Modifier.fillMaxWidth(),
                )
                MochiButton(
                    onClick = { doSearch() },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (loading) "搜索中…" else "搜索")
                }
            }
        }

        if (searched && !loading && results.isEmpty()) {
            item(key = "search_empty") {
                MochiEmptyState(
                    title = "未找到相关帖子",
                    message = "换个关键词试试看",
                    icon = { MochiLucideIcon("search", size = 36.dp) },
                )
            }
        } else if (results.isNotEmpty()) {
            item(key = "search_results") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    results.forEach { post ->
                        CommunityPostCard(
                            post = post,
                            api = api,
                            onClick = { onOpenPost(post.id) },
                            onAuthorClick = onOpenUserProfile,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FavoritesScreen(
    activeAccount: BrokerAccount?,
    store: BrokerStore,
    api: OidcsApiClient,
    navigationIcon: @Composable () -> Unit,
    onRequireLogin: () -> Unit,
    onOpenPost: (String) -> Unit,
    onOpenUserProfile: (String) -> Unit = {},
    onAccountUpdated: () -> Unit,
    onToast: (String) -> Unit,
) {
    var posts by remember { mutableStateOf<List<CommunityPost>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(activeAccount?.user?.uid) {
        val acc = activeAccount ?: run {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        runCatching { api.fetchFavorites(acc, store) }
            .onSuccess { (list, updatedAcc) ->
                store.upsertAccount(updatedAcc)
                onAccountUpdated()
                posts = list
            }
            .onFailure { onToast("加载收藏失败：${it.message}") }
        loading = false
    }

    MochiLazyCompactTitleScaffold(
        title = "我的收藏",
        navigationIcon = navigationIcon,
    ) {
        if (activeAccount == null) {
            item(key = "fav_login") {
                MochiEmptyState(
                    title = "登录后查看收藏",
                    message = "登录风梨社区后可查看已收藏的帖子",
                    icon = { MochiLucideIcon("star", size = 36.dp) },
                    action = { MochiButton(onClick = onRequireLogin) { Text("立即登录") } },
                )
            }
        } else if (!loading && posts.isEmpty()) {
            item(key = "fav_empty") {
                MochiEmptyState(
                    title = "暂无收藏",
                    message = "在帖子详情底部点击星标即可收藏帖子",
                    icon = { MochiLucideIcon("star", size = 36.dp) },
                )
            }
        } else {
            item(key = "fav_list") {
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
                            onClick = { onOpenPost(post.id) },
                            onAuthorClick = onOpenUserProfile,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun UserProfileScreen(
    serverUrl: String,
    targetUid: String,
    activeAccount: BrokerAccount?,
    store: BrokerStore,
    api: OidcsApiClient,
    navigationIcon: @Composable () -> Unit,
    onRequireLogin: () -> Unit,
    onOpenPost: (String) -> Unit,
    onOpenUserFollows: (String, Int) -> Unit,
    onAccountUpdated: () -> Unit,
    onToast: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var profile by remember(targetUid) { mutableStateOf<CommunityUserProfile?>(null) }
    var posts by remember(targetUid) { mutableStateOf<List<CommunityPost>>(emptyList()) }
    var loading by remember(targetUid) { mutableStateOf(true) }

    LaunchedEffect(targetUid, activeAccount?.user?.uid) {
        loading = true
        runCatching {
            val prof = api.fetchUserProfile(serverUrl, targetUid, activeAccount?.accessToken.orEmpty())
            val list = api.fetchCommunityPosts(serverUrl = serverUrl, authorUid = targetUid, accessToken = activeAccount?.accessToken.orEmpty())
            prof to list
        }.onSuccess { (prof, list) ->
            profile = prof
            posts = list
        }.onFailure { onToast("加载用户主页失败：${it.message}") }
        loading = false
    }

    val p = profile
    MochiLazyCompactTitleScaffold(
        title = p?.username?.ifBlank { p.uid } ?: "用户主页",
        navigationIcon = navigationIcon,
    ) {
        if (loading && p == null) {
            item(key = "up_loading") {
                MochiEmptyState(
                    title = "正在加载主页…",
                    message = "",
                    icon = { MochiLucideIcon("user", size = 36.dp) },
                )
            }
            return@MochiLazyCompactTitleScaffold
        }

        if (p != null) {
            item(key = "up_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(MochiTheme.colorScheme.surface)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        BrokerAvatar(
                            avatarUrl = p.avatarUrl,
                            initials = PkceUtils.initialsOf(p.username.ifBlank { p.uid }),
                            size = 62.dp,
                            api = api,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = p.username.ifBlank { p.uid },
                                    style = MochiTheme.textStyles.titleLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFF2563EB).copy(alpha = 0.14f))
                                        .padding(horizontal = 6.dp, vertical = 1.dp),
                                ) {
                                    Text(
                                        text = "Lv.${p.level}",
                                        style = MochiTheme.textStyles.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = Color(0xFF2563EB),
                                    )
                                }
                            }
                            Text(
                                text = p.signature.ifBlank { "这个人很懒，还没有写签名" },
                                style = MochiTheme.textStyles.bodySmall,
                                color = MochiTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!p.isSelf) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        if (p.isFollowing) MochiTheme.colorScheme.surfaceVariant
                                        else MochiTheme.colorScheme.primary,
                                    )
                                    .clickable {
                                        val acc = activeAccount
                                        if (acc == null) {
                                            onRequireLogin()
                                            return@clickable
                                        }
                                        scope.launch {
                                            runCatching { api.toggleFollow(acc, store, p.uid) }
                                                .onSuccess { (res, updatedAcc) ->
                                                    store.upsertAccount(updatedAcc)
                                                    onAccountUpdated()
                                                    profile = p.copy(isFollowing = res.first, followerCount = res.second)
                                                    onToast(if (res.first) "已关注" else "已取消关注")
                                                }
                                                .onFailure { onToast("操作失败：${it.message}") }
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = if (p.isFollowing) "已关注" else "关注",
                                    style = MochiTheme.textStyles.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (p.isFollowing) MochiTheme.colorScheme.onSurfaceVariant else MochiTheme.colorScheme.onPrimary,
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        UserStatTile("${p.followingCount}", "关注") { onOpenUserFollows(p.uid, 1) }
                        UserStatTile("${p.followerCount}", "粉丝") { onOpenUserFollows(p.uid, 0) }
                        UserStatTile("${p.postCount}", "帖子") {}
                    }
                }
            }

            item(key = "up_posts_title") {
                Text(
                    text = "TA 的帖子 (${posts.size})",
                    style = MochiTheme.textStyles.navTitle.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            if (posts.isEmpty()) {
                item(key = "up_posts_empty") {
                    MochiEmptyState(
                        title = "暂无公开发布的帖子",
                        message = "",
                        icon = { MochiLucideIcon("file-text", size = 32.dp) },
                    )
                }
            } else {
                item(key = "up_posts_list") {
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
private fun UserStatTile(value: String, label: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = value, style = MochiTheme.textStyles.navTitle.copy(fontWeight = FontWeight.Bold))
        Text(text = label, style = MochiTheme.textStyles.bodySmall, color = MochiTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun FollowListScreen(
    targetUid: String = "me",
    initialTab: Int, // 0 = 粉丝, 1 = 关注
    activeAccount: BrokerAccount?,
    store: BrokerStore,
    api: OidcsApiClient,
    navigationIcon: @Composable () -> Unit,
    onRequireLogin: () -> Unit,
    onOpenUserProfile: (String) -> Unit,
    onAccountUpdated: () -> Unit,
    onToast: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var tab by remember(targetUid, initialTab) { mutableIntStateOf(initialTab) }
    var users by remember { mutableStateOf<List<CommunityFollowUser>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    fun load() {
        val acc = activeAccount ?: run {
            loading = false
            return
        }
        loading = true
        scope.launch {
            runCatching {
                if (tab == 0) api.fetchFollowers(acc, store, targetUid) else api.fetchFollowing(acc, store, targetUid)
            }.onSuccess { (list, updatedAcc) ->
                store.upsertAccount(updatedAcc)
                onAccountUpdated()
                users = list
            }.onFailure { onToast("加载失败：${it.message}") }
            loading = false
        }
    }

    LaunchedEffect(activeAccount?.user?.uid, targetUid, tab) {
        load()
    }

    MochiLazyCompactTitleScaffold(
        title = if (tab == 0) "粉丝列表" else "关注列表",
        navigationIcon = navigationIcon,
    ) {
        if (activeAccount == null) {
            item(key = "follow_login") {
                MochiEmptyState(
                    title = "登录后查看关注与粉丝",
                    message = "登录账号后可管理关注列表与查看粉丝",
                    icon = { MochiLucideIcon("users", size = 36.dp) },
                    action = { MochiButton(onClick = onRequireLogin) { Text("立即登录") } },
                )
            }
            return@MochiLazyCompactTitleScaffold
        }

        item(key = "follow_tabs") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SmallSwitchPill("粉丝", tab == 0) { tab = 0 }
                SmallSwitchPill("关注", tab == 1) { tab = 1 }
            }
        }

        if (!loading && users.isEmpty()) {
            item(key = "follow_empty") {
                MochiEmptyState(
                    title = if (tab == 0) "暂无粉丝" else "暂无关注",
                    message = if (tab == 0) "多发优质帖子可以获得更多关注" else "在帖子详情页可关注感兴趣的作者",
                    icon = { MochiLucideIcon("users", size = 36.dp) },
                )
            }
        } else {
            item(key = "follow_users") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    users.forEach { u ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MochiTheme.colorScheme.surface)
                                .clickable { onOpenUserProfile(u.uid) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            BrokerAvatar(
                                avatarUrl = u.avatarUrl,
                                initials = PkceUtils.initialsOf(u.username.ifBlank { u.uid }),
                                size = 40.dp,
                                api = api,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = u.username.ifBlank { u.uid },
                                    style = MochiTheme.textStyles.body.copy(fontWeight = FontWeight.Medium),
                                )
                                Text(
                                    text = "Lv.${u.level}",
                                    style = MochiTheme.textStyles.bodySmall,
                                    color = MochiTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (u.uid != activeAccount.user.uid) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (u.isFollowing) MochiTheme.colorScheme.surfaceVariant
                                            else MochiTheme.colorScheme.primary.copy(alpha = 0.14f),
                                        )
                                        .clickable {
                                            scope.launch {
                                                runCatching { api.toggleFollow(activeAccount, store, u.uid) }
                                                    .onSuccess { (_, updatedAcc) ->
                                                        store.upsertAccount(updatedAcc)
                                                        onAccountUpdated()
                                                        load()
                                                    }
                                                    .onFailure { onToast("操作失败：${it.message}") }
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 5.dp),
                                ) {
                                    Text(
                                        text = if (u.isFollowing) "已关注" else "关注",
                                        style = MochiTheme.textStyles.bodySmall.copy(fontWeight = FontWeight.Medium),
                                        color = if (u.isFollowing) MochiTheme.colorScheme.onSurfaceVariant else MochiTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DraftsScreen(
    store: BrokerStore,
    navigationIcon: @Composable () -> Unit,
    onEditDraft: (DraftPost) -> Unit,
    onToast: (String) -> Unit,
) {
    var drafts by remember { mutableStateOf(store.getDrafts()) }
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }

    MochiLazyCompactTitleScaffold(
        title = "我的草稿 (${drafts.size}/${BrokerStore.MAX_DRAFTS})",
        navigationIcon = navigationIcon,
    ) {
        if (drafts.isEmpty()) {
            item(key = "drafts_empty") {
                MochiEmptyState(
                    title = "暂无草稿",
                    message = "发帖时可手动保存草稿，审核未通过的帖子也会自动保存在这里（最多 10 个）",
                    icon = { MochiLucideIcon("file-edit", size = 36.dp) },
                )
            }
        } else {
            item(key = "drafts_list") {
                MochiListSection(header = "草稿箱（点击继续编辑）") {
                    drafts.forEach { d ->
                        val reasonPrefix = if (d.rejectReason.isNotBlank()) "[审核退回] ${d.rejectReason}\n" else ""
                        MochiListRow(
                            title = d.title.ifBlank { "无标题草稿" },
                            subtitle = "${reasonPrefix}更新于 ${fmt.format(Date(d.updatedAtMs))}",
                            value = "继续编辑",
                            chevron = true,
                            leading = { MochiLucideIcon("file-pen") },
                            onClick = { onEditDraft(d) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BrowsingHistoryScreen(
    store: BrokerStore,
    navigationIcon: @Composable () -> Unit,
    onOpenPost: (String) -> Unit,
    onToast: (String) -> Unit,
) {
    var items by remember { mutableStateOf(store.getBrowsingHistory()) }
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }

    MochiLazyCompactTitleScaffold(
        title = "浏览记录",
        navigationIcon = navigationIcon,
        actions = {
            if (items.isNotEmpty()) {
                MochiBarIconButton(
                    onClick = {
                        store.clearBrowsingHistory()
                        items = emptyList()
                        onToast("已清空浏览记录")
                    },
                    modifier = Modifier.semantics { contentDescription = "清空浏览记录" },
                ) {
                    MochiLucideIcon("trash-2")
                }
            }
        },
    ) {
        if (items.isEmpty()) {
            item(key = "browse_empty") {
                MochiEmptyState(
                    title = "暂无浏览记录",
                    message = "浏览过的社区帖子会自动记录在本地",
                    icon = { MochiLucideIcon("clock", size = 36.dp) },
                )
            }
        } else {
            item(key = "browse_list") {
                MochiListSection(header = "最近浏览 (${items.size})") {
                    items.forEach { item ->
                        MochiListRow(
                            title = item.title.ifBlank { item.postId },
                            subtitle = "${item.boardName} / ${item.categoryName} · ${item.authorUsername}",
                            value = fmt.format(Date(item.timestampMs)),
                            chevron = true,
                            leading = { MochiLucideIcon("clock") },
                            onClick = { onOpenPost(item.postId) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AdminReviewScreen(
    activeAccount: BrokerAccount?,
    store: BrokerStore,
    api: OidcsApiClient,
    navigationIcon: @Composable () -> Unit,
    onAccountUpdated: () -> Unit,
    onToast: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var queue by remember { mutableStateOf(AdminReviewQueue()) }
    var loading by remember { mutableStateOf(true) }
    var busyId by remember { mutableStateOf<String?>(null) }

    fun loadQueue() {
        val acc = activeAccount ?: return
        loading = true
        scope.launch {
            runCatching { api.fetchAdminReviewQueue(acc, store) }
                .onSuccess { (q, updatedAcc) ->
                    store.upsertAccount(updatedAcc)
                    onAccountUpdated()
                    queue = q
                }
                .onFailure { onToast("加载审核队列失败：${it.message}") }
            loading = false
        }
    }

    LaunchedEffect(activeAccount?.user?.uid) {
        loadQueue()
    }

    MochiLazyCompactTitleScaffold(
        title = "审核中心",
        navigationIcon = navigationIcon,
        actions = {
            MochiBarIconButton(onClick = { loadQueue() }) {
                MochiLucideIcon("refresh-cw")
            }
        },
    ) {
        if (loading && queue.pendingPosts.isEmpty() && queue.reports.isEmpty()) {
            item(key = "rev_loading") {
                MochiEmptyState(
                    title = "正在加载审核队列…",
                    message = "请稍候",
                    icon = { MochiLucideIcon("shield-check", size = 36.dp) },
                )
            }
            return@MochiLazyCompactTitleScaffold
        }

        item(key = "rev_posts") {
            MochiListSection(header = "待人工审核帖子（含外站图片：${queue.pendingPosts.size}）") {
                if (queue.pendingPosts.isEmpty()) {
                    MochiListRow(title = "暂无待审核帖子")
                } else {
                    queue.pendingPosts.forEach { post ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = post.title,
                                style = MochiTheme.textStyles.navTitle.copy(fontWeight = FontWeight.SemiBold),
                            )
                            Text(
                                text = "${post.boardName} / ${post.categoryName} · ${post.authorUsername} Lv.${post.authorLevel}",
                                style = MochiTheme.textStyles.bodySmall,
                                color = MochiTheme.colorScheme.onSurfaceVariant,
                            )
                            SafeMarkdownContent(markdown = post.content, onLinkClick = {})
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                MochiButton(
                                    onClick = {
                                        val acc = activeAccount ?: return@MochiButton
                                        busyId = post.id
                                        scope.launch {
                                            runCatching { api.adminReviewPost(acc, store, post.id, "approve") }
                                                .onSuccess {
                                                    onToast("已通过审核并公开发布")
                                                    loadQueue()
                                                }
                                                .onFailure { onToast("操作失败：${it.message}") }
                                            busyId = null
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(if (busyId == post.id) "处理中…" else "通过")
                                }
                                MochiButton(
                                    onClick = {
                                        val acc = activeAccount ?: return@MochiButton
                                        busyId = post.id
                                        scope.launch {
                                            runCatching { api.adminReviewPost(acc, store, post.id, "reject", "外站图片未通过人工审核") }
                                                .onSuccess {
                                                    onToast("已拒绝该帖子")
                                                    loadQueue()
                                                }
                                                .onFailure { onToast("操作失败：${it.message}") }
                                            busyId = null
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("拒绝")
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "rev_reports") {
            MochiListSection(header = "待处理举报 (${queue.reports.size})") {
                if (queue.reports.isEmpty()) {
                    MochiListRow(title = "暂无待处理举报")
                } else {
                    queue.reports.forEach { rpt ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "举报对象：${if (rpt.targetType == "post") "帖子" else "回复"} (${rpt.targetId})",
                                style = MochiTheme.textStyles.subhead.copy(fontWeight = FontWeight.Medium),
                            )
                            Text(
                                text = "举报人：${rpt.reporterUsername} · 理由：${rpt.reason}",
                                style = MochiTheme.textStyles.bodySmall,
                                color = MochiTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                MochiButton(
                                    onClick = {
                                        val acc = activeAccount ?: return@MochiButton
                                        scope.launch {
                                            runCatching { api.adminResolveReport(acc, store, rpt.id, "dismiss") }
                                                .onSuccess {
                                                    onToast("已忽略举报")
                                                    loadQueue()
                                                }
                                                .onFailure { onToast("操作失败：${it.message}") }
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("忽略")
                                }
                                MochiButton(
                                    onClick = {
                                        val acc = activeAccount ?: return@MochiButton
                                        scope.launch {
                                            runCatching { api.adminResolveReport(acc, store, rpt.id, "delete_target") }
                                                .onSuccess {
                                                    onToast("已删除被举报内容")
                                                    loadQueue()
                                                }
                                                .onFailure { onToast("操作失败：${it.message}") }
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("删除内容")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallSwitchPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val bg = if (selected) MochiTheme.colorScheme.primary else MochiTheme.colorScheme.surfaceVariant
    val fg = if (selected) MochiTheme.colorScheme.onPrimary else MochiTheme.colorScheme.onSurface
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            style = MochiTheme.textStyles.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = fg,
        )
    }
}
