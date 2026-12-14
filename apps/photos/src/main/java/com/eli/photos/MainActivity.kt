package com.eli.photos

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.eli.photos.data.MediaRepository
import com.eli.photos.ui.BinScreen
import com.eli.photos.ui.MediaViewModel
import com.eli.photos.ui.detail.DetailScreen
import com.eli.photos.ui.edit.EditScreen
import com.eli.photos.ui.gallery.GalleryScreen
import com.eli.photos.ui.theme.PhotosTheme

open class MainActivity : ComponentActivity() {
    private var incomingIntent by mutableStateOf<Intent?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingIntent = intent
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        incomingIntent = intent

        val repository = MediaRepository(contentResolver)

        setContent {
            PhotosTheme {
                val viewModel: MediaViewModel = viewModel(
                    factory = MediaViewModel.Factory(repository)
                )
                val navController = rememberNavController()
                val mediaItems by viewModel.mediaItems.collectAsState()
                val pendingIntent by viewModel.pendingIntent.collectAsState()

                val intentSenderLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartIntentSenderForResult()
                ) { result ->
                    viewModel.consumePendingIntent()
                    if (result.resultCode == Activity.RESULT_OK) {
                        viewModel.finishPendingAction()
                    }
                }

                LaunchedEffect(pendingIntent) {
                    val pi = pendingIntent ?: return@LaunchedEffect
                    runCatching {
                        intentSenderLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                    }.onFailure {
                        viewModel.consumePendingIntent()
                    }
                }

                val permissionLauncher = com.yilai.stuff.core.rememberStuffMultiplePermissionsLauncher("photos") { permissions ->
                    val isGranted = permissions.values.all { it }
                    viewModel.onPermissionResult(isGranted)
                }

                LaunchedEffect(Unit) {
                    val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        arrayOf(
                            Manifest.permission.READ_MEDIA_IMAGES,
                            Manifest.permission.READ_MEDIA_VIDEO
                        )
                    } else {
                        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                    }
                    permissionLauncher.launch(permissions)
                }

                NavHost(navController = navController, startDestination = "gallery") {
                    composable("gallery") {
                        GalleryScreen(
                            viewModel = viewModel,
                            onMediaClick = { index ->
                                navController.navigate("detail/$index")
                            },
                            onOpenBin = { navController.navigate("bin") }
                        )
                    }
                    composable("bin") {
                        BinScreen(
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(
                        route = "detail/{index}",
                        arguments = listOf(navArgument("index") { type = NavType.IntType })
                    ) { backStackEntry ->
                        val index = backStackEntry.arguments?.getInt("index") ?: 0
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
                    ) { backStackEntry ->
                        val index = backStackEntry.arguments?.getInt("index") ?: 0
                        EditScreen(
                            viewModel = viewModel,
                            index = index,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }

                LaunchedEffect(incomingIntent, mediaItems) {
                    val target = incomingIntent ?: return@LaunchedEffect
                    val streamUri: android.net.Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        target.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        target.getParcelableExtra(Intent.EXTRA_STREAM)
                    }
                    val uri = target.data
                        ?: streamUri
                        ?: target.getStringExtra(com.yilai.stuff.core.StuffHandoffs.EXTRA_OPEN_URI)?.let { android.net.Uri.parse(it) }
                        ?: return@LaunchedEffect
                    val idx = mediaItems.indexOfFirst { it.uri == uri || it.uri.lastPathSegment == uri.lastPathSegment }
                    if (idx >= 0) {
                        navController.navigate("detail/$idx") { launchSingleTop = true }
                        incomingIntent = null
                    } else if (target.action == Intent.ACTION_VIEW || target.action == Intent.ACTION_SEND) {
                        val mime = target.type ?: contentResolver.getType(uri) ?: "image/*"
                        viewModel.injectExternalUri(uri, mime)
                        navController.navigate("detail/0") { launchSingleTop = true }
                        incomingIntent = null
                    }
                }
            }
        }
    }
}
