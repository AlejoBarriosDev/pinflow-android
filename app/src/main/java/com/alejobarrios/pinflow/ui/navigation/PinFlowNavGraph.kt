package com.alejobarrios.pinflow.ui.navigation

import android.net.Uri
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.alejobarrios.pinflow.R
import com.alejobarrios.pinflow.di.PinFlowContainer
import com.alejobarrios.pinflow.ui.home.HomeScreen
import com.alejobarrios.pinflow.ui.home.HomeViewModel
import com.alejobarrios.pinflow.ui.library.LibraryScreen
import com.alejobarrios.pinflow.ui.library.LibraryViewModel
import com.alejobarrios.pinflow.ui.preview.PreviewApplyScreen
import com.alejobarrios.pinflow.ui.preview.PreviewApplyViewModel
import com.alejobarrios.pinflow.ui.settings.SettingsScreen
import com.alejobarrios.pinflow.ui.settings.SettingsViewModel

sealed class PinFlowRoute(val route: String) {
    data object Home : PinFlowRoute("home")
    data object Library : PinFlowRoute("library")
    data object Settings : PinFlowRoute("settings")
    data object Preview : PinFlowRoute("preview/{wallpaperId}") {
        const val ARG_WALLPAPER_ID = "wallpaperId"
        fun createRoute(wallpaperId: String): String = "preview/${Uri.encode(wallpaperId)}"
    }
}

private data class BottomNavTab(
    val route: PinFlowRoute,
    val labelRes: Int,
    val icon: ImageVector,
)

private val bottomNavTabs = listOf(
    BottomNavTab(PinFlowRoute.Home, R.string.nav_home, Icons.Rounded.Home),
    BottomNavTab(PinFlowRoute.Library, R.string.nav_library, Icons.Rounded.VideoLibrary),
    BottomNavTab(PinFlowRoute.Settings, R.string.nav_settings, Icons.Rounded.Settings),
)

@Composable
fun PinFlowNavGraph(
    container: PinFlowContainer,
    pendingSharedText: String?,
    onSharedTextConsumed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    val showBottomBar = bottomNavTabs.any { tab ->
        currentDestination?.hierarchy?.any { it.route == tab.route.route } == true
    }

    Scaffold(
        modifier = modifier,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    bottomNavTabs.forEach { tab ->
                        val selected = currentDestination?.hierarchy?.any {
                            it.route == tab.route.route
                        } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = stringResource(tab.labelRes),
                                )
                            },
                            label = {
                                Text(stringResource(tab.labelRes))
                            },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = PinFlowRoute.Home.route,
            modifier = Modifier.padding(
                bottom = if (showBottomBar) {
                    innerPadding.calculateBottomPadding()
                } else {
                    0.dp
                },
            ),
        ) {
            composable(PinFlowRoute.Home.route) {
                val homeViewModel: HomeViewModel = viewModel(
                    factory = HomeViewModel.Factory(
                        mediaExtractor = container.mediaExtractor,
                        mediaDownloader = container.mediaDownloader,
                        configRepository = container.configRepository,
                        libraryRepository = container.libraryRepository,
                    ),
                )
                HomeScreen(
                    viewModel = homeViewModel,
                    compatibilityManager = container.compatibilityManager,
                    diagnosticsLogStore = container.diagnosticsLogStore,
                    adManager = container.adManager,
                    pendingSharedText = pendingSharedText,
                    onSharedTextConsumed = onSharedTextConsumed,
                    onNavigateToPreview = { wallpaperId ->
                        navController.navigate(PinFlowRoute.Preview.createRoute(wallpaperId))
                    },
                )
            }

            composable(PinFlowRoute.Library.route) {
                val libraryViewModel: LibraryViewModel = viewModel(
                    factory = LibraryViewModel.Factory(
                        libraryRepository = container.libraryRepository,
                        configRepository = container.configRepository,
                    ),
                )
                LibraryScreen(
                    viewModel = libraryViewModel,
                    onNavigateToPreview = { wallpaperId ->
                        navController.navigate(PinFlowRoute.Preview.createRoute(wallpaperId))
                    },
                    onNavigateToHome = {
                        navController.navigate(PinFlowRoute.Home.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }

            composable(PinFlowRoute.Settings.route) {
                val settingsViewModel: SettingsViewModel = viewModel(
                    factory = SettingsViewModel.Factory(
                        configRepository = container.configRepository,
                        libraryRepository = container.libraryRepository,
                        hlsCacheProvider = container.hlsCacheProvider,
                    ),
                )
                SettingsScreen(
                    viewModel = settingsViewModel,
                    compatibilityManager = container.compatibilityManager,
                    diagnosticsLogStore = container.diagnosticsLogStore,
                )
            }

            composable(
                route = PinFlowRoute.Preview.route,
                arguments = listOf(
                    navArgument(PinFlowRoute.Preview.ARG_WALLPAPER_ID) {
                        type = NavType.StringType
                    },
                ),
            ) { entry ->
                val rawId = entry.arguments?.getString(PinFlowRoute.Preview.ARG_WALLPAPER_ID).orEmpty()
                val wallpaperId = Uri.decode(rawId)
                val previewViewModel: PreviewApplyViewModel = viewModel(
                    factory = PreviewApplyViewModel.Factory(
                        wallpaperId = wallpaperId,
                        libraryRepository = container.libraryRepository,
                        configRepository = container.configRepository,
                        mediaDownloader = container.mediaDownloader,
                    ),
                )
                PreviewApplyScreen(
                    viewModel = previewViewModel,
                    hlsCacheProvider = container.hlsCacheProvider,
                    compatibilityManager = container.compatibilityManager,
                    diagnosticsLogStore = container.diagnosticsLogStore,
                    adManager = container.adManager,
                    onNavigateBack = { navController.popBackStack() },
                )
            }
        }
    }
}
