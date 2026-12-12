package com.cataiyst.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Commit
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cataiyst.app.core.GitEntry
import com.cataiyst.editor.JetBrainsMono

/**
 * The repo page: what changed, what is staged, and one place to commit.
 *
 * The facts come from `git status`, not from the event log, because "what does the tree look like
 * right now" is a question the log cannot answer — an external write and a hand edit look the same
 * to git, and that is exactly what a developer wants to review before committing. The state lives
 * in [RepoHost], so closing the drawer does not throw away a half-written commit message.
 */
@Composable
internal fun RepoPage(host: RepoHost) {
    val scheme = MaterialTheme.colorScheme
    LaunchedEffect(host) { if (!host.loaded) host.refresh() }
    val snapshot = host.snapshot

    if (!host.loaded || (snapshot == null && host.busy)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Ui.m)) {
                LoadingIndicator(color = scheme.primary)
                Text("读取仓库…", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        }
        return
    }
    if (snapshot == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Ui.m)) {
                Text("读不到仓库状态", style = MaterialTheme.typography.titleMedium)
                Text("运行环境可能还在准备，稍后再试。", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                RepoPillButton("重试") { host.refresh() }
            }
        }
        return
    }

    val entries = snapshot.entries
    val staged = entries.filter { it.staged }
    val unstaged = entries.filter { !it.staged }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = Ui.l, top = Ui.s, end = Ui.l, bottom = Ui.xl),
        verticalArrangement = Arrangement.spacedBy(Ui.m),
    ) {
        item("notice") {
            AnimatedVisibility(
                visible = host.notice != null,
                enter = fadeIn() + slideInVertically { -it / 3 } + expandVertically(),
                exit = fadeOut() + slideOutVertically { -it / 3 } + shrinkVertically(),
            ) {
                val notice = host.notice ?: return@AnimatedVisibility
                NoticeBanner(notice)
            }
        }

        if (snapshot.isRepo) {
            item("branch") {
                BranchCard(
                    branch = snapshot.branch,
                    changes = entries.size,
                    staged = staged.size,
                    busy = host.busy,
                    onRefresh = { host.refresh() },
                )
            }
        }

        if (!snapshot.isRepo) {
            item("init") { InitCard(host) }
            return@LazyColumn
        }

        item("commit") { CommitCard(host, stagedCount = staged.size) }
        // A clean tree with history already says "工作区干净" on the branch card; repeating it in a
        // second card only adds height. A brand-new repo still gets the card so its empty state has
        // somewhere to live.
        if (entries.isNotEmpty() || snapshot.commits.isEmpty()) {
            item("changes") {
                ChangesCard(host, staged = staged, unstaged = unstaged)
            }
        }
        if (snapshot.commits.isNotEmpty()) {
            item("history") { HistoryCard(host, snapshot.commits) }
        }
    }
}

@Composable
private fun BranchCard(branch: String, changes: Int, staged: Int, busy: Boolean, onRefresh: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    ToolCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = CircleShape,
                color = scheme.primaryContainer,
                contentColor = scheme.onPrimaryContainer,
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Commit, contentDescription = null, modifier = Modifier.size(20.dp))
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = Ui.m)) {
                Text(
                    branch.ifBlank { "尚无提交" },
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when {
                        changes == 0 -> "工作区干净"
                        else -> "$changes 处改动 · $staged 已暂存"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
            RefreshButton(busy, onRefresh)
        }
    }
}

@Composable
private fun RefreshButton(busy: Boolean, onRefresh: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val rotation = remember { Animatable(0f) }
    LaunchedEffect(busy) {
        if (!busy) {
            rotation.snapTo(0f)
            return@LaunchedEffect
        }
        while (true) {
            rotation.snapTo(0f)
            rotation.animateTo(360f, tween(900, easing = LinearEasing))
        }
    }
    Surface(
        onClick = onRefresh,
        enabled = !busy,
        modifier = Modifier.size(40.dp),
        shape = CircleShape,
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurfaceVariant,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                Icons.Outlined.Refresh,
                contentDescription = "刷新",
                // The rotation is read in the draw phase, so a spinning refresh does not recompose
                // the card sixty times a second.
                modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = rotation.value },
            )
        }
    }
}

@Composable
private fun InitCard(host: RepoHost) {
    val scheme = MaterialTheme.colorScheme
    ToolCard {
        Text("这里还不是 git 仓库", style = MaterialTheme.typography.titleMedium)
        Text(
            "初始化会在这个项目目录里建一个仓库，并把提交身份设成本地账号；不会碰项目以外的任何东西。",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
        Button(
            onClick = { host.initRepo() },
            enabled = !host.busy,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Text("初始化仓库")
        }
    }
}

@Composable
private fun CommitCard(host: RepoHost, stagedCount: Int) {
    val scheme = MaterialTheme.colorScheme
    ToolCard {
        Text("提交", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = host.message,
            onValueChange = { host.message = it },
            placeholder = { Text("描述这次改动…") },
            minLines = 1,
            maxLines = 4,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = scheme.surfaceContainerHigh,
                unfocusedContainerColor = scheme.surfaceContainerHigh,
                focusedBorderColor = scheme.primary,
                unfocusedBorderColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Ui.s)) {
            RepoPillButton(
                label = "全部暂存",
                enabled = !host.busy,
                modifier = Modifier.weight(1f),
            ) { host.stageAll() }
            RepoPillButton(
                label = "取消全部",
                enabled = !host.busy,
                modifier = Modifier.weight(1f),
            ) { host.unstageAll() }
        }
        Button(
            onClick = { host.commit() },
            enabled = !host.busy && stagedCount > 0 && host.message.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(Ui.s))
            Text(
                when {
                    stagedCount == 0 -> "没有已暂存的改动"
                    else -> "提交 $stagedCount 项"
                },
            )
        }
    }
}

@Composable
private fun ChangesCard(host: RepoHost, staged: List<GitEntry>, unstaged: List<GitEntry>) {
    val scheme = MaterialTheme.colorScheme
    ToolCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("改动", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Surface(shape = CircleShape, color = scheme.secondaryContainer, contentColor = scheme.onSecondaryContainer) {
                Text(
                    "${staged.size + unstaged.size}",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = Ui.s, vertical = 2.dp),
                )
            }
        }
        if (staged.isEmpty() && unstaged.isEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Ui.s)) {
                Icon(Icons.Default.Check, contentDescription = null, tint = diffAddedColor(), modifier = Modifier.size(18.dp))
                Text(
                    "工作区干净，没有待提交的改动。",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            return@ToolCard
        }
        if (unstaged.isNotEmpty()) {
            ChangeGroup(
                title = "未暂存",
                entries = unstaged,
                host = host,
                action = StageAction.Stage,
            )
        }
        if (staged.isNotEmpty()) {
            if (unstaged.isNotEmpty()) HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
            ChangeGroup(
                title = "已暂存",
                entries = staged,
                host = host,
                action = StageAction.Unstage,
            )
        }
    }
}

private enum class StageAction { Stage, Unstage }

@Composable
private fun ChangeGroup(title: String, entries: List<GitEntry>, host: RepoHost, action: StageAction) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            "$title · ${entries.size}",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Ui.xs),
        )
        entries.forEach { entry ->
            ChangeRow(
                entry = entry,
                expanded = host.expandedPath == entry.path,
                loading = host.diffLoading && host.expandedPath == entry.path,
                diff = if (host.expandedPath == entry.path) host.diff else "",
                action = action,
                onToggle = { host.toggleDiff(entry.path) },
                onAction = {
                    if (action == StageAction.Stage) host.stage(entry.path) else host.unstage(entry.path)
                },
            )
        }
    }
}

@Composable
private fun ChangeRow(
    entry: GitEntry,
    expanded: Boolean,
    loading: Boolean,
    diff: String,
    action: StageAction,
    onToggle: () -> Unit,
    onAction: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.animateContentSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onToggle)
                .padding(vertical = Ui.s, horizontal = Ui.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Ui.m),
        ) {
            StatusPill(entry.code, entryColor(entry))
            Column(Modifier.weight(1f)) {
                Text(
                    entry.path.substringAfterLast('/'),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = JetBrainsMono,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
                val directory = entry.path.substringBeforeLast('/', "")
                if (directory.isNotEmpty()) {
                    Text(
                        directory,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMono,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            SmallRoundAction(
                icon = if (action == StageAction.Stage) Icons.Outlined.Add else Icons.Outlined.Remove,
                description = if (action == StageAction.Stage) "暂存" else "取消暂存",
                onClick = onAction,
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
            exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top),
        ) {
            DiffBlock(text = diff, loading = loading, modifier = Modifier.padding(top = Ui.xs, bottom = Ui.s))
        }
    }
}

@Composable
private fun entryColor(entry: GitEntry): Color {
    val scheme = MaterialTheme.colorScheme
    return when {
        entry.untracked -> scheme.tertiary
        entry.x == 'D' || entry.y == 'D' -> scheme.error
        entry.x == 'A' || entry.y == 'A' -> diffAddedColor()
        else -> scheme.primary
    }
}

@Composable
private fun SmallRoundAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.size(32.dp),
        shape = CircleShape,
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurfaceVariant,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = description, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun RepoPillButton(
    label: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = scheme.surfaceContainerHigh,
        contentColor = if (enabled) scheme.onSurface else scheme.onSurface.copy(alpha = 0.38f),
    ) {
        Box(Modifier.height(40.dp).padding(horizontal = Ui.m), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
private fun NoticeBanner(notice: RepoNotice) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = if (notice.ok) scheme.tertiaryContainer else scheme.errorContainer,
        contentColor = if (notice.ok) scheme.onTertiaryContainer else scheme.onErrorContainer,
    ) {
        Text(
            notice.message,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = Ui.m, vertical = Ui.s),
        )
    }
}

@Composable
private fun HistoryCard(host: RepoHost, commits: List<GitCommit>) {
    val scheme = MaterialTheme.colorScheme
    ToolCard {
        Text("历史", style = MaterialTheme.typography.titleMedium)
        commits.forEach { commit ->
            val expanded = host.expandedCommit == commit.hash
            Column(Modifier.animateContentSize()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { host.toggleCommit(commit.hash) }
                        .padding(vertical = Ui.s),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            commit.subject.ifBlank { "(无提交信息)" },
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${commit.hash} · ${commit.author} · ${commit.whenText}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMono,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                AnimatedVisibility(
                    visible = expanded,
                    enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
                    exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top),
                ) {
                    DiffBlock(
                        text = if (expanded) host.patch else "",
                        loading = host.patchLoading && expanded,
                        modifier = Modifier.padding(bottom = Ui.s),
                    )
                }
            }
        }
    }
}

/**
 * One diff renderer for the working tree and for commits. Lines get colour by what they mean, not
 * by syntax highlighting: this is a review surface, and the three things worth spotting are an
 * addition, a deletion and where the hunk begins.
 */
@Composable
private fun DiffBlock(text: String, loading: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val added = diffAddedColor()
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = scheme.surfaceContainerLowest,
    ) {
        Column(Modifier.padding(Ui.m)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Ui.s)) {
                Text(
                    "diff",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMono,
                    color = scheme.onSurfaceVariant,
                )
                if (loading) {
                    LoadingIndicator(modifier = Modifier.size(14.dp), color = scheme.primary)
                }
            }
            Spacer(Modifier.height(Ui.s))
            if (!loading && text.isBlank()) {
                Text(
                    "这个文件没有可显示的 diff。",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
            } else {
                Column(
                    Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    text.take(12_000).lines().forEach { line ->
                        Text(
                            line.ifEmpty { " " },
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMono,
                            color = when {
                                line.startsWith("+++") || line.startsWith("---") || line.startsWith("diff ") ||
                                    line.startsWith("index ") -> scheme.onSurfaceVariant.copy(alpha = 0.6f)
                                line.startsWith("+") -> added
                                line.startsWith("-") -> scheme.error
                                line.startsWith("@@") -> scheme.primary
                                else -> scheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }
    }
}
