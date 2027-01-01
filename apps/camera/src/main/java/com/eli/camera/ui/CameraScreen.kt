package com.eli.camera


import com.yilai.stuff.core.StuffRadii
import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.rounded.Close
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import androidx.exifinterface.media.ExifInterface
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.OrientationEventListener
import android.view.ScaleGestureDetector
import android.view.Surface
import androidx.annotation.OptIn as AndroidxOptIn
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.ZoomState
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FlipCameraAndroid
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Grid3x3
import androidx.compose.material.icons.rounded.GridOff
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Timer10
import androidx.compose.material.icons.rounded.Timer3
import androidx.compose.material.icons.rounded.TimerOff
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.camera.core.ImageAnalysis
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material.icons.rounded.Description
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.eli.camera.ui.theme.CameraTheme
import com.google.common.util.concurrent.ListenableFuture
import com.yilai.stuff.core.InternalPermissionDecision
import com.yilai.stuff.core.StuffHandoffs
import com.yilai.stuff.core.StuffHubPrefs
import com.yilai.stuff.core.StuffPermissionBroker
import com.yilai.stuff.core.StuffPermissionGroup
import com.yilai.stuff.core.rememberStuffPermissionLauncher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException


private const val TAG = "CameraApp"
private const val MINI_APP_ID = "camera"
private const val PREFS_NAME = "camera_prefs"
private const val KEY_LAST_URI = "last_uri"
private const val KEY_ATTEMPTED_CAMERA_OS_PROMPT = "attempted_camera_os_prompt"
private const val KEY_ATTEMPTED_MIC_OS_PROMPT = "attempted_mic_os_prompt"

private data class BoundCamera(
    val camera: Camera,
    val lensTarget: LensTarget
)

private val LensTargetSaver = Saver<LensTarget, String>(
    save = { target ->
        when (target) {
            LensTarget.DefaultBack -> "BACK"
            LensTarget.DefaultFront -> "FRONT"
            is LensTarget.PhysicalCamera -> "PHYS:${target.candidateId}"
        }
    },
    restore = { raw ->
        when {
            raw == "BACK" -> LensTarget.DefaultBack
            raw == "FRONT" -> LensTarget.DefaultFront
            raw.startsWith("PHYS:") -> LensTarget.PhysicalCamera(raw.removePrefix("PHYS:"))
            else -> LensTarget.DefaultBack
        }
    }
)


private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun openAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
        .onFailure { Log.w(TAG, "Unable to open app settings", it) }
}

@AndroidxOptIn(ExperimentalCamera2Interop::class)
private fun readCameraId(info: CameraInfo, fallbackIndex: Int): String =
    runCatching { Camera2CameraInfo.from(info).cameraId }
        .getOrElse { "cam_$fallbackIndex" }

@AndroidxOptIn(ExperimentalCamera2Interop::class)
private fun readMinFocalLengthMm(info: CameraInfo): Float? =
    runCatching {
        Camera2CameraInfo.from(info)
            .getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
            ?.minOrNull()
    }.getOrNull()

private suspend fun <T> ListenableFuture<T>.awaitResult(executor: Executor): T =
    suspendCancellableCoroutine { cont ->
        addListener(
            {
                try {
                    cont.resume(get())
                } catch (e: ExecutionException) {
                    cont.resumeWithException(e.cause ?: e)
                } catch (e: CancellationException) {
                    cont.cancel(e)
                } catch (t: Throwable) {
                    cont.resumeWithException(t)
                }
            },
            executor
        )
        cont.invokeOnCancellation { cancel(false) }
    }

private fun CameraAspectRatio.toCameraXAspectRatio(): Int = when (this) {
    CameraAspectRatio.RATIO_4_3 -> AspectRatio.RATIO_4_3
    CameraAspectRatio.RATIO_16_9 -> AspectRatio.RATIO_16_9
}

private fun FlashSetting.toImageCaptureFlashMode(): Int = when (this) {
    FlashSetting.AUTO -> ImageCapture.FLASH_MODE_AUTO
    FlashSetting.ON -> ImageCapture.FLASH_MODE_ON
    FlashSetting.OFF -> ImageCapture.FLASH_MODE_OFF
}

private fun CameraExtensionOption.toCameraXExtensionMode(): Int = when (this) {
    CameraExtensionOption.OFF -> ExtensionMode.NONE
    CameraExtensionOption.AUTO -> ExtensionMode.AUTO
    CameraExtensionOption.HDR -> ExtensionMode.HDR
    CameraExtensionOption.NIGHT -> ExtensionMode.NIGHT
}

@Composable
fun CameraScreen(
    cameraExecutor: ExecutorService,
    onOpenScanner: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = remember(context) { context.findActivity() }
    val prefs = remember(context) { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

    var cameraGrantedOnceInSession by rememberSaveable { mutableStateOf(false) }
    var cameraPromptPending by rememberSaveable { mutableStateOf(false) }
    var cameraPromptPaused by rememberSaveable { mutableStateOf(false) }
    var hasAttemptedCameraOsPrompt by remember {
        mutableStateOf(prefs.getBoolean(KEY_ATTEMPTED_CAMERA_OS_PROMPT, false))
    }
    var hasCameraAccess by remember {
        mutableStateOf(
            CameraPolicy.evaluateResumeAccess(
                hasEffectivePermission = StuffPermissionBroker.hasEffectivePermission(
                    context,
                    MINI_APP_ID,
                    Manifest.permission.CAMERA
                ),
                isOsGranted = StuffPermissionBroker.isOsGranted(context, Manifest.permission.CAMERA),
                isStuffDenied = StuffHubPrefs.getPermissionDecision(
                    context,
                    MINI_APP_ID,
                    StuffPermissionGroup.CAMERA
                ) == InternalPermissionDecision.DENY,
                wasGrantedOnceInSession = cameraGrantedOnceInSession
            ).first
        )
    }
    var isOsCameraGranted by remember {
        mutableStateOf(StuffPermissionBroker.isOsGranted(context, Manifest.permission.CAMERA))
    }
    var stuffCameraDecision by remember {
        mutableStateOf(
            StuffHubPrefs.getPermissionDecision(context, MINI_APP_ID, StuffPermissionGroup.CAMERA)
        )
    }
    var shouldShowRationale by remember {
        mutableStateOf(
            activity?.let {
                ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA)
            } == true
        )
    }

    fun refreshCameraPermissionState() {
        val effective = StuffPermissionBroker.hasEffectivePermission(
            context,
            MINI_APP_ID,
            Manifest.permission.CAMERA
        )
        val osGranted = StuffPermissionBroker.isOsGranted(context, Manifest.permission.CAMERA)
        val decision = StuffHubPrefs.getPermissionDecision(
            context,
            MINI_APP_ID,
            StuffPermissionGroup.CAMERA
        )
        val (access, keepOnce) = CameraPolicy.evaluateResumeAccess(
            hasEffectivePermission = effective,
            isOsGranted = osGranted,
            isStuffDenied = decision == InternalPermissionDecision.DENY,
            wasGrantedOnceInSession = cameraGrantedOnceInSession
        )
        hasCameraAccess = access
        cameraGrantedOnceInSession = keepOnce
        isOsCameraGranted = osGranted
        stuffCameraDecision = decision
        shouldShowRationale = activity?.let {
            ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA)
        } == true
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    if (cameraPromptPending) {
                        cameraPromptPaused = true
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    refreshCameraPermissionState()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val cameraPermLauncher = rememberStuffPermissionLauncher(MINI_APP_ID) { granted ->
        val didPauseForOsPrompt = cameraPromptPaused
        cameraPromptPending = false
        cameraPromptPaused = false
        val decision = StuffHubPrefs.getPermissionDecision(
            context,
            MINI_APP_ID,
            StuffPermissionGroup.CAMERA
        )
        val osGranted = StuffPermissionBroker.isOsGranted(context, Manifest.permission.CAMERA)
        val rationale = activity?.let {
            ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA)
        } == true
        if (granted) {
            if (decision != InternalPermissionDecision.ALLOW) {
                cameraGrantedOnceInSession = true
            }
        } else if (decision != InternalPermissionDecision.DENY &&
            !osGranted &&
            (didPauseForOsPrompt || rationale)
        ) {
            hasAttemptedCameraOsPrompt = true
            prefs.edit { putBoolean(KEY_ATTEMPTED_CAMERA_OS_PROMPT, true) }
        }
        refreshCameraPermissionState()
    }

    val evaluation = CameraPolicy.evaluateCameraPermissionState(
        hasCameraAccess = hasCameraAccess,
        isOsGranted = isOsCameraGranted,
        shouldShowRationale = shouldShowRationale,
        isStuffDenied = stuffCameraDecision == InternalPermissionDecision.DENY,
        hasAttemptedOsRequest = hasAttemptedCameraOsPrompt
    )

    if (evaluation.hasCameraAccess) {
        CameraContent(
            cameraExecutor = cameraExecutor,
            onOpenScanner = onOpenScanner
        )
    } else {
        PermissionRationale(
            evaluation = evaluation,
            onRequestPermission = {
                cameraPromptPending = true
                cameraPromptPaused = false
                cameraPermLauncher.launch(Manifest.permission.CAMERA)
            },
            onOpenSettings = { openAppSettings(context) }
        )
    }
}

@Composable
fun CameraContent(
    cameraExecutor: ExecutorService,
    onOpenScanner: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = remember(context) { context.findActivity() }
    val haptic = LocalHapticFeedback.current
    val prefs = remember(context) { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

    val previewView = remember { PreviewView(context) }

    // Use cases are independent of which physical lens is bound. Keep them across lens
    // switches so a switch is a rebind only (open target camera), not a full pipeline
    // teardown and rebuild. They are rebuilt only when capture config actually changes.
    var cachedUseCaseKey by remember { mutableStateOf<Any?>(null) }
    var cachedPreview by remember { mutableStateOf<Preview?>(null) }
    var cachedImageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var cachedVideoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var cachedQrAnalysis by remember { mutableStateOf<ImageAnalysis?>(null) }

    // Microphone permission state (optional: never blocks Photo or muted Video)
    var micGrantedOnceInSession by rememberSaveable { mutableStateOf(false) }
    var micPromptedThisSession by rememberSaveable { mutableStateOf(false) }
    var micPromptPending by rememberSaveable { mutableStateOf(false) }
    var micPromptPaused by rememberSaveable { mutableStateOf(false) }
    var hasAttemptedMicOsPrompt by remember {
        mutableStateOf(prefs.getBoolean(KEY_ATTEMPTED_MIC_OS_PROMPT, false))
    }
    var hasMicAccess by remember {
        mutableStateOf(
            CameraPolicy.evaluateResumeAccess(
                hasEffectivePermission = StuffPermissionBroker.hasEffectivePermission(
                    context,
                    MINI_APP_ID,
                    Manifest.permission.RECORD_AUDIO
                ),
                isOsGranted = StuffPermissionBroker.isOsGranted(context, Manifest.permission.RECORD_AUDIO),
                isStuffDenied = StuffHubPrefs.getPermissionDecision(
                    context,
                    MINI_APP_ID,
                    StuffPermissionGroup.MICROPHONE
                ) == InternalPermissionDecision.DENY,
                wasGrantedOnceInSession = micGrantedOnceInSession
            ).first
        )
    }

    fun refreshMicPermissionState() {
        val effective = StuffPermissionBroker.hasEffectivePermission(
            context,
            MINI_APP_ID,
            Manifest.permission.RECORD_AUDIO
        )
        val osGranted = StuffPermissionBroker.isOsGranted(context, Manifest.permission.RECORD_AUDIO)
        val decision = StuffHubPrefs.getPermissionDecision(
            context,
            MINI_APP_ID,
            StuffPermissionGroup.MICROPHONE
        )
        val (access, keepOnce) = CameraPolicy.evaluateResumeAccess(
            hasEffectivePermission = effective,
            isOsGranted = osGranted,
            isStuffDenied = decision == InternalPermissionDecision.DENY,
            wasGrantedOnceInSession = micGrantedOnceInSession
        )
        hasMicAccess = access
        micGrantedOnceInSession = keepOnce
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    if (micPromptPending) {
                        micPromptPaused = true
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    refreshMicPermissionState()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val micPermLauncher = rememberStuffPermissionLauncher(MINI_APP_ID) { granted ->
        val didPauseForOsPrompt = micPromptPaused
        micPromptPending = false
        micPromptPaused = false
        val decision = StuffHubPrefs.getPermissionDecision(
            context,
            MINI_APP_ID,
            StuffPermissionGroup.MICROPHONE
        )
        val osGranted = StuffPermissionBroker.isOsGranted(context, Manifest.permission.RECORD_AUDIO)
        val rationale = activity?.let {
            ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.RECORD_AUDIO)
        } == true
        if (granted) {
            if (decision != InternalPermissionDecision.ALLOW) {
                micGrantedOnceInSession = true
            }
        } else if (decision != InternalPermissionDecision.DENY &&
            !osGranted &&
            (didPauseForOsPrompt || rationale)
        ) {
            hasAttemptedMicOsPrompt = true
            prefs.edit { putBoolean(KEY_ATTEMPTED_MIC_OS_PROMPT, true) }
        }
        refreshMicPermissionState()
    }

    var cameraMode by rememberSaveable { mutableStateOf(CameraMode.PHOTO) }
    var lensFacing by rememberSaveable { mutableStateOf(LensFacing.BACK) }
    var activeLensTarget by rememberSaveable(stateSaver = LensTargetSaver) {
        mutableStateOf(
            if (lensFacing == LensFacing.FRONT) LensTarget.DefaultFront else LensTarget.DefaultBack
        )
    }
    var flashSetting by rememberSaveable { mutableStateOf(FlashSetting.AUTO) }
    var aspectRatio by rememberSaveable { mutableStateOf(CameraAspectRatio.RATIO_4_3) }
    var requestedExtension by rememberSaveable { mutableStateOf(CameraExtensionOption.AUTO) }
    var supportedExtensions by remember { mutableStateOf<Set<CameraExtensionOption>>(emptySet()) }
    var runtimeExtensionBindFailed by remember { mutableStateOf(false) }

    var isGridVisible by remember { mutableStateOf(false) }
    var exposureIndex by remember { mutableFloatStateOf(0f) }

    val coroutineScope = rememberCoroutineScope()
    var currentZoomRatio by remember { mutableFloatStateOf(1f) }
    var desiredDisplayZoom by remember { mutableFloatStateOf(1f) }
    var activeLensBaseZoom by remember { mutableFloatStateOf(1f) }
    var overflowDigitalScale by remember { mutableFloatStateOf(1f) }
    var minZoomRatio by remember { mutableFloatStateOf(1f) }
    var maxZoomRatio by remember { mutableFloatStateOf(1f) }
    var boundBackZoomRange by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var boundFrontZoomRange by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var pendingZoomRatio by remember { mutableStateOf<Float?>(null) }

    var cameraDescriptors by remember { mutableStateOf<List<BackCameraDescriptor>>(emptyList()) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }

    var timerSeconds by remember { mutableIntStateOf(0) }
    var remainingTimerSeconds by remember { mutableIntStateOf(0) }
    var isTimerRunning by remember { mutableStateOf(false) }
    var lastCapturedUri by remember { mutableStateOf<Uri?>(null) }

    LaunchedEffect(Unit) {
        val uriString = prefs.getString(KEY_LAST_URI, null)
        if (!uriString.isNullOrBlank()) {
            lastCapturedUri = uriString.toUri()
        }
    }

    LaunchedEffect(feedbackMessage) {
        if (feedbackMessage != null) {
            delay(2500)
            feedbackMessage = null
        }
    }

    var cameraProviderRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var boundCamera by remember { mutableStateOf<BoundCamera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var isFinalizing by remember { mutableStateOf(false) }
    var isSavingPhoto by remember { mutableStateOf(false) }
    var recordingDurationMillis by remember { mutableLongStateOf(0L) }

    var isCameraSwitching by remember { mutableStateOf(false) }
    val switchOverlayAlpha by animateFloatAsState(
        targetValue = if (isCameraSwitching) 1f else 0f,
        animationSpec = tween(durationMillis = if (isCameraSwitching) 130 else 260),
        label = "CameraSwitchFade"
    )
    LaunchedEffect(isCameraSwitching) {
        if (isCameraSwitching) {
            delay(750)
            isCameraSwitching = false
        }
    }
    val animatedDigitalScale by animateFloatAsState(
        targetValue = overflowDigitalScale,
        animationSpec = tween(durationMillis = 70),
        label = "OverflowZoomScale"
    )

    var isCapturing by remember { mutableStateOf(false) }
    val flashAlpha by animateFloatAsState(
        targetValue = if (isCapturing) 1f else 0f,
        animationSpec = tween(durationMillis = 100),
        finishedListener = { alpha ->
            if (alpha == 1f) {
                isCapturing = false
            }
        },
        label = "FlashAlpha"
    )

    // Unbind CameraX when CameraContent leaves composition (e.g. permission revoked on resume)
    DisposableEffect(Unit) {
        onDispose {
            runCatching { recording?.stop() }
            recording = null
            isRecording = false
            runCatching { cameraProviderRef?.unbindAll() }
            boundCamera = null
            imageCapture = null
            videoCapture = null
        }
    }

    // Observe Zoom State strictly for the boundCamera's immutable lensTarget
    DisposableEffect(boundCamera, lifecycleOwner) {
        val active = boundCamera
        val zoomLiveData = active?.camera?.cameraInfo?.zoomState
        val observer = Observer<ZoomState> { state ->
            val active = active ?: return@Observer
            val rangeValid = state.minZoomRatio.isFinite() &&
                state.maxZoomRatio.isFinite() &&
                state.maxZoomRatio > 0f &&
                state.minZoomRatio <= state.maxZoomRatio
            if (!rangeValid) return@Observer

            minZoomRatio = state.minZoomRatio
            maxZoomRatio = state.maxZoomRatio
            when (active.lensTarget) {
                LensTarget.DefaultBack -> {
                    boundBackZoomRange = state.minZoomRatio to state.maxZoomRatio
                }
                LensTarget.DefaultFront -> {
                    boundFrontZoomRange = state.minZoomRatio to state.maxZoomRatio
                }
                is LensTarget.PhysicalCamera -> Unit
            }

            val pending = pendingZoomRatio
            if (pending != null) {
                val clamped = if (pending.isFinite()) {
                    pending.coerceIn(state.minZoomRatio, state.maxZoomRatio)
                } else {
                    1.0f.coerceIn(state.minZoomRatio, state.maxZoomRatio)
                }
                pendingZoomRatio = null
                active.camera.cameraControl.setZoomRatio(clamped)
                currentZoomRatio = clamped
            } else if (state.zoomRatio.isFinite()) {
                currentZoomRatio = state.zoomRatio
            }
        }
        zoomLiveData?.observe(lifecycleOwner, observer)
        onDispose {
            zoomLiveData?.removeObserver(observer)
        }
    }

    // Orientation Handling for both ImageCapture, VideoCapture, and rotating UI icons
    var currentRotation by remember { mutableIntStateOf(Surface.ROTATION_0) }
    // Icons are fixed to the control cluster; the whole cluster rotates with the sensor.
    val targetIconRotationDeg = 0f
    val clusterRotationDeg by animateFloatAsState(
        targetValue = when (currentRotation) {
            Surface.ROTATION_90 -> 90f
            Surface.ROTATION_270 -> -90f
            Surface.ROTATION_180 -> 180f
            else -> 0f
        },
        animationSpec = tween(220),
        label = "camera_cluster_rotation"
    )
    val uiIconRotationDeg by animateFloatAsState(
        targetValue = targetIconRotationDeg,
        animationSpec = tween(220),
        label = "camera_ui_rotation"
    )

    // Hardware-detected MP modes (e.g., 12MP / 50MP from StreamConfigurationMap)
    val availableMpTiers = remember(context) { detectHardwareMpTiers(context) }
    var selectedMpIndex by rememberSaveable { mutableIntStateOf(0) }
    val selectedMpLabel = availableMpTiers.getOrElse(selectedMpIndex) { 12 }

    // Auto QR detection prompt (no separate scanner mode in the camera)
    var qrPrompt by remember { mutableStateOf<String?>(null) }
    var lastQrSeen by remember { mutableStateOf("") }
    var lastQrSeenAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(qrPrompt) {
        if (qrPrompt != null) {
            delay(8_000L)
            qrPrompt = null
        }
    }

    // Exposure slider only appears while the user is focusing/adjusting
    var showExposureSlider by remember { mutableStateOf(false) }
    LaunchedEffect(showExposureSlider, exposureIndex) {
        if (showExposureSlider) {
            delay(5_000L)
            showExposureSlider = false
        }
    }

    // Tap-to-focus visual ring state
    var focusRingPos by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(focusRingPos) {
        if (focusRingPos != null) {
            delay(1_100L)
            focusRingPos = null
        }
    }

    // Gyro-assisted software preview stabilization for high zoom (>= 4x)
    var stabOffsetX by remember { mutableFloatStateOf(0f) }
    var stabOffsetY by remember { mutableFloatStateOf(0f) }
    DisposableEffect(desiredDisplayZoom >= 4f) {
        if (desiredDisplayZoom < 4f) {
            stabOffsetX = 0f
            stabOffsetY = 0f
            onDispose { }
        } else {
            val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val gyro = sm?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    // Counteract subtle hand micro-jitter with damped high-pass shift
                    val gain = (desiredDisplayZoom * 2.2f).coerceAtMost(48f)
                    stabOffsetX = (stabOffsetX * 0.78f - event.values[1] * gain).coerceIn(-64f, 64f)
                    stabOffsetY = (stabOffsetY * 0.78f + event.values[0] * gain).coerceIn(-64f, 64f)
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            if (gyro != null) {
                sm.registerListener(listener, gyro, SensorManager.SENSOR_DELAY_GAME)
            }
            onDispose {
                sm?.unregisterListener(listener)
                stabOffsetX = 0f
                stabOffsetY = 0f
            }
        }
    }
    DisposableEffect(Unit) {
        val listener = object : OrientationEventListener(context) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                val rotation = when (orientation) {
                    in 45 until 135 -> Surface.ROTATION_270
                    in 135 until 225 -> Surface.ROTATION_180
                    in 225 until 315 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
                currentRotation = rotation
                imageCapture?.targetRotation = rotation
                videoCapture?.targetRotation = rotation
            }
        }
        if (listener.canDetectOrientation()) {
            listener.enable()
        }
        onDispose { listener.disable() }
    }

    // Build enriched camera descriptors using the active bound camera's live zoom range (overwrite, never widen)
    val effectiveDescriptors = remember(cameraDescriptors, boundBackZoomRange, boundFrontZoomRange) {
        cameraDescriptors.map { desc ->
            val overrideRange = when {
                desc.isDefaultForFacing && desc.facing == LensFacing.BACK -> boundBackZoomRange
                desc.isDefaultForFacing && desc.facing == LensFacing.FRONT -> boundFrontZoomRange
                else -> null
            }
            val validOverride = overrideRange?.takeIf {
                it.first.isFinite() && it.second.isFinite() && it.second > 0f && it.second >= it.first
            }
            if (validOverride != null) {
                desc.copy(
                    minZoomRatio = validOverride.first,
                    maxZoomRatio = validOverride.second
                )
            } else {
                desc
            }
        }
    }

    val defaultCameraDescriptor = remember(effectiveDescriptors, lensFacing) {
        CameraPolicy.selectDefaultCamera(lensFacing, effectiveDescriptors)
    }

    val presetOptions = remember(lensFacing, defaultCameraDescriptor, effectiveDescriptors) {
        CameraPolicy.buildLensPresetOptions(lensFacing, defaultCameraDescriptor, effectiveDescriptors)
    }

    val activePreset = remember(desiredDisplayZoom, activeLensTarget, presetOptions) {
        CameraPolicy.activePresetFor(desiredDisplayZoom, activeLensTarget, presetOptions)
    }

    val backLensTiers = remember(lensFacing, defaultCameraDescriptor, effectiveDescriptors) {
        if (lensFacing == LensFacing.BACK) {
            CameraPolicy.discoverBackLensTiers(defaultCameraDescriptor, effectiveDescriptors)
        } else {
            emptyList()
        }
    }

    fun applyContinuousZoom(requestedZoom: Float) {
        val resolution = CameraPolicy.resolveContinuousZoom(
            desiredDisplayZoom = requestedZoom,
            facing = lensFacing,
            currentLensTarget = activeLensTarget,
            defaultCamera = defaultCameraDescriptor,
            candidates = effectiveDescriptors
        )
        desiredDisplayZoom = resolution.displayZoom
        activeLensBaseZoom = resolution.nominalBaseZoom
        overflowDigitalScale = resolution.overflowDigitalScale
        if (resolution.requiresRebind) {
            if (isRecording) {
                feedbackMessage = "Stop recording to switch physical lens"
                return
            }
            isCameraSwitching = true
            pendingZoomRatio = resolution.hardwareZoomRatio
            activeLensTarget = resolution.lensTarget
        } else {
            boundCamera?.camera?.cameraControl?.setZoomRatio(resolution.hardwareZoomRatio)
            currentZoomRatio = resolution.hardwareZoomRatio
        }
    }

    val latestApplyZoom by rememberUpdatedState(::applyContinuousZoom)

    val baseExtensionResolution = remember(requestedExtension, cameraMode, supportedExtensions) {
        CameraPolicy.resolveExtension(requestedExtension, cameraMode, supportedExtensions)
    }

    val displayedExtensionResolution = remember(baseExtensionResolution, runtimeExtensionBindFailed) {
        if (runtimeExtensionBindFailed && baseExtensionResolution.isExtensionActive) {
            baseExtensionResolution.copy(
                effectiveOption = CameraExtensionOption.OFF,
                isExtensionActive = false,
                fallbackReason = ExtensionFallbackReason.MODE_NOT_SUPPORTED_ON_LENS,
                statusBadge = "${baseExtensionResolution.requestedOption.label} fallback • Standard"
            )
        } else {
            baseExtensionResolution
        }
    }

    // Async CameraX + ExtensionsManager binding (zero blocking .get() on main thread)
    LaunchedEffect(lensFacing, activeLensTarget, aspectRatio, requestedExtension, cameraMode) {
        val target = activeLensTarget
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val cameraProvider = try {
            ProcessCameraProvider.awaitInstance(context)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to obtain ProcessCameraProvider", t)
            feedbackMessage = "Unable to initialise camera"
            return@LaunchedEffect
        }
        cameraProviderRef = cameraProvider

        val extensionsManager: ExtensionsManager? = try {
            ExtensionsManager.getInstanceAsync(context, cameraProvider).awaitResult(mainExecutor)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "ExtensionsManager unavailable; continuing with standard camera", t)
            null
        }

        val availableInfos = cameraProvider.availableCameraInfos
        val defaultBackInfo = runCatching {
            CameraSelector.DEFAULT_BACK_CAMERA.filter(availableInfos).firstOrNull()
        }.getOrNull()
        val defaultFrontInfo = runCatching {
            CameraSelector.DEFAULT_FRONT_CAMERA.filter(availableInfos).firstOrNull()
        }.getOrNull()

        val idToInfo = LinkedHashMap<String, CameraInfo>(availableInfos.size)
        val descriptors = availableInfos.mapIndexed { index, info ->
            val id = readCameraId(info, index)
            idToInfo[id] = info
            val zoom = info.zoomState.value
            val facing = if (info.lensFacing == CameraSelector.LENS_FACING_FRONT) {
                LensFacing.FRONT
            } else {
                LensFacing.BACK
            }
            val isDefault = (info == defaultBackInfo) || (info == defaultFrontInfo)
            BackCameraDescriptor(
                id = id,
                facing = facing,
                isDefaultForFacing = isDefault,
                minFocalLengthMm = readMinFocalLengthMm(info),
                intrinsicZoomRatio = info.intrinsicZoomRatio,
                minZoomRatio = zoom?.minZoomRatio ?: 1.0f,
                maxZoomRatio = zoom?.maxZoomRatio ?: 1.0f
            )
        }
        cameraDescriptors = descriptors

        // Resolve base CameraSelector: always default to DEFAULT_BACK_CAMERA (1x) or DEFAULT_FRONT_CAMERA,
        // switching to a physical ultra-wide CameraInfo ONLY when explicitly selected via LensTarget.PhysicalCamera.
        val baseSelector = when (target) {
            LensTarget.DefaultBack -> CameraSelector.DEFAULT_BACK_CAMERA
            LensTarget.DefaultFront -> CameraSelector.DEFAULT_FRONT_CAMERA
            is LensTarget.PhysicalCamera -> {
                val physicalInfo = idToInfo[target.candidateId]
                physicalInfo?.cameraSelector ?: CameraSelector.DEFAULT_BACK_CAMERA
            }
        }

        val supportedForLens = if (extensionsManager != null) {
            buildSet {
                listOf(
                    CameraExtensionOption.AUTO,
                    CameraExtensionOption.HDR,
                    CameraExtensionOption.NIGHT
                ).forEach { option ->
                    val available = runCatching {
                        extensionsManager.isExtensionAvailable(baseSelector, option.toCameraXExtensionMode())
                    }.getOrDefault(false)
                    if (available) add(option)
                }
            }
        } else {
            emptySet()
        }
        supportedExtensions = supportedForLens
        runtimeExtensionBindFailed = false

        val extResolution = CameraPolicy.resolveExtension(requestedExtension, cameraMode, supportedForLens)
        val effectiveSelector = if (
            cameraMode == CameraMode.PHOTO &&
            extResolution.isExtensionActive &&
            extensionsManager != null
        ) {
            runCatching {
                extensionsManager.getExtensionEnabledCameraSelector(
                    baseSelector,
                    extResolution.effectiveOption.toCameraXExtensionMode()
                )
            }.getOrElse {
                runtimeExtensionBindFailed = true
                baseSelector
            }
        } else {
            baseSelector
        }

        val qualityConfig = CameraPolicy.resolveCaptureQualityConfig(aspectRatio)
        val previewAspect = if (cameraMode == CameraMode.VIDEO) {
            AspectRatio.RATIO_16_9
        } else {
            qualityConfig.aspectRatio.toCameraXAspectRatio()
        }

        val previewResSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(
                AspectRatioStrategy(previewAspect, AspectRatioStrategy.FALLBACK_RULE_AUTO)
            )
            .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
            .build()

        val captureResSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(
                AspectRatioStrategy(
                    qualityConfig.aspectRatio.toCameraXAspectRatio(),
                    AspectRatioStrategy.FALLBACK_RULE_AUTO
                )
            )
            .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
            .build()

        val useCaseKey = Triple(cameraMode, aspectRatio, requestedExtension)
        val reusable = cachedPreview != null && cachedUseCaseKey == useCaseKey
        val preview: Preview
        val newImageCapture: ImageCapture
        val newVideoCapture: VideoCapture<Recorder>
        val qrAnalysis: ImageAnalysis
        if (reusable) {
            preview = cachedPreview!!
            newImageCapture = cachedImageCapture!!
            newVideoCapture = cachedVideoCapture!!
            qrAnalysis = cachedQrAnalysis!!
        } else {
        preview = Preview.Builder()
            .setResolutionSelector(previewResSelector)
            .build()
            .also { it.surfaceProvider = previewView.surfaceProvider }

        newImageCapture = ImageCapture.Builder()
            .setResolutionSelector(captureResSelector)
            .setCaptureMode(
                if (qualityConfig.maximizeImageQuality) {
                    ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
                } else {
                    ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
                }
            )
            .setJpegQuality(qualityConfig.jpegQuality)
            .setFlashMode(flashSetting.toImageCaptureFlashMode())
            .setTargetRotation(currentRotation)
            .build()

        val recorder = Recorder.Builder()
            .setQualitySelector(
                QualitySelector.from(
                    Quality.HIGHEST,
                    FallbackStrategy.lowerQualityOrHigherThan(Quality.HIGHEST)
                )
            )
            .build()
        newVideoCapture = VideoCapture.withOutput(recorder).apply {
            targetRotation = currentRotation
        }

        // Auto QR detection on the live preview (throttled, silent when nothing is found)
        val qrReader = MultiFormatReader().apply {
            setHints(
                mapOf(
                    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                    DecodeHintType.TRY_HARDER to true
                )
            )
        }
        var lastQrAnalysisAt = 0L
        qrAnalysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setTargetRotation(currentRotation)
            .build()
        qrAnalysis.setAnalyzer(cameraExecutor) { image ->
            try {
                val now = System.currentTimeMillis()
                if (now - lastQrAnalysisAt < 500L) return@setAnalyzer
                lastQrAnalysisAt = now
                val plane = image.planes[0]
                val buffer = plane.buffer
                val bytes = ByteArray(buffer.remaining())
                buffer.get(bytes)
                val width = image.width
                val height = image.height
                val rowStride = plane.rowStride
                val pixelStride = plane.pixelStride
                var source = if (pixelStride == 1 && rowStride >= width && bytes.size >= rowStride * (height - 1) + width) {
                    PlanarYUVLuminanceSource(bytes, rowStride, height, 0, 0, width, height, false)
                } else {
                    val packed = ByteArray(width * height)
                    for (y in 0 until height) {
                        val rowOffset = y * rowStride
                        for (x in 0 until width) {
                            val idx = rowOffset + x * pixelStride
                            if (idx < bytes.size) {
                                packed[y * width + x] = bytes[idx]
                            }
                        }
                    }
                    PlanarYUVLuminanceSource(packed, width, height, 0, 0, width, height, false)
                }
                var text: String? = null
                for (attempt in 0 until 4) {
                    text = runCatching {
                        qrReader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))?.text
                    }.getOrNull()
                    if (!text.isNullOrBlank()) break
                    qrReader.reset()
                    source = source.rotateCounterClockwise() as PlanarYUVLuminanceSource
                }
                if (!text.isNullOrBlank()) {
                    val detected = text
                    mainExecutor.execute {
                        val nowMs = System.currentTimeMillis()
                        if (detected != lastQrSeen || nowMs - lastQrSeenAt > 30_000L) {
                            lastQrSeen = detected
                            lastQrSeenAt = nowMs
                            qrPrompt = detected
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    }
                }
            } catch (_: Exception) {
                // No code in this frame
            } finally {
                qrReader.reset()
                image.close()
            }
        }

        cachedUseCaseKey = useCaseKey
        cachedPreview = preview
        cachedImageCapture = newImageCapture
        cachedVideoCapture = newVideoCapture
        cachedQrAnalysis = qrAnalysis
        }

        // Clear use-case & camera references before rebinding
        imageCapture = null
        videoCapture = null
        boundCamera = null

        fun bindWithSelector(selector: CameraSelector): Camera {
            cameraProvider.unbindAll()
            return if (cameraMode == CameraMode.PHOTO) {
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    selector,
                    preview,
                    newImageCapture,
                    qrAnalysis
                )
            } else {
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    selector,
                    preview,
                    newVideoCapture
                )
            }
        }

        val newCamera = try {
            bindWithSelector(effectiveSelector)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (effectiveSelector !== baseSelector) {
                Log.w(TAG, "Extension bind failed; falling back to base camera selector", e)
                runtimeExtensionBindFailed = true
                try {
                    bindWithSelector(baseSelector)
                } catch (e2: CancellationException) {
                    throw e2
                } catch (e2: Exception) {
                    Log.e(TAG, "Fallback use case binding failed", e2)
                    feedbackMessage = "Unable to bind camera preview"
                    null
                }
            } else {
                Log.e(TAG, "Use case binding failed", e)
                feedbackMessage = "Unable to bind camera preview"
                null
            }
        }

        if (newCamera != null) {
            imageCapture = if (cameraMode == CameraMode.PHOTO) newImageCapture else null
            videoCapture = if (cameraMode == CameraMode.VIDEO) newVideoCapture else null
            boundCamera = BoundCamera(newCamera, target)
            if (isCameraSwitching) {
                coroutineScope.launch {
                    delay(140)
                    isCameraSwitching = false
                }
            }
            exposureIndex = 0f
            newCamera.cameraControl.enableTorch(
                CameraPolicy.shouldEnableVideoTorch(cameraMode, flashSetting)
            )

            val initialZoomState = newCamera.cameraInfo.zoomState.value
            val initialRangeValid = initialZoomState != null &&
                initialZoomState.minZoomRatio.isFinite() &&
                initialZoomState.maxZoomRatio.isFinite() &&
                initialZoomState.maxZoomRatio > 0f &&
                initialZoomState.minZoomRatio <= initialZoomState.maxZoomRatio

            if (initialRangeValid && initialZoomState != null) {
                minZoomRatio = initialZoomState.minZoomRatio
                maxZoomRatio = initialZoomState.maxZoomRatio
                when (target) {
                    LensTarget.DefaultBack -> {
                        boundBackZoomRange = initialZoomState.minZoomRatio to initialZoomState.maxZoomRatio
                    }
                    LensTarget.DefaultFront -> {
                        boundFrontZoomRange = initialZoomState.minZoomRatio to initialZoomState.maxZoomRatio
                    }
                    is LensTarget.PhysicalCamera -> Unit
                }
                val targetZoom = pendingZoomRatio
                if (targetZoom != null) {
                    val clamped = if (targetZoom.isFinite()) {
                        targetZoom.coerceIn(initialZoomState.minZoomRatio, initialZoomState.maxZoomRatio)
                    } else {
                        1.0f.coerceIn(initialZoomState.minZoomRatio, initialZoomState.maxZoomRatio)
                    }
                    pendingZoomRatio = null
                    newCamera.cameraControl.setZoomRatio(clamped)
                    currentZoomRatio = clamped
                } else if (initialZoomState.zoomRatio.isFinite()) {
                    currentZoomRatio = initialZoomState.zoomRatio
                }
            } else {
                minZoomRatio = 1f
                maxZoomRatio = 1f
                when (target) {
                    LensTarget.DefaultBack -> boundBackZoomRange = null
                    LensTarget.DefaultFront -> boundFrontZoomRange = null
                    is LensTarget.PhysicalCamera -> Unit
                }
                // If initialZoomState is null, keep pendingZoomRatio for DisposableEffect's first emission
            }
        } else {
            imageCapture = null
            videoCapture = null
            boundCamera = null
            minZoomRatio = 1f
            maxZoomRatio = 1f
            pendingZoomRatio = null
        }
    }

    LaunchedEffect(flashSetting, cameraMode, imageCapture, boundCamera) {
        if (cameraMode == CameraMode.PHOTO) {
            imageCapture?.flashMode = flashSetting.toImageCaptureFlashMode()
            boundCamera?.camera?.cameraControl?.enableTorch(false)
        } else {
            boundCamera?.camera?.cameraControl?.enableTorch(
                CameraPolicy.shouldEnableVideoTorch(cameraMode, flashSetting)
            )
        }
    }

    LaunchedEffect(exposureIndex, boundCamera) {
        boundCamera?.camera?.cameraControl?.setExposureCompensationIndex(exposureIndex.toInt())
    }

    // Timer Logic
    LaunchedEffect(isTimerRunning) {
        if (isTimerRunning) {
            remainingTimerSeconds = timerSeconds
            while (remainingTimerSeconds > 0) {
                delay(1000)
                remainingTimerSeconds--
            }
            isTimerRunning = false
            if (cameraMode == CameraMode.PHOTO) {
                imageCapture?.let { capture ->
                    if (!isSavingPhoto) {
                        isSavingPhoto = true
                        isCapturing = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        takePhoto(
                            context = context,
                            imageCapture = capture,
                            executor = cameraExecutor,
                            digitalCropFactor = overflowDigitalScale,
                            onPhotoSaved = { uri ->
                                isSavingPhoto = false
                                lastCapturedUri = uri
                                prefs.edit { putString(KEY_LAST_URI, uri.toString()) }
                            },
                            onError = { msg ->
                                isSavingPhoto = false
                                feedbackMessage = msg
                            }
                        )
                    }
                }
            }
        }
    }

    // Video Duration Logic
    LaunchedEffect(isRecording) {
        if (isRecording) {
            recordingDurationMillis = 0L
            while (isRecording) {
                delay(1000)
                recordingDurationMillis += 1000
            }
        }
    }

    // Clear camera switch fade overlay promptly as soon as the PreviewView begins streaming
    DisposableEffect(previewView, lifecycleOwner) {
        val streamObserver = Observer<PreviewView.StreamState> { state ->
            if (state == PreviewView.StreamState.STREAMING && isCameraSwitching) {
                isCameraSwitching = false
            }
        }
        previewView.previewStreamState.observe(lifecycleOwner, streamObserver)
        onDispose {
            previewView.previewStreamState.removeObserver(streamObserver)
        }
    }

    // Keep latest camera reference for touch listeners attached once in AndroidView.factory
    val latestBoundCamera by rememberUpdatedState(boundCamera)
    val latestPreviewView by rememberUpdatedState(previewView)
    val latestDisplayZoom by rememberUpdatedState(desiredDisplayZoom)

    Box(modifier = Modifier.fillMaxSize().clipToBounds()) {
        AndroidView(
            factory = { ctx ->
                var sawMultiTouch = false
                val scaleDetector = ScaleGestureDetector(
                    ctx,
                    object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                        override fun onScale(detector: ScaleGestureDetector): Boolean {
                            val factor = detector.scaleFactor
                            if (!factor.isFinite()) return false
                            latestApplyZoom(latestDisplayZoom * factor)
                            return true
                        }
                    }
                )
                val tapDetector = GestureDetector(
                    ctx,
                    object : GestureDetector.SimpleOnGestureListener() {
                        override fun onDown(e: MotionEvent): Boolean = true

                        override fun onSingleTapUp(e: MotionEvent): Boolean {
                            if (sawMultiTouch || scaleDetector.isInProgress) return false
                            val cam = latestBoundCamera?.camera ?: return false
                            focusRingPos = Offset(e.x, e.y)
                            showExposureSlider = true
                            val point = latestPreviewView.meteringPointFactory.createPoint(e.x, e.y)
                            val action = FocusMeteringAction.Builder(point).build()
                            cam.cameraControl.startFocusAndMetering(action)
                            return true
                        }
                    }
                )
                previewView.apply {
                    setOnTouchListener { view, event ->
                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN -> {
                                sawMultiTouch = event.pointerCount > 1
                            }
                            MotionEvent.ACTION_POINTER_DOWN -> {
                                sawMultiTouch = true
                            }
                        }
                        scaleDetector.onTouchEvent(event)
                        val tapped = !sawMultiTouch &&
                            !scaleDetector.isInProgress &&
                            tapDetector.onTouchEvent(event)
                        if (tapped && event.actionMasked == MotionEvent.ACTION_UP) {
                            view.performClick()
                        }
                        if (event.actionMasked == MotionEvent.ACTION_UP ||
                            event.actionMasked == MotionEvent.ACTION_CANCEL
                        ) {
                            sawMultiTouch = false
                        }
                        true
                    }
                }
            },
            update = {},
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = animatedDigitalScale
                    scaleY = animatedDigitalScale
                    translationX = stabOffsetX
                    translationY = stabOffsetY
                }
        )

        // Tap-to-focus visual ring
        val focusRingColor = MaterialTheme.colorScheme.primary
        focusRingPos?.let { pos ->
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    color = focusRingColor,
                    radius = 22.dp.toPx(),
                    center = pos,
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }
        }

        // Smooth fade mask while front/back or physical lens switch is rebinding
        if (switchOverlayAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = switchOverlayAlpha * 0.92f))
            )
        }

        if (isGridVisible) {
            RuleOfThirdsGrid()
        }

        // Countdown Overlay
        if (isTimerRunning && remainingTimerSeconds > 0) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = remainingTimerSeconds.toString(),
                    color = Color.White,
                    fontSize = 120.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Video Duration Overlay
        if (isRecording) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 72.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                val minutes = recordingDurationMillis / 60000
                val seconds = (recordingDurationMillis % 60000) / 1000
                Text(
                    text = String.format(Locale.UK, "%02d:%02d", minutes, seconds),
                    color = Color.Red,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.5f), StuffRadii.smallShape)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        // Sensor-rotation layout: the control cluster turns with the device so the shutter
        // and top controls stay under the same hands in landscape.
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val landscape = currentRotation == Surface.ROTATION_90 || currentRotation == Surface.ROTATION_270
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .then(if (landscape) Modifier.width(maxHeight).height(maxWidth) else Modifier.fillMaxSize())
                    .graphicsLayer { rotationZ = clusterRotationDeg }
            ) {
        // Exposure Slider (Vertical on the right, only while focusing)
        if (showExposureSlider) Box(
            modifier = Modifier
                .fillMaxHeight()
                .align(Alignment.CenterEnd)
                .padding(end = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            val exposureRange = boundCamera?.camera?.cameraInfo?.exposureState?.exposureCompensationRange
            if (exposureRange != null && exposureRange.lower != exposureRange.upper) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(StuffRadii.mediumShape)
                        .background(Color.Black.copy(alpha = 0.38f))
                        .padding(horizontal = 4.dp, vertical = 8.dp)
                ) {
                    Text("Exp", color = Color.White, style = MaterialTheme.typography.labelSmall)
                    Box(
                        modifier = Modifier
                            .width(32.dp)
                            .height(128.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Slider(
                            value = exposureIndex,
                            onValueChange = { exposureIndex = it },
                            valueRange = exposureRange.lower.toFloat()..exposureRange.upper.toFloat(),
                            modifier = Modifier
                                .width(128.dp)
                                .height(32.dp)
                                .graphicsLayer(rotationZ = -90f)
                        )
                    }
                }
            }
        }

        // Top Controls (Flash, Extension Bar, Aspect Ratio, Timer, Grid)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 12.dp, start = 16.dp, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Flash
                IconButton(
                    onClick = { flashSetting = CameraPolicy.nextFlashSetting(flashSetting) },
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.35f), CircleShape)
                ) {
                    val icon = when (flashSetting) {
                        FlashSetting.ON -> Icons.Rounded.FlashOn
                        FlashSetting.OFF -> Icons.Rounded.FlashOff
                        FlashSetting.AUTO -> Icons.Rounded.FlashAuto
                    }
                    Icon(icon, contentDescription = "Flash Mode", tint = Color.White, modifier = Modifier.rotate(uiIconRotationDeg))
                }

                // Hardware-detected MP Mode Pill (e.g., 12MP / 50MP; digital zoom works in all MP modes)
                if (cameraMode == CameraMode.PHOTO && availableMpTiers.size > 1) {
                    Button(
                        onClick = {
                            if (!isRecording) {
                                selectedMpIndex = (selectedMpIndex + 1) % availableMpTiers.size
                                feedbackMessage = "${availableMpTiers[selectedMpIndex]}MP mode"
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selectedMpIndex > 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
                            else Color.Black.copy(alpha = 0.38f)
                        ),
                        shape = StuffRadii.mediumShape,
                        modifier = Modifier.height(40.dp)
                    ) {
                        Text(
                            text = "${selectedMpLabel}MP",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.rotate(uiIconRotationDeg)
                        )
                    }
                }

                // Aspect Ratio (guarded against mid-recording unbind; fixed to 16:9 in Video mode)
                Button(
                    onClick = {
                        if (!isRecording && cameraMode == CameraMode.PHOTO) {
                            aspectRatio = CameraPolicy.nextAspectRatio(aspectRatio)
                        }
                    },
                    enabled = !isRecording && cameraMode == CameraMode.PHOTO,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Black.copy(alpha = 0.35f),
                        disabledContainerColor = Color.Black.copy(alpha = 0.25f)
                    ),
                    shape = StuffRadii.mediumShape,
                    modifier = Modifier.height(40.dp)
                ) {
                    Text(
                        text = if (cameraMode == CameraMode.VIDEO) {
                            CameraAspectRatio.RATIO_16_9.label
                        } else {
                            aspectRatio.label
                        },
                        color = if (cameraMode == CameraMode.VIDEO) {
                            Color.White.copy(alpha = 0.6f)
                        } else {
                            Color.White
                        }
                    )
                }

                // Timer
                IconButton(
                    onClick = {
                        if (!isTimerRunning) {
                            timerSeconds = CameraPolicy.nextTimerSeconds(timerSeconds)
                        }
                    },
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.35f), CircleShape)
                ) {
                    val icon = when (timerSeconds) {
                        3 -> Icons.Rounded.Timer3
                        10 -> Icons.Rounded.Timer10
                        else -> Icons.Rounded.TimerOff
                    }
                    Icon(icon, contentDescription = "Timer", tint = Color.White)
                }

                // Grid
                IconButton(
                    onClick = { isGridVisible = !isGridVisible },
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.35f), CircleShape)
                ) {
                    Icon(
                        if (isGridVisible) Icons.Rounded.Grid3x3 else Icons.Rounded.GridOff,
                        contentDescription = "Grid",
                        tint = Color.White
                    )
                }
            }

            ExtensionSelectorBar(
                requestedOption = requestedExtension,
                resolution = displayedExtensionResolution,
                supportedOptions = supportedExtensions,
                cameraMode = cameraMode,
                enabled = !isRecording,
                onSelectOption = { option ->
                    if (!isRecording) {
                        requestedExtension = option
                        val previewRes = CameraPolicy.resolveExtension(option, cameraMode, supportedExtensions)
                        if (previewRes.fallbackReason == ExtensionFallbackReason.MODE_NOT_SUPPORTED_ON_LENS) {
                            feedbackMessage = "${option.label} is not supported on this lens"
                        }
                    }
                }
            )

            if (cameraMode == CameraMode.VIDEO) {
                MicStatusPill(
                    hasMicAccess = hasMicAccess,
                    enabled = !isRecording,
                    onClick = {
                        if (!isRecording && !hasMicAccess) {
                            val osGranted = StuffPermissionBroker.isOsGranted(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            )
                            val stuffDecision = StuffHubPrefs.getPermissionDecision(
                                context,
                                MINI_APP_ID,
                                StuffPermissionGroup.MICROPHONE
                            )
                            val rationale = activity?.let {
                                ActivityCompat.shouldShowRequestPermissionRationale(
                                    it,
                                    Manifest.permission.RECORD_AUDIO
                                )
                            } == true
                            if (hasAttemptedMicOsPrompt &&
                                !osGranted &&
                                !rationale &&
                                stuffDecision != InternalPermissionDecision.DENY
                            ) {
                                openAppSettings(context)
                            } else {
                                micPromptPending = true
                                micPromptPaused = false
                                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    }
                )
            }

            feedbackMessage?.let { msg ->
                Text(
                    text = msg,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.7f), StuffRadii.mediumShape)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        // Bottom Controls
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 24.dp, start = 24.dp, end = 24.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // Liquid Glass Mode Toggle (Photo | Video | Documents; QR is auto-detected)
                com.yilai.stuff.core.StuffLiquidGlassSurface(
                    shape = StuffRadii.largeShape,
                    variant = com.yilai.stuff.core.StuffGlassVariant.CLEAR
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(
                            onClick = { if (!isRecording) cameraMode = CameraMode.PHOTO },
                            modifier = Modifier.background(
                                if (cameraMode == CameraMode.PHOTO) Color.White.copy(alpha = 0.24f) else Color.Transparent,
                                CircleShape
                            )
                        ) {
                            Icon(
                                Icons.Rounded.PhotoCamera,
                                "Photo Mode",
                                tint = if (cameraMode == CameraMode.PHOTO) Color.White else Color.White.copy(alpha = 0.6f),
                                modifier = Modifier.rotate(uiIconRotationDeg)
                            )
                        }
                        IconButton(
                            onClick = {
                                if (!isRecording) {
                                    isTimerRunning = false
                                    cameraMode = CameraMode.VIDEO
                                    if (!hasMicAccess && !micPromptedThisSession) {
                                        micPromptedThisSession = true
                                        micPromptPending = true
                                        micPromptPaused = false
                                        micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            },
                            modifier = Modifier.background(
                                if (cameraMode == CameraMode.VIDEO) Color.White.copy(alpha = 0.24f) else Color.Transparent,
                                CircleShape
                            )
                        ) {
                            Icon(
                                Icons.Rounded.Videocam,
                                "Video Mode",
                                tint = if (cameraMode == CameraMode.VIDEO) Color.White else Color.White.copy(alpha = 0.6f),
                                modifier = Modifier.rotate(uiIconRotationDeg)
                            )
                        }
                        IconButton(
                            onClick = { if (!isRecording) onOpenScanner() }
                        ) {
                            Icon(
                                Icons.Rounded.Description,
                                "Scan documents",
                                tint = Color.White.copy(alpha = 0.8f),
                                modifier = Modifier.rotate(uiIconRotationDeg)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 0.6x / 1x / 2x Lens/Zoom Pill Switcher
                LensSwitcherPills(
                    options = presetOptions,
                    activePreset = activePreset,
                    enabled = !isRecording || activeLensTarget !is LensTarget.PhysicalCamera,
                    onSelectPreset = { option ->
                        val resolution = CameraPolicy.resolvePresetSelection(
                            requestedPreset = option.preset,
                            currentPreset = activePreset ?: LensPreset.WIDE_1X,
                            currentLensTarget = activeLensTarget,
                            currentZoomRatio = currentZoomRatio,
                            facing = lensFacing,
                            defaultCamera = defaultCameraDescriptor,
                            candidates = effectiveDescriptors
                        )
                        if (!resolution.applied) {
                            feedbackMessage = resolution.feedbackMessage
                            return@LensSwitcherPills
                        }
                        if (resolution.requiresRebind) {
                            if (isRecording) {
                                feedbackMessage = "Stop recording to switch physical lens"
                                return@LensSwitcherPills
                            }
                            isCameraSwitching = true
                            desiredDisplayZoom = option.preset.nominalZoomRatio
                            activeLensBaseZoom = if (option.lensTarget is LensTarget.PhysicalCamera) 0.6f else 1.0f
                            overflowDigitalScale = 1f
                            pendingZoomRatio = resolution.targetZoomRatio
                            activeLensTarget = resolution.lensTarget
                        } else {
                            desiredDisplayZoom = CameraPolicy.quantizeZoom(
                                resolution.targetZoomRatio,
                                minZoom = minZoomRatio.coerceAtLeast(0.6f),
                                maxZoom = 100.0f
                            )
                            activeLensBaseZoom = 1.0f
                            overflowDigitalScale = 1f
                            val liveZoom = boundCamera?.camera?.cameraInfo?.zoomState?.value
                            val liveRangeValid = liveZoom != null &&
                                liveZoom.minZoomRatio.isFinite() &&
                                liveZoom.maxZoomRatio.isFinite() &&
                                liveZoom.minZoomRatio <= liveZoom.maxZoomRatio
                            val clamped = if (liveRangeValid && liveZoom != null) {
                                if (resolution.targetZoomRatio.isFinite()) {
                                    resolution.targetZoomRatio.coerceIn(liveZoom.minZoomRatio, liveZoom.maxZoomRatio)
                                } else {
                                    1.0f.coerceIn(liveZoom.minZoomRatio, liveZoom.maxZoomRatio)
                                }
                            } else {
                                1.0f
                            }
                            boundCamera?.camera?.cameraControl?.setZoomRatio(clamped)
                            if (resolution.feedbackMessage != null) {
                                feedbackMessage = resolution.feedbackMessage
                            }
                        }
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Interactive Hold-and-Drag Zoom Scrubber (0.6x to 100.0x in 0.1x steps)
                HoldDragZoomControl(
                    displayZoom = desiredDisplayZoom,
                    minZoom = if (lensFacing == LensFacing.BACK &&
                        backLensTiers.any { it.nominalZoom < 1.0f }
                    ) 0.6f else 1.0f,
                    maxZoom = 100.0f,
                    lensStopZooms = backLensTiers.map { it.nominalZoom }.ifEmpty { listOf(1.0f) },
                    onZoomChange = { nextZoom -> applyContinuousZoom(nextZoom) }
                )

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Last Photo Thumbnail
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.3f))
                            .border(
                                width = if (lastCapturedUri != null) 2.dp else 1.dp,
                                color = Color.White.copy(alpha = if (lastCapturedUri != null) 1f else 0.35f),
                                shape = CircleShape
                            )
                            .clickable(enabled = lastCapturedUri != null) {
                                lastCapturedUri?.let { uri ->
                                    StuffHandoffs.openInPhotos(context, uri)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (lastCapturedUri != null) {
                            AsyncImage(
                                model = lastCapturedUri,
                                contentDescription = "Last Capture",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Icon(
                                Icons.Rounded.PhotoLibrary,
                                contentDescription = "No recent photos",
                                tint = Color.White.copy(alpha = 0.7f),
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    // Shutter / Record Button
                    Button(
                        onClick = {
                            if (cameraMode == CameraMode.PHOTO) {
                                if (isTimerRunning) {
                                    isTimerRunning = false
                                    remainingTimerSeconds = 0
                                } else if (timerSeconds > 0) {
                                    if (!isSavingPhoto) isTimerRunning = true
                                } else {
                                    imageCapture?.let { capture ->
                                        if (!isSavingPhoto) {
                                            isSavingPhoto = true
                                            isCapturing = true
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            takePhoto(
                                                context = context,
                                                imageCapture = capture,
                                                executor = cameraExecutor,
                                                digitalCropFactor = overflowDigitalScale,
                                                onPhotoSaved = { uri ->
                                                    isSavingPhoto = false
                                                    lastCapturedUri = uri
                                                    prefs.edit { putString(KEY_LAST_URI, uri.toString()) }
                                                },
                                                onError = { msg ->
                                                    isSavingPhoto = false
                                                    feedbackMessage = msg
                                                }
                                            )
                                        }
                                    }
                                }
                            } else {
                                if (isFinalizing) return@Button
                                if (isRecording) {
                                    isFinalizing = true
                                    recording?.stop()
                                } else {
                                    videoCapture?.let { vc ->
                                        isRecording = true
                                        isFinalizing = false
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        recording = startRecording(
                                            context = context,
                                            videoCapture = vc,
                                            executor = cameraExecutor,
                                            allowAudio = hasMicAccess,
                                            onVideoSaved = { uri ->
                                                lastCapturedUri = uri
                                                prefs.edit { putString(KEY_LAST_URI, uri.toString()) }
                                                recording = null
                                                isRecording = false
                                                isFinalizing = false
                                            },
                                            onRecordingError = { message ->
                                                recording = null
                                                isRecording = false
                                                isFinalizing = false
                                                feedbackMessage = message
                                            }
                                        )
                                    }
                                }
                            }
                        },
                        enabled = !isFinalizing,
                        modifier = Modifier
                            .size(80.dp)
                            .semantics {
                                contentDescription = when {
                                    cameraMode == CameraMode.VIDEO && isFinalizing -> "Saving video"
                                    cameraMode == CameraMode.VIDEO && isRecording -> "Stop recording"
                                    cameraMode == CameraMode.VIDEO -> "Start recording"
                                    isTimerRunning -> "Cancel timer"
                                    else -> "Take photo"
                                }
                            },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (cameraMode == CameraMode.VIDEO && isRecording) {
                                Color.Red
                            } else {
                                Color.White.copy(alpha = 0.85f)
                            }
                        ),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 8.dp)
                    ) { }

                    // Camera Switch Button (fades smoothly & resets zoom/lens cleanly)
                    IconButton(
                        onClick = {
                            if (!isRecording && !isCameraSwitching) {
                                coroutineScope.launch {
                                    isCameraSwitching = true
                                    delay(110)
                                    val nextFacing = if (lensFacing == LensFacing.BACK) {
                                        LensFacing.FRONT
                                    } else {
                                        LensFacing.BACK
                                    }
                                    val reset = CameraPolicy.resetForLensFacing(nextFacing)
                                    lensFacing = nextFacing
                                    activeLensTarget = reset.lensTarget
                                    pendingZoomRatio = reset.targetZoomRatio
                                    desiredDisplayZoom = reset.targetZoomRatio
                                    activeLensBaseZoom = 1.0f
                                    overflowDigitalScale = 1.0f
                                    currentZoomRatio = reset.targetZoomRatio
                                    minZoomRatio = 1f
                                    maxZoomRatio = 1f
                                    when (reset.lensTarget) {
                                        LensTarget.DefaultBack -> boundBackZoomRange = null
                                        LensTarget.DefaultFront -> boundFrontZoomRange = null
                                        is LensTarget.PhysicalCamera -> Unit
                                    }
                                }
                            }
                        },
                        modifier = Modifier
                            .size(64.dp)
                            .background(Color.Black.copy(alpha = 0.35f), CircleShape)
                    ) {
                        Icon(
                            Icons.Rounded.FlipCameraAndroid,
                            contentDescription = "Switch Camera",
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            }
        }
            }
        }

        // Auto-detected QR prompt: action depends on what the code contains
        var pendingThemeCode by remember { mutableStateOf<String?>(null) }
        qrPrompt?.let { code ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 64.dp, start = 24.dp, end = 24.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                androidx.compose.material3.Surface(
                    shape = StuffRadii.mediumShape,
                    color = Color.Black.copy(alpha = 0.72f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.QrCodeScanner,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(Modifier.weight(1f, fill = false)) {
                            Text(
                                qrPromptTitle(code),
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                code.take(80),
                                color = Color.White.copy(alpha = 0.7f),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(onClick = {
                            if (com.yilai.stuff.core.StuffProfileSync.inspectSharedCode(code) != null) {
                                pendingThemeCode = code
                            } else {
                                handleQrAction(context, code)
                            }
                            qrPrompt = null
                        }) { Text(qrPromptAction(code)) }
                        IconButton(
                            onClick = { qrPrompt = null },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Dismiss",
                                tint = Color.White.copy(alpha = 0.8f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
        pendingThemeCode?.let { code ->
            val preview = remember(code) { com.yilai.stuff.core.StuffProfileSync.inspectSharedCode(code) }
            if (preview != null) {
                com.yilai.stuff.core.StuffPopup(
                    onDismissRequest = { pendingThemeCode = null },
                    title = "Apply Stuff theme?",
                    message = "Updates your Stuff appearance settings to match this shared theme.",
                    primaryLabel = "Apply theme",
                    onPrimaryClick = {
                        val applied = com.yilai.stuff.core.StuffProfileSync.applySharedCode(context, code)
                        android.widget.Toast.makeText(
                            context,
                            if (applied) "Theme applied" else "Invalid theme code",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                        pendingThemeCode = null
                    },
                    secondaryLabel = "Cancel",
                    onSecondaryClick = { pendingThemeCode = null },
                ) {
                    preview.summaryLines().forEach { line ->
                        Text(line, style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else {
                pendingThemeCode = null
            }
        }

        // Shutter fade-to-black overlay
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = flashAlpha))
        )
    }
}

private fun detectHardwareMpTiers(context: Context): List<Int> {
    return runCatching {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return@runCatching listOf(12)
        var maxMp = 12
        for (id in cm.cameraIdList) {
            val chars = cm.getCameraCharacteristics(id)
            if (chars.get(CameraCharacteristics.LENS_FACING) != CameraCharacteristics.LENS_FACING_BACK) continue
            val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: continue
            val normalSizes = map.getOutputSizes(ImageFormat.JPEG)?.toList().orEmpty()
            val highResSizes = map.getHighResolutionOutputSizes(ImageFormat.JPEG)?.toList().orEmpty()
            (normalSizes + highResSizes).forEach { sz ->
                val mp = ((sz.width.toLong() * sz.height.toLong()) / 1_000_000L).toInt()
                if (mp > maxMp) maxMp = mp
            }
        }
        if (maxMp >= 24) listOf(12, maxMp) else listOf(maxMp.coerceAtLeast(12))
    }.getOrDefault(listOf(12))
}

private fun takePhoto(
    context: Context,
    imageCapture: ImageCapture,
    executor: ExecutorService,
    digitalCropFactor: Float = 1f,
    onPhotoSaved: (Uri) -> Unit,
    onError: (String) -> Unit = {}
) {
    val name = SimpleDateFormat("yyyy-MM-dd-HH-mm-ss-SSS", Locale.US)
        .format(System.currentTimeMillis())
    val contentValues = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/CameraApp")
    }

    val outputOptions = ImageCapture.OutputFileOptions
        .Builder(
            context.contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            contentValues
        )
        .build()

    imageCapture.takePicture(
        outputOptions,
        executor,
        object : ImageCapture.OnImageSavedCallback {
            override fun onError(exc: ImageCaptureException) {
                Log.e(TAG, "Photo capture failed: ${exc.message}", exc)
                ContextCompat.getMainExecutor(context).execute {
                    android.widget.Toast.makeText(context, "Photo capture failed", android.widget.Toast.LENGTH_SHORT).show()
                    onError("Photo capture failed")
                }
            }

            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                val savedUri = output.savedUri
                if (savedUri != null && digitalCropFactor > 1.03f) {
                    applyDigitalZoomCrop(context, savedUri, digitalCropFactor)
                }
                ContextCompat.getMainExecutor(context).execute {
                    savedUri?.let(onPhotoSaved) ?: onError("Photo capture failed")
                }
            }
        }
    )
}

private fun applyDigitalZoomCrop(context: Context, uri: Uri, cropFactor: Float) {
    runCatching {
        val orientation = context.contentResolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL

        val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream)
        } ?: return

        val matrix = Matrix().apply {
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
            }
        }
        val oriented = if (orientation != ExifInterface.ORIENTATION_NORMAL) {
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        } else raw

        val cropW = (oriented.width / cropFactor).toInt().coerceIn(64, oriented.width)
        val cropH = (oriented.height / cropFactor).toInt().coerceIn(64, oriented.height)
        val x = ((oriented.width - cropW) / 2).coerceAtLeast(0)
        val y = ((oriented.height - cropH) / 2).coerceAtLeast(0)
        val cropped = Bitmap.createBitmap(oriented, x, y, cropW, cropH)

        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            cropped.compress(Bitmap.CompressFormat.JPEG, 94, out)
        }
    }
}

private fun startRecording(
    context: Context,
    videoCapture: VideoCapture<Recorder>,
    executor: ExecutorService,
    allowAudio: Boolean,
    onVideoSaved: (Uri) -> Unit,
    onRecordingError: (String) -> Unit
): Recording {
    val name = SimpleDateFormat("yyyy-MM-dd-HH-mm-ss-SSS", Locale.US)
        .format(System.currentTimeMillis())
    val contentValues = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
        put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/CameraApp")
    }

    val mediaStoreOutputOptions = MediaStoreOutputOptions
        .Builder(context.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
        .setContentValues(contentValues)
        .build()

    val osMicGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED
    val shouldEnableAudio = CameraPolicy.shouldEnableRecordingAudio(allowAudio, osMicGranted)

    return videoCapture.output
        .prepareRecording(context, mediaStoreOutputOptions)
        .apply {
            if (shouldEnableAudio &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
            ) {
                withAudioEnabled()
            }
        }
        .start(executor) { recordEvent ->
            if (recordEvent is VideoRecordEvent.Finalize) {
                if (!recordEvent.hasError()) {
                    Log.d(TAG, "Video capture succeeded: ${recordEvent.outputResults.outputUri}")
                    ContextCompat.getMainExecutor(context).execute {
                        onVideoSaved(recordEvent.outputResults.outputUri)
                    }
                } else {
                    Log.e(TAG, "Video capture failed: ${recordEvent.error}", recordEvent.cause)
                    ContextCompat.getMainExecutor(context).execute {
                        onRecordingError("Video recording failed")
                    }
                }
            }
        }
}


private fun qrPromptTitle(code: String): String = when {
    com.yilai.stuff.core.StuffProfileSync.inspectSharedCode(code) != null -> "Stuff theme"
    code.startsWith("http://", ignoreCase = true) || code.startsWith("https://", ignoreCase = true) -> "Link detected"
    code.startsWith("tel:", ignoreCase = true) -> "Phone number"
    code.startsWith("mailto:", ignoreCase = true) -> "Email address"
    code.startsWith("WIFI:", ignoreCase = true) -> "Wi-Fi network"
    code.startsWith("geo:", ignoreCase = true) -> "Location"
    else -> "QR code"
}

private fun qrPromptAction(code: String): String = when {
    com.yilai.stuff.core.StuffProfileSync.inspectSharedCode(code) != null -> "Preview"
    code.startsWith("http://", ignoreCase = true) || code.startsWith("https://", ignoreCase = true) -> "Open"
    code.startsWith("tel:", ignoreCase = true) -> "Call"
    code.startsWith("mailto:", ignoreCase = true) -> "Email"
    code.startsWith("WIFI:", ignoreCase = true) -> "Copy password"
    code.startsWith("geo:", ignoreCase = true) -> "Map"
    else -> "Copy"
}

private fun unescapeWifiQrValue(value: String): String =
    value.replace(Regex("""\\([\\;,:"])"""), "$1")

private fun handleQrAction(context: Context, code: String) {
    runCatching {
        when {
            code.startsWith("http://", ignoreCase = true) || code.startsWith("https://", ignoreCase = true) ||
                code.startsWith("geo:", ignoreCase = true) || code.startsWith("tel:", ignoreCase = true) ||
                code.startsWith("mailto:", ignoreCase = true) -> {
                val uri = Uri.parse(code)
                val intent = when {
                    code.startsWith("tel:", ignoreCase = true) -> Intent(Intent.ACTION_DIAL, uri)
                    code.startsWith("mailto:", ignoreCase = true) -> Intent(Intent.ACTION_SENDTO, uri)
                    else -> Intent(Intent.ACTION_VIEW, uri)
                }
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }
            code.startsWith("WIFI:", ignoreCase = true) -> {
                val rawPassword = Regex("""P:((?:\\.|[^;])*)""").find(code)?.groupValues?.get(1).orEmpty()
                val password = unescapeWifiQrValue(rawPassword)
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Wi-Fi password", password))
                android.widget.Toast.makeText(context, "Wi-Fi password copied", android.widget.Toast.LENGTH_SHORT).show()
            }
            else -> {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("QR code", code))
                android.widget.Toast.makeText(context, "Copied", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
}
