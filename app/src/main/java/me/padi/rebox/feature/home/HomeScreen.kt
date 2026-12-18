package me.padi.rebox.feature.home

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.koin.compose.viewmodel.koinActivityViewModel

private data class HomeTool(
    val title: String,
    val description: String,
    val icon: ImageVector,
    val enabled: Boolean = true
)

private val homeTools = listOf(
    HomeTool("十六进制编辑器", "查看和修改文件字节", Icons.Default.Code),
    HomeTool("ELF 信息", "读取程序头和架构信息", Icons.Default.Archive),
    HomeTool("字符串搜索", "查找可读文本和引用", Icons.Default.Search),
    HomeTool("数据结构", "解析常见二进制结构", Icons.Default.DataObject),
    HomeTool("代码片段", "保存常用逆向命令", Icons.Default.Build),
    HomeTool("工具设置", "配置主题和文件行为", Icons.Default.Settings)
)

@Composable
fun HomeScreen(onOpenHexEditor: () -> Unit) {
    val viewModel = koinActivityViewModel<HomeViewModel>()
    val selectedTab by viewModel.selectedTab.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    Surface(
                        modifier = Modifier
                            .padding(start = 12.dp)
                            .size(42.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Transform,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                title = {
                    Column(modifier = Modifier.padding(start = 8.dp)) {
                        Text("ReBox", fontWeight = FontWeight.Bold)
                        Text(
                            "逆向工具箱",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {}) {
                        Icon(Icons.Default.MoreVert, contentDescription = "更多选项")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                HomeTabItem(
                    HomeTab.FEATURES,
                    "功能",
                    Icons.Default.Apps,
                    selectedTab,
                    viewModel::selectTab
                )
                HomeTabItem(
                    HomeTab.ABOUT,
                    "关于",
                    Icons.Default.Info,
                    selectedTab,
                    viewModel::selectTab
                )
            }
        }
    ) { padding ->
        when (selectedTab) {
            HomeTab.FEATURES -> FeatureGrid(padding, onOpenHexEditor)
            HomeTab.ABOUT -> ToolListPlaceholder(padding, "ReBox 逆向工具箱")
        }
    }
}

@Composable
private fun HomeTabItem(
    tab: HomeTab,
    label: String,
    icon: ImageVector,
    selectedTab: HomeTab,
    onSelect: (HomeTab) -> Unit
) {
    NavigationRailItem(
        selected = selectedTab == tab,
        onClick = { onSelect(tab) },
        icon = { Icon(icon, contentDescription = null) },
        label = { Text(label) }
    )
}

@Composable
private fun FeatureGrid(padding: PaddingValues, onOpenHexEditor: () -> Unit) {
    val outerShape = RoundedCornerShape(24.dp)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(outerShape)
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(0.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
            contentPadding = PaddingValues(0.dp)
        ) {
            itemsIndexed(homeTools, key = { _, it -> it.title }) { index, tool ->
                val total = homeTools.size
                val isLeft = index % 2 == 0
                val isLastRow = index >= total - 2
                val isSingleInLastRow = (total % 2 != 0) && (index == total - 1)

                val topStart = if (index == 0) 24.dp else 0.dp
                val topEnd = if (index == 1 || (total == 1 && index == 0)) 24.dp else 0.dp
                val bottomStart =
                    if (isSingleInLastRow || (isLeft && isLastRow && total % 2 == 0)) 24.dp else 0.dp
                val bottomEnd = if ((!isLeft && isLastRow) || isSingleInLastRow) 24.dp else 0.dp


                ToolCard(
                    tool = tool,
                    topStart = topStart,
                    topEnd = topEnd,
                    bottomStart = bottomStart,
                    bottomEnd = bottomEnd,
                    onClick = if (tool.title == "十六进制编辑器") onOpenHexEditor else null
                )
            }
        }
    }
}

@Composable
private fun ToolCard(
    tool: HomeTool,
    topStart: Dp,
    topEnd: Dp,
    bottomStart: Dp,
    bottomEnd: Dp,
    onClick: (() -> Unit)?
) {
    val background = MaterialTheme.colorScheme.surfaceVariant

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressedCorner = 24.dp

    val animatedTopStart by animateDpAsState(
        targetValue = if (isPressed) maxOf(topStart, pressedCorner) else topStart,
        label = "topStart"
    )
    val animatedTopEnd by animateDpAsState(
        targetValue = if (isPressed) maxOf(topEnd, pressedCorner) else topEnd,
        label = "topEnd"
    )
    val animatedBottomStart by animateDpAsState(
        targetValue = if (isPressed) maxOf(bottomStart, pressedCorner) else bottomStart,
        label = "bottomStart"
    )
    val animatedBottomEnd by animateDpAsState(
        targetValue = if (isPressed) maxOf(bottomEnd, pressedCorner) else bottomEnd,
        label = "bottomEnd"
    )

    val animatedShape = RoundedCornerShape(
        topStart = animatedTopStart,
        topEnd = animatedTopEnd,
        bottomStart = animatedBottomStart,
        bottomEnd = animatedBottomEnd
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(1.dp),
        shape = animatedShape,
        color = background,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
        interactionSource = interactionSource
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                modifier = Modifier.size(38.dp),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        tool.icon,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    tool.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    tool.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ToolListPlaceholder(padding: PaddingValues, title: String) {
    Box(
        Modifier
            .fillMaxSize()
            .padding(padding), contentAlignment = Alignment.Center
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
