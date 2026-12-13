package com.framecraft.ai.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Key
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
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.framecraft.ai.di.AppContainer
import com.framecraft.ai.ui.create.CreateScreen
import com.framecraft.ai.ui.create.CreateViewModel
import com.framecraft.ai.ui.projects.ProjectDetailScreen
import com.framecraft.ai.ui.projects.ProjectsScreen
import com.framecraft.ai.ui.projects.ProjectsViewModel
import com.framecraft.ai.ui.theme.ObsidianBg
import com.framecraft.ai.ui.theme.StudioSurface
import com.framecraft.ai.ui.vault.VaultScreen
import com.framecraft.ai.ui.vault.VaultViewModel

sealed class TopTab(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    data object Create : TopTab("create", "Create", Icons.Rounded.AutoAwesome)
    data object Projects : TopTab("projects", "Projects", Icons.Rounded.VideoLibrary)
    data object Vault : TopTab("vault", "API Vault", Icons.Rounded.Key)
}

@Composable
fun FrameCraftRoot(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val tabs = listOf(TopTab.Create, TopTab.Projects, TopTab.Vault)
    val showBottomBar = tabs.any { it.route == currentRoute }

    val createVm: CreateViewModel = viewModel(
        factory = CreateViewModel.Factory(
            vaultStore = container.vaultStore,
            fileManager = container.fileManager,
            orchestrator = container.orchestrator
        )
    )
    val projectsVm: ProjectsViewModel = viewModel(
        factory = ProjectsViewModel.Factory(
            projectDao = container.projectDao,
            fileManager = container.fileManager,
            exporter = container.mediaStoreExporter,
            orchestrator = container.orchestrator
        )
    )
    val vaultVm: VaultViewModel = viewModel(
        factory = VaultViewModel.Factory(
            vaultStore = container.vaultStore,
            geminiService = container.geminiService,
            cloudflareFluxService = container.cloudflareFluxService
        )
    )

    Scaffold(
        containerColor = ObsidianBg,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(containerColor = StudioSurface) {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                if (currentRoute != tab.route) {
                                    navController.navigate(tab.route) {
                                        popUpTo(TopTab.Create.route) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TopTab.Create.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(TopTab.Create.route) {
                CreateScreen(
                    viewModel = createVm,
                    onOpenVault = {
                        navController.navigate(TopTab.Vault.route) {
                            launchSingleTop = true
                        }
                    },
                    onOpenProject = { projectId ->
                        navController.navigate("project/$projectId")
                    }
                )
            }
            composable(TopTab.Projects.route) {
                ProjectsScreen(
                    viewModel = projectsVm,
                    onOpenProject = { projectId ->
                        navController.navigate("project/$projectId")
                    }
                )
            }
            composable(TopTab.Vault.route) {
                VaultScreen(viewModel = vaultVm)
            }
            composable(
                route = "project/{projectId}",
                arguments = listOf(navArgument("projectId") { type = NavType.StringType })
            ) { entry ->
                val projectId = entry.arguments?.getString("projectId").orEmpty()
                ProjectDetailScreen(
                    projectId = projectId,
                    viewModel = projectsVm,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
        }
    }
}
