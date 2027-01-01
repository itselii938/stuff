package com.eli.photos.ui

import android.net.Uri
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import com.eli.photos.ui.detail.DetailScreen
import com.eli.photos.ui.edit.EditScreen
import com.eli.photos.ui.gallery.PhotosTabScreen
import com.yilai.stuff.core.StuffFloatingNavBar
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffNavTab
import com.yilai.stuff.kit.StuffMiniAppHeader

@Composable
fun PhotosRoot(
    viewModel: MediaViewModel,
    navController: NavHostController,
    onRequestPermission: () -> Unit = {}
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route
    val onTop = route == "photos" || route == "browse"

    StuffGlassHost(
        modifier = Modifier.fillMaxSize(),
        overlay = {
            if (route == "browse") {
                StuffMiniAppHeader(
                    title = "Browse",
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }
            if (onTop) {
                StuffFloatingNavBar(
                    tabs = listOf(
                        StuffNavTab("photos", "Photos", Icons.Rounded.PhotoLibrary),
                        StuffNavTab("browse", "Browse", Icons.Rounded.GridView)
                    ),
                    selectedId = route ?: "photos",
                    onSelect = { id ->
                        if (id != route) {
                            navController.navigate(id) {
                                popUpTo("photos") { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                )
            }
        }
    ) { sourceModifier ->
        NavHost(
            navController = navController,
            startDestination = "photos",
            modifier = sourceModifier.fillMaxSize()
        ) {
            composable("photos") {
                PhotosTabScreen(
                    viewModel = viewModel,
                    onMediaClick = { index -> navController.navigate("detail/$index") },
                    onRequestPermission = onRequestPermission
                )
            }
            composable("browse") {
                BrowseTabScreen(
                    viewModel = viewModel,
                    onOpen = { destination -> navController.navigate(destination) }
                )
            }
            composable("favourites") {
                CollectionScreen(
                    viewModel = viewModel,
                    title = "Favourites",
                    filter = { it.isFavorite },
                    onBack = { navController.popBackStack() },
                    onMediaClick = { index -> navController.navigate("detail/$index") }
                )
            }
            composable("videos") {
                CollectionScreen(
                    viewModel = viewModel,
                    title = "Videos",
                    filter = { it.mimeType.startsWith("video", ignoreCase = true) },
                    onBack = { navController.popBackStack() },
                    onMediaClick = { index -> navController.navigate("detail/$index") }
                )
            }
            composable("albums") {
                AlbumsScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                    onOpenAlbum = { bucket -> navController.navigate("album/${Uri.encode(bucket)}") }
                )
            }
            composable(
                route = "album/{bucket}",
                arguments = listOf(navArgument("bucket") { type = NavType.StringType })
            ) { entry ->
                val bucket = entry.arguments?.getString("bucket").orEmpty()
                CollectionScreen(
                    viewModel = viewModel,
                    title = bucket,
                    filter = { it.bucketName == bucket },
                    onBack = { navController.popBackStack() },
                    onMediaClick = { index -> navController.navigate("detail/$index") }
                )
            }
            composable("bin") {
                BinScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() }
                )
            }
            composable("locked") {
                PhotosEmptyScreen(
                    title = "Locked",
                    message = "Nothing locked.",
                    icon = Icons.Rounded.Lock,
                    onBack = { navController.popBackStack() }
                )
            }
            composable("archives") {
                PhotosEmptyScreen(
                    title = "Archives",
                    message = "Nothing archived.",
                    icon = Icons.Rounded.Archive,
                    onBack = { navController.popBackStack() }
                )
            }
            composable("faces") {
                PhotosEmptyScreen(
                    title = "Faces",
                    message = "No faces grouped yet.",
                    icon = Icons.Rounded.Face,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                route = "detail/{index}",
                arguments = listOf(navArgument("index") { type = NavType.IntType })
            ) { entry ->
                val index = entry.arguments?.getInt("index") ?: 0
                DetailScreen(
                    viewModel = viewModel,
                    initialIndex = index,
                    onBack = { navController.popBackStack() },
                    onEdit = { editIndex ->
                        navController.navigate("edit/$editIndex")
                    }
                )
            }
            composable(
                route = "edit/{index}",
                arguments = listOf(navArgument("index") { type = NavType.IntType })
            ) { entry ->
                val index = entry.arguments?.getInt("index") ?: 0
                EditScreen(
                    viewModel = viewModel,
                    index = index,
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}