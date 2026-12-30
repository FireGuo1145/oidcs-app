package cn.flweb.oidcs.broker

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiEmptyState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiLazyCompactTitleScaffold
import ui.feice.mochi.theme.MochiTheme

@Composable
fun CheckInScreen(
    activeAccount: BrokerAccount?,
    store: BrokerStore,
    api: OidcsApiClient,
    navigationIcon: @Composable () -> Unit,
    onRequireLogin: () -> Unit,
    onStatsUpdated: (CommunityMeStats) -> Unit,
    onAccountUpdated: () -> Unit,
    onOpenLevelGrowth: () -> Unit,
    onOpenPointsLedger: () -> Unit,
    onToast: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var stats by remember { mutableStateOf<CommunityMeStats?>(null) }
    var history by remember { mutableStateOf<List<UserCheckinRecord>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var checkingIn by remember { mutableStateOf(false) }

    fun loadData() {
        val acc = activeAccount ?: run {
            loading = false
            return
        }
        loading = true
        scope.launch {
            runCatching {
                val (me, acc1) = api.fetchCommunityMe(acc, store)
                val (hist, acc2) = api.fetchCheckinHistory(acc1, store)
                Triple(me, hist, acc2)
            }.onSuccess { (me, hist, updatedAcc) ->
                store.upsertAccount(updatedAcc)
                onAccountUpdated()
                stats = me
                history = hist
                onStatsUpdated(me)
            }.onFailure { e ->
                onToast("加载签到状态失败：${e.message}")
            }
            loading = false
        }
    }

    LaunchedEffect(activeAccount?.user?.uid) {
        loadData()
    }

    MochiLazyCompactTitleScaffold(
        title = "每日签到",
        navigationIcon = navigationIcon,
    ) {
        if (activeAccount == null) {
            item(key = "chk_need_login") {
                MochiEmptyState(
                    title = "登录后即可每日签到",
                    message = "连续签到可获得递增的积分与社区经验值，冲击今日前排签到名次。",
                    icon = { MochiLucideIcon("calendar-check", size = 36.dp) },
                    action = {
                        MochiButton(onClick = onRequireLogin) { Text("立即登录") }
                    },
                )
            }
            return@MochiLazyCompactTitleScaffold
        }

        val st = stats
        if (loading && st == null) {
            item(key = "chk_loading") {
                MochiEmptyState(
                    title = "正在加载签到信息…",
                    message = "请稍候",
                    icon = { MochiLucideIcon("calendar-check", size = 36.dp) },
                )
            }
            return@MochiLazyCompactTitleScaffold
        }

        if (st != null) {
            item(key = "chk_hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(MochiTheme.colorScheme.primary.copy(alpha = 0.12f))
                        .border(
                            1.dp,
                            MochiTheme.colorScheme.primary.copy(alpha = 0.25f),
                            RoundedCornerShape(18.dp),
                        )
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = if (st.checkedInToday) "今日已签到" else "今日尚未签到",
                        style = MochiTheme.textStyles.subhead.copy(fontWeight = FontWeight.SemiBold),
                        color = MochiTheme.colorScheme.primary,
                    )
                    if (st.checkedInToday && st.todayRank > 0) {
                        Text(
                            text = "今日第 ${st.todayRank} 位签到",
                            style = MochiTheme.textStyles.titleLarge,
                        )
                        Text(
                            text = "已领取 +${st.todayPointsAwarded} 积分 · +${st.todayExpAwarded} 经验",
                            style = MochiTheme.textStyles.body,
                            color = MochiTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = "+${st.nextRewardPoints} 积分  /  +${st.nextRewardExp} 经验",
                            style = MochiTheme.textStyles.titleLarge,
                        )
                        Text(
                            text = "今日全站已有 ${st.todayTotalCheckins} 位风梨成员完成签到",
                            style = MochiTheme.textStyles.bodySmall,
                            color = MochiTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        StatBadgeCell(label = "连续签到", value = "${st.streakDays} 天")
                        StatBadgeCell(label = "累计签到", value = "${st.totalCheckins} 次")
                        StatBadgeCell(label = "当前等级", value = "Lv.${st.level}")
                    }

                    if (!st.checkedInToday) {
                        MochiButton(
                            onClick = {
                                if (checkingIn) return@MochiButton
                                checkingIn = true
                                scope.launch {
                                    runCatching { api.performDailyCheckin(activeAccount, store) }
                                        .onSuccess { (updated, updatedAcc) ->
                                            store.upsertAccount(updatedAcc)
                                            onAccountUpdated()
                                            stats = updated
                                            onStatsUpdated(updated)
                                            val lvlMsg = if (updated.leveledUp) "，恭喜升至 Lv.${updated.level}！" else ""
                                            onToast("签到成功！今日第 ${updated.todayRank} 位，+${updated.todayPointsAwarded} 积分 +${updated.todayExpAwarded} 经验$lvlMsg")
                                            loadData()
                                        }
                                        .onFailure { e ->
                                            onToast("签到失败：${e.message}")
                                        }
                                    checkingIn = false
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                        ) {
                            Text(if (checkingIn) "签到中…" else "立即签到")
                        }
                    } else {
                        Text(
                            text = "今日全站共 ${st.todayTotalCheckins} 人已签到 · 明日继续连签可得 +${st.nextRewardPoints} 积分 / +${st.nextRewardExp} 经验",
                            style = MochiTheme.textStyles.bodySmall,
                            color = MochiTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // 7 天连续签到阶梯奖励展示
            item(key = "chk_7day_grid") {
                val rewards = st.streakRewards.ifEmpty {
                    listOf(
                        StreakRewardRule(1, 10, 15),
                        StreakRewardRule(2, 15, 20),
                        StreakRewardRule(3, 20, 25),
                        StreakRewardRule(4, 25, 30),
                        StreakRewardRule(5, 30, 35),
                        StreakRewardRule(6, 40, 45),
                        StreakRewardRule(7, 50, 60),
                    )
                }
                val completedDays = st.streakDays.coerceAtMost(7)

                MochiListSection(header = "连续签到 7 天奖励（满 7 天后固定每日 +50 积分 / +60 经验）") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val firstRow = rewards.take(4)
                        val secondRow = rewards.drop(4)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            firstRow.forEach { rule ->
                                StreakDayTile(
                                    rule = rule,
                                    completed = rule.day <= completedDays,
                                    isNext = !st.checkedInToday && rule.day == (completedDays + 1).coerceAtMost(7),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            secondRow.forEach { rule ->
                                StreakDayTile(
                                    rule = rule,
                                    completed = rule.day <= completedDays,
                                    isNext = !st.checkedInToday && rule.day == (completedDays + 1).coerceAtMost(7),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            item(key = "chk_links") {
                MochiListSection(header = "成长与明细") {
                    MochiListRow(
                        title = "等级成长",
                        subtitle = "Lv.${st.level} ${st.levelTitle} · 当前经验 ${st.currentLevelExp}/${st.nextLevelExp}",
                        value = "Lv.${st.level}",
                        chevron = true,
                        leading = { MochiLucideIcon("trending-up") },
                        onClick = onOpenLevelGrowth,
                    )
                    MochiListRow(
                        title = "积分获取明细",
                        subtitle = "当前积分 ${st.points}（暂未开放兑换）",
                        value = "${st.points}",
                        chevron = true,
                        leading = { MochiLucideIcon("coins") },
                        onClick = onOpenPointsLedger,
                    )
                }
            }

            item(key = "chk_history") {
                MochiListSection(header = "最近签到记录") {
                    if (history.isEmpty()) {
                        MochiListRow(
                            title = "暂无签到记录",
                            subtitle = "完成首次签到后将记录在此",
                        )
                    } else {
                        history.forEach { rec ->
                            MochiListRow(
                                title = "${rec.checkDate} · 今日第 ${rec.dayRank} 位",
                                subtitle = "连续签到第 ${rec.streakDays} 天",
                                value = "+${rec.pointsAwarded}分 / +${rec.expAwarded}经验",
                                leading = { MochiLucideIcon("check-circle") },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatBadgeCell(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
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
private fun StreakDayTile(
    rule: StreakRewardRule,
    completed: Boolean,
    isNext: Boolean,
    modifier: Modifier = Modifier,
) {
    val bg = when {
        completed -> MochiTheme.colorScheme.primary
        isNext -> MochiTheme.colorScheme.primary.copy(alpha = 0.16f)
        else -> MochiTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    }
    val fg = if (completed) MochiTheme.colorScheme.onPrimary else MochiTheme.colorScheme.onSurface
    val subFg = if (completed) MochiTheme.colorScheme.onPrimary.copy(alpha = 0.85f) else MochiTheme.colorScheme.onSurfaceVariant
    val dayLabel = if (rule.day >= 7) "第7天+" else "第${rule.day}天"

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = dayLabel,
            style = MochiTheme.textStyles.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = fg,
        )
        Text(
            text = "+${rule.points}分",
            style = MochiTheme.textStyles.bodySmall,
            color = subFg,
        )
        Text(
            text = "+${rule.exp}经验",
            style = MochiTheme.textStyles.bodySmall,
            color = subFg,
        )
    }
}

@Composable
fun LevelGrowthScreen(
    activeAccount: BrokerAccount?,
    store: BrokerStore,
    api: OidcsApiClient,
    navigationIcon: @Composable () -> Unit,
    onRequireLogin: () -> Unit,
    onAccountUpdated: () -> Unit,
    onToast: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var stats by remember { mutableStateOf<CommunityMeStats?>(null) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(activeAccount?.user?.uid) {
        val acc = activeAccount ?: run {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        runCatching { api.fetchCommunityMe(acc, store) }
            .onSuccess { (me, updatedAcc) ->
                store.upsertAccount(updatedAcc)
                onAccountUpdated()
                stats = me
            }
            .onFailure { onToast("加载等级信息失败：${it.message}") }
        loading = false
    }

    MochiLazyCompactTitleScaffold(
        title = "等级成长",
        navigationIcon = navigationIcon,
    ) {
        if (activeAccount == null) {
            item(key = "lvl_need_login") {
                MochiEmptyState(
                    title = "登录后查看等级成长",
                    message = "社区等级从 Lv.1 起步，通过每日签到与社区互动积累经验值不断升级。",
                    icon = { MochiLucideIcon("trending-up", size = 36.dp) },
                    action = { MochiButton(onClick = onRequireLogin) { Text("立即登录") } },
                )
            }
            return@MochiLazyCompactTitleScaffold
        }

        val st = stats
        if (loading && st == null) {
            item(key = "lvl_loading") {
                MochiEmptyState(
                    title = "正在加载等级成长…",
                    message = "请稍候",
                    icon = { MochiLucideIcon("trending-up", size = 36.dp) },
                )
            }
            return@MochiLazyCompactTitleScaffold
        }

        if (st != null) {
            val pct = st.progress.toFloat().coerceIn(0f, 1f)
            val remaining = (st.nextLevelExp - st.currentLevelExp).coerceAtLeast(0L)

            item(key = "lvl_hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(MochiTheme.colorScheme.surface)
                        .border(
                            1.dp,
                            MochiTheme.colorScheme.primary.copy(alpha = 0.25f),
                            RoundedCornerShape(18.dp),
                        )
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = "Lv.${st.level}  ${st.levelTitle}",
                                style = MochiTheme.textStyles.titleLarge,
                            )
                            Text(
                                text = "总经验值 ${st.exp}",
                                style = MochiTheme.textStyles.subhead,
                                color = MochiTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = "${(pct * 100).toInt()}%",
                            style = MochiTheme.textStyles.navTitle.copy(fontWeight = FontWeight.Bold),
                            color = MochiTheme.colorScheme.primary,
                        )
                    }

                    // 经验进度条
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(MochiTheme.colorScheme.surfaceVariant),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(pct.coerceAtLeast(0.02f))
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(MochiTheme.colorScheme.primary),
                        )
                    }

                    Text(
                        text = "当前升级进度：${st.currentLevelExp} / ${st.nextLevelExp} 经验，还差 $remaining 经验升至 Lv.${st.level + 1}",
                        style = MochiTheme.textStyles.bodySmall,
                        color = MochiTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item(key = "lvl_rules") {
                MochiListSection(header = "经验获取规则") {
                    MochiListRow(
                        title = "每日签到",
                        subtitle = "第 1~7 天连续签到可得 +15 ~ +60 经验，满 7 天后每日固定 +60 经验",
                        value = "主来源",
                        leading = { MochiLucideIcon("calendar-check") },
                    )
                    MochiListRow(
                        title = "发布社区帖子",
                        subtitle = "每发一篇有效帖子 +10 经验（每日上限 3 次）",
                        value = "+10/次",
                        leading = { MochiLucideIcon("square-pen") },
                    )
                    MochiListRow(
                        title = "参与帖子回复",
                        subtitle = "每次回复 +5 经验（每日上限 5 次）",
                        value = "+5/次",
                        leading = { MochiLucideIcon("message-square") },
                    )
                    MochiListRow(
                        title = "成长曲线说明",
                        subtitle = "前 10 级成长较快（坚持签到约 1 个月可升至 Lv.10），10 级以后每级所需经验逐步提高",
                        leading = { MochiLucideIcon("sparkles") },
                    )
                }
            }

            item(key = "lvl_milestones") {
                MochiListSection(header = "等级里程碑（Lv.1 ~ Lv.20）") {
                    st.levelMilestones.forEach { m ->
                        val statusText = when {
                            m.level < st.level -> "已达成"
                            m.level == st.level -> "当前"
                            else -> "需累计 ${m.totalExp}"
                        }
                        MochiListRow(
                            title = "Lv.${m.level}  ${m.title}",
                            subtitle = "累计 ${m.totalExp} 经验 · 升至下一级需 ${m.nextExpReq} 经验",
                            value = statusText,
                            checked = m.level == st.level,
                            leading = { MochiLucideIcon(if (m.level <= st.level) "award" else "lock") },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PointsLedgerScreen(
    activeAccount: BrokerAccount?,
    store: BrokerStore,
    api: OidcsApiClient,
    navigationIcon: @Composable () -> Unit,
    onRequireLogin: () -> Unit,
    onAccountUpdated: () -> Unit,
    onToast: (String) -> Unit,
) {
    var stats by remember { mutableStateOf<CommunityMeStats?>(null) }
    var logs by remember { mutableStateOf<List<UserPointLog>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(activeAccount?.user?.uid) {
        val acc = activeAccount ?: run {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        runCatching {
            val (me, acc1) = api.fetchCommunityMe(acc, store)
            val (items, acc2) = api.fetchPointLogs(acc1, store)
            Triple(me, items, acc2)
        }.onSuccess { (me, items, updatedAcc) ->
            store.upsertAccount(updatedAcc)
            onAccountUpdated()
            stats = me
            logs = items
        }.onFailure { onToast("加载积分明细失败：${it.message}") }
        loading = false
    }

    MochiLazyCompactTitleScaffold(
        title = "积分获取明细",
        navigationIcon = navigationIcon,
    ) {
        if (activeAccount == null) {
            item(key = "pts_need_login") {
                MochiEmptyState(
                    title = "登录后查看积分明细",
                    message = "每日签到获得的积分与经验变动记录都会展示在这里。",
                    icon = { MochiLucideIcon("coins", size = 36.dp) },
                    action = { MochiButton(onClick = onRequireLogin) { Text("立即登录") } },
                )
            }
            return@MochiLazyCompactTitleScaffold
        }

        val st = stats
        if (st != null) {
            item(key = "pts_summary") {
                MochiListSection(header = "当前资产（积分暂未开放兑换）") {
                    MochiListRow(
                        title = "当前积分",
                        subtitle = "连续签到可获得更多积分，后续将陆续开放用途",
                        value = "${st.points}",
                        leading = { MochiLucideIcon("coins") },
                    )
                    MochiListRow(
                        title = "当前经验值",
                        subtitle = "Lv.${st.level} ${st.levelTitle}",
                        value = "${st.exp}",
                        leading = { MochiLucideIcon("trending-up") },
                    )
                }
            }
        }

        if (loading && logs.isEmpty()) {
            item(key = "pts_loading") {
                MochiEmptyState(
                    title = "正在加载明细…",
                    message = "请稍候",
                    icon = { MochiLucideIcon("coins", size = 36.dp) },
                )
            }
        } else if (logs.isEmpty()) {
            item(key = "pts_empty") {
                MochiEmptyState(
                    title = "暂无积分与经验记录",
                    message = "完成一次每日签到或发帖互动后，明细记录将显示在这里。",
                    icon = { MochiLucideIcon("coins", size = 36.dp) },
                )
            }
        } else {
            item(key = "pts_logs") {
                MochiListSection(header = "近期变动明细 (${logs.size})") {
                    logs.forEach { log ->
                        val changeText = buildList {
                            if (log.deltaPoints != 0) {
                                val sign = if (log.deltaPoints > 0) "+" else ""
                                add("$sign${log.deltaPoints}分")
                            }
                            if (log.deltaExp != 0) {
                                val sign = if (log.deltaExp > 0) "+" else ""
                                add("$sign${log.deltaExp}经验")
                            }
                        }.joinToString(" / ").ifBlank { "0" }
                        MochiListRow(
                            title = log.note.ifBlank { reasonLabel(log.reason) },
                            subtitle = "${log.createdAt.replace("T", " ").take(19)} · 余额 ${log.balancePoints} 分 / ${log.balanceExp} 经验",
                            value = changeText,
                            leading = { MochiLucideIcon("receipt") },
                        )
                    }
                }
            }
        }
    }
}

private fun reasonLabel(reason: String): String = when (reason) {
    "daily_checkin" -> "每日签到"
    "community_post" -> "发布帖子"
    "community_reply" -> "回复帖子"
    "admin_adjust" -> "管理员调整"
    else -> "社区变动"
}
