package com.manting.player.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.manting.player.ui.components.MiniPlayer
import com.manting.player.ui.components.animateOffset
import com.manting.player.ui.components.pageSwipe
import kotlinx.coroutines.launch
import com.manting.player.ui.screens.EffectsScreen
import com.manting.player.ui.screens.ChartScreen
import com.manting.player.ui.screens.LibraryScreen
import com.manting.player.ui.screens.NowPlayingScreen
import com.manting.player.ui.screens.PlaylistScreen
import com.manting.player.ui.screens.PlaylistPickerDialog
import com.manting.player.ui.screens.SearchScreen
import com.manting.player.ui.screens.SettingsScreen
import com.manting.player.ui.screens.SourcesScreen

private class TabSpec(
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector
)

private val Tabs = listOf(
    TabSpec("音乐库", Icons.Outlined.LibraryMusic, Icons.Rounded.LibraryMusic),
    TabSpec("搜索", Icons.Outlined.Search, Icons.Rounded.Search),
    TabSpec("音效", Icons.Outlined.Tune, Icons.Rounded.Tune),
    TabSpec("音源", Icons.Outlined.CloudQueue, Icons.Rounded.CloudQueue)
)

@Composable
fun AppRoot(vm: MainViewModel) {
    var tab by rememberSaveable { mutableStateOf(0) }
    var showPlayer by rememberSaveable { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    val nowPlaying by vm.nowPlaying.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // 通知权限（Android 13+）：仅用于播放通知/锁屏控制，拒绝也不影响播放
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        vm.connect()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    // 全局提示消息 → Snackbar
    LaunchedEffect(Unit) {
        vm.messages.collect { msg ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg, withDismissAction = true)
        }
    }

    // 回到前台：重新检测音频权限
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) vm.onAppResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler(enabled = !showPlayer && !showSettings && tab != 0) { tab = 0 }

    // 首页四个页签支持左右滑动切换
    val tabScope = rememberCoroutineScope()
    var tabDragX by remember { mutableFloatStateOf(0f) }
    var tabSwiped by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                Column {
                    if (nowPlaying != null) {
                        Box(Modifier.padding(horizontal = 10.dp).padding(bottom = 6.dp)) {
                            MiniPlayer(vm, onClick = { showPlayer = true })
                        }
                    }
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        Tabs.forEachIndexed { index, spec ->
                            val selected = tab == index
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    tab = index
                                    showSettings = false
                                },
                                icon = { Icon(if (selected) spec.selectedIcon else spec.icon, contentDescription = spec.label) },
                                label = { Text(spec.label, fontSize = 11.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }
            }
        ) { padding ->
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(bottom = padding.calculateBottomPadding())
                    .graphicsLayer { translationX = tabDragX }
                    .pageSwipe(
                        onLeft = {
                            if (tab < Tabs.size - 1) {
                                tabSwiped = true
                                tabScope.launch {
                                    animateOffset(tabDragX, -120f, 120) { tabDragX = it }
                                    tab = (tab + 1).coerceAtMost(Tabs.size - 1)
                                    tabDragX = 0f
                                }
                            }
                        },
                        onRight = {
                            if (tab > 0) {
                                tabSwiped = true
                                tabScope.launch {
                                    animateOffset(tabDragX, 120f, 120) { tabDragX = it }
                                    tab = (tab - 1).coerceAtLeast(0)
                                    tabDragX = 0f
                                }
                            }
                        },
                        onDrag = { dx, _ -> tabDragX = (dx * 0.26f).coerceIn(-120f, 120f) },
                        onSettle = { handled ->
                            if (!handled || !tabSwiped) {
                                tabScope.launch {
                                    animateOffset(tabDragX, 0f, 180) { tabDragX = it }
                                }
                            }
                            tabSwiped = false
                        }
                    )
            ) {
                when (tab) {
                    0 -> LibraryScreen(
                        vm = vm,
                        onOpenSettings = { showSettings = true },
                        onOpenSearch = { tab = 1 },
                        onOpenStyle = { keyword ->
                            vm.requestStyleSearch(keyword)
                            tab = 1
                        }
                    )
                    1 -> SearchScreen(vm, onOpenSources = { tab = 3 })
                    2 -> EffectsScreen(vm)
                    else -> SourcesScreen(vm)
                }
            }
        }

        // 全屏「正在播放」覆盖层
        AnimatedVisibility(
            visible = showPlayer,
            enter = fadeIn(tween(220)) + slideInVertically(tween(280)) { it / 12 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(200)) { it }
        ) {
            NowPlayingScreen(
                vm = vm,
                onClose = { showPlayer = false },
                onOpenEffects = { tab = 2 }
            )
        }

        // 自建歌单详情
        val openPlaylist by vm.openPlaylistId.collectAsState()
        AnimatedVisibility(
            visible = openPlaylist.isNotBlank(),
            enter = fadeIn(tween(200)) + slideInVertically(tween(260)) { it / 14 },
            exit = fadeOut(tween(160))
        ) {
            PlaylistScreen(vm = vm, onClose = { vm.closePlaylist() })
        }

        // 加入歌单弹窗
        PlaylistPickerDialog(vm)

        // 歌单排行榜详情
        val chartState by vm.chartState.collectAsState()
        AnimatedVisibility(
            visible = chartState.open,
            enter = fadeIn(tween(200)) + slideInVertically(tween(260)) { it / 14 },
            exit = fadeOut(tween(160))
        ) {
            ChartScreen(vm = vm, onClose = { vm.closeChart() })
        }

        // 设置覆盖层
        AnimatedVisibility(
            visible = showSettings,
            enter = fadeIn(tween(200)) + slideInVertically(tween(260)) { it / 14 },
            exit = fadeOut(tween(160))
        ) {
            SettingsScreen(vm = vm, onClose = { showSettings = false })
        }
    }
}