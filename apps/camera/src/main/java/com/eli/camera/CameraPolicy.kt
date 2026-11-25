package com.eli.camera

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

enum class CameraMode { PHOTO, VIDEO }

enum class LensFacing { BACK, FRONT }

enum class LensPreset(val label: String, val nominalZoomRatio: Float) {
    ULTRA_WIDE("0.6x", 0.6f),
    WIDE_1X("1x", 1.0f),
    ZOOM_2X("2x", 2.0f)
}

enum class UltraWideStrategy {
    LOGICAL_ZOOM,
    PHYSICAL_CAMERA,
    UNSUPPORTED
}

sealed interface LensTarget {
    data object DefaultBack : LensTarget
    data object DefaultFront : LensTarget
    data class PhysicalCamera(val candidateId: String) : LensTarget
}

data class BackCameraDescriptor(
    val id: String,
    val facing: LensFacing = LensFacing.BACK,
    val isDefaultForFacing: Boolean = false,
    val minFocalLengthMm: Float? = null,
    val intrinsicZoomRatio: Float = 1.0f,
    val minZoomRatio: Float = 1.0f,
    val maxZoomRatio: Float = 1.0f
)

data class UltraWideResolution(
    val strategy: UltraWideStrategy,
    val lensTarget: LensTarget,
    val targetZoomRatio: Float
)

data class LensPresetOption(
    val preset: LensPreset,
    val isVisible: Boolean,
    val isSupported: Boolean,
    val lensTarget: LensTarget,
    val effectiveZoomRatio: Float,
    val isClamped: Boolean,
    val displayLabel: String,
    val unavailableReason: String? = null
)

data class LensPresetResolution(
    val selectedPreset: LensPreset,
    val lensTarget: LensTarget,
    val targetZoomRatio: Float,
    val applied: Boolean,
    val requiresRebind: Boolean,
    val feedbackMessage: String? = null
)

data class BackLensTier(
    val nominalZoom: Float,
    val label: String,
    val lensTarget: LensTarget,
    val minZoomRatio: Float,
    val maxZoomRatio: Float
)

data class ContinuousZoomResolution(
    val displayZoom: Float,
    val lensTarget: LensTarget,
    val hardwareZoomRatio: Float,
    val overflowDigitalScale: Float,
    val nominalBaseZoom: Float,
    val requiresRebind: Boolean
)

enum class CameraExtensionOption(val label: String, val modeKey: String) {
    OFF("Off", "NONE"),
    AUTO("Auto", "AUTO"),
    HDR("HDR", "HDR"),
    NIGHT("Night", "NIGHT")
}

enum class ExtensionFallbackReason {
    NONE,
    VIDEO_MODE_UNSUPPORTED,
    MODE_NOT_SUPPORTED_ON_LENS
}

data class ExtensionResolution(
    val requestedOption: CameraExtensionOption,
    val effectiveOption: CameraExtensionOption,
    val isExtensionActive: Boolean,
    val fallbackReason: ExtensionFallbackReason,
    val statusBadge: String
)

enum class CameraAspectRatio(val label: String) {
    RATIO_4_3("4:3"),
    RATIO_16_9("16:9")
}

enum class FlashSetting(val label: String) {
    AUTO("Auto"),
    ON("On"),
    OFF("Off")
}

data class CaptureQualityConfig(
    val aspectRatio: CameraAspectRatio = CameraAspectRatio.RATIO_4_3,
    val useHighestResolutionStrategy: Boolean = true,
    val maximizeImageQuality: Boolean = true,
    val jpegQuality: Int = CameraPolicy.MAX_JPEG_QUALITY
)

enum class PermissionUiAction {
    PROCEED,
    REQUEST_PERMISSION,
    OPEN_SETTINGS
}

data class CameraPermissionEvaluation(
    val hasCameraAccess: Boolean,
    val action: PermissionUiAction,
    val isOsPermanentlyDenied: Boolean,
    val isStuffDenied: Boolean,
    val message: String,
    val primaryButtonLabel: String
)

object CameraPolicy {
    const val ULTRAWIDE_FOCAL_RATIO_THRESHOLD = 0.55f
    const val ULTRAWIDE_INTRINSIC_ZOOM_MAX = 0.85f
    const val LOGICAL_ULTRAWIDE_MAX_MIN_ZOOM = 0.90f
    const val PRESET_HIGHLIGHT_TOLERANCE = 0.08f
    const val MAX_JPEG_QUALITY = 100

    fun sanitizedZoomBounds(minZoomRatio: Float, maxZoomRatio: Float): Pair<Float, Float>? {
        if (!maxZoomRatio.isFinite() || maxZoomRatio <= 0f) return null
        if (minZoomRatio.isFinite() && maxZoomRatio < minZoomRatio) return null
        val safeMin = if (minZoomRatio.isFinite() && minZoomRatio > 0f) {
            minZoomRatio
        } else {
            1.0f.coerceAtMost(maxZoomRatio)
        }
        return safeMin to maxZoomRatio
    }

    fun selectDefaultCamera(
        facing: LensFacing,
        candidates: List<BackCameraDescriptor>
    ): BackCameraDescriptor? {
        val matching = candidates.filter { it.facing == facing }
        return matching.firstOrNull { it.isDefaultForFacing } ?: matching.firstOrNull()
    }

    fun findPhysicalUltraWideCandidate(
        defaultBack: BackCameraDescriptor?,
        candidates: List<BackCameraDescriptor>
    ): BackCameraDescriptor? {
        val main = defaultBack ?: return null
        val backCandidates = candidates.filter { it.facing == LensFacing.BACK && it.id != main.id }
        val byIntrinsic = backCandidates
            .filter {
                it.intrinsicZoomRatio.isFinite() &&
                    it.intrinsicZoomRatio in 0.01f..ULTRAWIDE_INTRINSIC_ZOOM_MAX
            }
            .minWithOrNull(
                compareBy<BackCameraDescriptor> { it.intrinsicZoomRatio }
                    .thenBy {
                        it.minFocalLengthMm?.takeIf { f -> f.isFinite() && f > 0f } ?: Float.MAX_VALUE
                    }
            )
        if (byIntrinsic != null) return byIntrinsic

        val mainFocal = main.minFocalLengthMm?.takeIf { it.isFinite() && it > 0f } ?: return null
        return backCandidates
            .asSequence()
            .filter { !(it.intrinsicZoomRatio.isFinite() && it.intrinsicZoomRatio > 1.05f) }
            .mapNotNull { candidate ->
                val focal = candidate.minFocalLengthMm?.takeIf { it.isFinite() && it > 0f }
                    ?: return@mapNotNull null
                val ratio = focal / mainFocal
                if (ratio <= ULTRAWIDE_FOCAL_RATIO_THRESHOLD) {
                    candidate to ratio
                } else {
                    null
                }
            }
            .minByOrNull { (_, ratio) -> ratio }
            ?.first
    }

    fun resolveUltraWideStrategy(
        facing: LensFacing,
        defaultCamera: BackCameraDescriptor?,
        candidates: List<BackCameraDescriptor>
    ): UltraWideResolution {
        val base = defaultCamera ?: selectDefaultCamera(facing, candidates)
        val defaultTarget = if (facing == LensFacing.BACK) LensTarget.DefaultBack else LensTarget.DefaultFront
        val baseBounds = base?.let { sanitizedZoomBounds(it.minZoomRatio, it.maxZoomRatio) }
        if (baseBounds != null && baseBounds.first <= LOGICAL_ULTRAWIDE_MAX_MIN_ZOOM) {
            val (safeMin, safeMax) = baseBounds
            val targetZoom = LensPreset.ULTRA_WIDE.nominalZoomRatio.coerceIn(safeMin, safeMax)
            return UltraWideResolution(
                strategy = UltraWideStrategy.LOGICAL_ZOOM,
                lensTarget = defaultTarget,
                targetZoomRatio = targetZoom
            )
        }
        if (facing == LensFacing.BACK) {
            val uwCandidate = findPhysicalUltraWideCandidate(base, candidates)
            if (uwCandidate != null) {
                val uwBounds = sanitizedZoomBounds(uwCandidate.minZoomRatio, uwCandidate.maxZoomRatio)
                    ?: (1.0f to 1.0f)
                return UltraWideResolution(
                    strategy = UltraWideStrategy.PHYSICAL_CAMERA,
                    lensTarget = LensTarget.PhysicalCamera(uwCandidate.id),
                    targetZoomRatio = 1.0f.coerceIn(uwBounds.first, uwBounds.second)
                )
            }
        }
        return UltraWideResolution(
            strategy = UltraWideStrategy.UNSUPPORTED,
            lensTarget = defaultTarget,
            targetZoomRatio = 1.0f
        )
    }

    fun buildLensPresetOptions(
        facing: LensFacing,
        defaultCamera: BackCameraDescriptor?,
        candidates: List<BackCameraDescriptor>
    ): List<LensPresetOption> {
        val base = defaultCamera ?: selectDefaultCamera(facing, candidates)
        val (minZoom, maxZoom) = base?.let { sanitizedZoomBounds(it.minZoomRatio, it.maxZoomRatio) }
            ?: (1.0f to 1.0f)
        val defaultTarget = if (facing == LensFacing.BACK) LensTarget.DefaultBack else LensTarget.DefaultFront

        val uw = resolveUltraWideStrategy(facing, base, candidates)
        val uwOption = LensPresetOption(
            preset = LensPreset.ULTRA_WIDE,
            isVisible = facing == LensFacing.BACK || uw.strategy != UltraWideStrategy.UNSUPPORTED,
            isSupported = uw.strategy != UltraWideStrategy.UNSUPPORTED,
            lensTarget = uw.lensTarget,
            effectiveZoomRatio = uw.targetZoomRatio,
            isClamped = uw.strategy == UltraWideStrategy.LOGICAL_ZOOM &&
                abs(uw.targetZoomRatio - LensPreset.ULTRA_WIDE.nominalZoomRatio) > 0.02f,
            displayLabel = if (uw.strategy == UltraWideStrategy.LOGICAL_ZOOM) {
                formatPresetLabel(uw.targetZoomRatio)
            } else {
                LensPreset.ULTRA_WIDE.label
            },
            unavailableReason = if (uw.strategy == UltraWideStrategy.UNSUPPORTED) {
                "0.6x ultra-wide lens is not available on this camera"
            } else {
                null
            }
        )

        val oneXZoom = 1.0f.coerceIn(minZoom, maxZoom)
        val oneXOption = LensPresetOption(
            preset = LensPreset.WIDE_1X,
            isVisible = true,
            isSupported = true,
            lensTarget = defaultTarget,
            effectiveZoomRatio = oneXZoom,
            isClamped = abs(oneXZoom - 1.0f) > 0.02f,
            displayLabel = LensPreset.WIDE_1X.label
        )

        val twoXZoom = LensPreset.ZOOM_2X.nominalZoomRatio.coerceIn(minZoom, maxZoom)
        val twoXSupported = maxZoom > 1.05f
        val twoXClamped = twoXSupported && twoXZoom < 1.98f
        val twoXOption = LensPresetOption(
            preset = LensPreset.ZOOM_2X,
            isVisible = true,
            isSupported = twoXSupported,
            lensTarget = defaultTarget,
            effectiveZoomRatio = twoXZoom,
            isClamped = twoXClamped,
            displayLabel = if (twoXClamped) formatPresetLabel(twoXZoom) else LensPreset.ZOOM_2X.label,
            unavailableReason = if (!twoXSupported) "2x zoom is unavailable on this camera" else null
        )

        return listOf(uwOption, oneXOption, twoXOption)
    }

    fun resolvePresetSelection(
        requestedPreset: LensPreset,
        currentPreset: LensPreset,
        currentLensTarget: LensTarget,
        currentZoomRatio: Float,
        facing: LensFacing,
        defaultCamera: BackCameraDescriptor?,
        candidates: List<BackCameraDescriptor>
    ): LensPresetResolution {
        val options = buildLensPresetOptions(facing, defaultCamera, candidates)
        val option = options.first { it.preset == requestedPreset }
        if (!option.isSupported) {
            return LensPresetResolution(
                selectedPreset = currentPreset,
                lensTarget = currentLensTarget,
                targetZoomRatio = currentZoomRatio,
                applied = false,
                requiresRebind = false,
                feedbackMessage = option.unavailableReason
            )
        }
        return LensPresetResolution(
            selectedPreset = requestedPreset,
            lensTarget = option.lensTarget,
            targetZoomRatio = option.effectiveZoomRatio,
            applied = true,
            requiresRebind = option.lensTarget != currentLensTarget,
            feedbackMessage = if (option.isClamped) "Zoom clamped to ${option.displayLabel}" else null
        )
    }

    fun resetForLensFacing(facing: LensFacing): LensPresetResolution {
        val target = if (facing == LensFacing.BACK) LensTarget.DefaultBack else LensTarget.DefaultFront
        return LensPresetResolution(
            selectedPreset = LensPreset.WIDE_1X,
            lensTarget = target,
            targetZoomRatio = 1.0f,
            applied = true,
            requiresRebind = true
        )
    }

    private fun presetTieBreakPriority(preset: LensPreset): Int = when (preset) {
        LensPreset.WIDE_1X -> 0
        LensPreset.ULTRA_WIDE -> 1
        LensPreset.ZOOM_2X -> 2
    }

    fun activePresetFor(
        currentZoomRatio: Float,
        lensTarget: LensTarget,
        options: List<LensPresetOption>
    ): LensPreset? {
        if (lensTarget is LensTarget.PhysicalCamera) return LensPreset.ULTRA_WIDE
        if (!currentZoomRatio.isFinite()) return null
        return options
            .asSequence()
            .filter { it.isSupported && it.effectiveZoomRatio.isFinite() }
            .map { option -> option.preset to abs(currentZoomRatio - option.effectiveZoomRatio) }
            .filter { (_, distance) -> distance <= PRESET_HIGHLIGHT_TOLERANCE }
            .minWithOrNull { (presetA, distA), (presetB, distB) ->
                val diff = distA - distB
                if (abs(diff) <= 1e-5f) {
                    presetTieBreakPriority(presetA).compareTo(presetTieBreakPriority(presetB))
                } else {
                    distA.compareTo(distB)
                }
            }
            ?.first
    }

    fun formatZoomLabel(zoomRatio: Float, isPhysicalUltraWide: Boolean = false): String {
        val displayRatio = if (isPhysicalUltraWide) 0.6f * zoomRatio else zoomRatio
        val scaled = displayRatio * 10f
        if (!zoomRatio.isFinite() || !scaled.isFinite() || abs(scaled) >= Int.MAX_VALUE.toFloat()) {
            return "1.0x"
        }
        val tenths = scaled.roundToInt()
        val sign = if (tenths < 0) "-" else ""
        val absTenths = abs(tenths)
        val whole = absTenths / 10
        val frac = absTenths % 10
        return "$sign$whole.${frac}x"
    }

    fun quantizeZoom(zoomRatio: Float, minZoom: Float = 0.6f, maxZoom: Float = 100.0f): Float {
        if (!zoomRatio.isFinite()) return 1.0f.coerceIn(minZoom, maxZoom)
        val clamped = zoomRatio.coerceIn(minZoom, maxZoom)
        return ((clamped * 10f).roundToInt() / 10f).coerceIn(minZoom, maxZoom)
    }

    fun applyAdaptiveZoomDrag(
        startZoom: Float,
        dragPx: Float,
        spanPx: Float,
        minZoom: Float = 0.6f,
        maxZoom: Float = 100.0f
    ): Float {
        if (spanPx <= 1f) return quantizeZoom(startZoom, minZoom, maxZoom)
        val safeStart = startZoom.coerceIn(minZoom, maxZoom)
        val logMin = ln(minZoom.toDouble())
        val logMax = ln(maxZoom.toDouble())
        val deltaLog = (dragPx.toDouble() / spanPx.toDouble()) * (logMax - logMin)
        val raw = exp((ln(safeStart.toDouble()) + deltaLog).coerceIn(logMin, logMax)).toFloat()
        return quantizeZoom(raw, minZoom, maxZoom)
    }

    fun discoverBackLensTiers(
        defaultCamera: BackCameraDescriptor?,
        candidates: List<BackCameraDescriptor>
    ): List<BackLensTier> {
        val main = defaultCamera ?: selectDefaultCamera(LensFacing.BACK, candidates)
        val mainBounds = main?.let { sanitizedZoomBounds(it.minZoomRatio, it.maxZoomRatio) } ?: (1.0f to 1.0f)
        val tiers = mutableListOf<BackLensTier>()

        val uw = resolveUltraWideStrategy(LensFacing.BACK, main, candidates)
        if (uw.strategy == UltraWideStrategy.LOGICAL_ZOOM) {
            tiers.add(
                BackLensTier(
                    nominalZoom = uw.targetZoomRatio.coerceAtLeast(0.6f),
                    label = formatPresetLabel(uw.targetZoomRatio.coerceAtLeast(0.6f)),
                    lensTarget = LensTarget.DefaultBack,
                    minZoomRatio = mainBounds.first,
                    maxZoomRatio = mainBounds.second
                )
            )
        } else if (uw.strategy == UltraWideStrategy.PHYSICAL_CAMERA) {
            val uwDesc = candidates.firstOrNull { LensTarget.PhysicalCamera(it.id) == uw.lensTarget }
            val uwBounds = uwDesc?.let { sanitizedZoomBounds(it.minZoomRatio, it.maxZoomRatio) } ?: (1.0f to 1.0f)
            tiers.add(
                BackLensTier(
                    nominalZoom = 0.6f,
                    label = "0.6x",
                    lensTarget = uw.lensTarget,
                    minZoomRatio = uwBounds.first,
                    maxZoomRatio = uwBounds.second
                )
            )
        }

        tiers.add(
            BackLensTier(
                nominalZoom = 1.0f,
                label = "1x",
                lensTarget = LensTarget.DefaultBack,
                minZoomRatio = mainBounds.first,
                maxZoomRatio = mainBounds.second
            )
        )

        val mainFocal = main?.minFocalLengthMm?.takeIf { it.isFinite() && it > 0f }
        candidates
            .filter { it.facing == LensFacing.BACK && it.id != main?.id }
            .forEach { cand ->
                val intrinsicRatio = cand.intrinsicZoomRatio.takeIf { it.isFinite() && it >= 1.6f }
                val focalRatio = if (mainFocal != null && cand.minFocalLengthMm != null && cand.minFocalLengthMm > 0f) {
                    (cand.minFocalLengthMm / mainFocal).takeIf { it >= 1.6f }
                } else null
                val rawTele = intrinsicRatio ?: focalRatio ?: return@forEach
                val snappedTele = when {
                    rawTele in 1.8f..2.2f -> 2.0f
                    rawTele in 2.7f..3.3f -> 3.0f
                    rawTele in 4.6f..5.4f -> 5.0f
                    rawTele in 9.3f..10.7f -> 10.0f
                    else -> ((rawTele * 10f).roundToInt() / 10f)
                }
                val bounds = sanitizedZoomBounds(cand.minZoomRatio, cand.maxZoomRatio) ?: (1.0f to 1.0f)
                tiers.add(
                    BackLensTier(
                        nominalZoom = snappedTele,
                        label = formatPresetLabel(snappedTele),
                        lensTarget = LensTarget.PhysicalCamera(cand.id),
                        minZoomRatio = bounds.first,
                        maxZoomRatio = bounds.second
                    )
                )
            }

        return tiers.distinctBy { it.nominalZoom }.sortedBy { it.nominalZoom }
    }

    fun resolveContinuousZoom(
        desiredDisplayZoom: Float,
        facing: LensFacing,
        currentLensTarget: LensTarget,
        defaultCamera: BackCameraDescriptor?,
        candidates: List<BackCameraDescriptor>
    ): ContinuousZoomResolution {
        val tiers = if (facing == LensFacing.BACK) {
            discoverBackLensTiers(defaultCamera, candidates)
        } else {
            val front = defaultCamera ?: selectDefaultCamera(LensFacing.FRONT, candidates)
            val bounds = front?.let { sanitizedZoomBounds(it.minZoomRatio, it.maxZoomRatio) } ?: (1.0f to 1.0f)
            listOf(
                BackLensTier(
                    nominalZoom = 1.0f,
                    label = "1x",
                    lensTarget = LensTarget.DefaultFront,
                    minZoomRatio = bounds.first,
                    maxZoomRatio = bounds.second
                )
            )
        }
        val minDisplayZoom = if (facing == LensFacing.BACK && tiers.any { it.nominalZoom < 1.0f }) 0.6f else 1.0f
        val quantized = quantizeZoom(desiredDisplayZoom, minZoom = minDisplayZoom, maxZoom = 100.0f)

        val chosenTier = if (quantized < 0.99f) {
            tiers.firstOrNull { it.nominalZoom < 1.0f } ?: tiers.first()
        } else {
            tiers.lastOrNull { it.nominalZoom <= quantized + 0.01f }
                ?: tiers.firstOrNull { it.nominalZoom >= 1.0f }
                ?: tiers.first()
        }

        val relativeZoom = (quantized / chosenTier.nominalZoom).coerceAtLeast(chosenTier.minZoomRatio)
        val hardwareZoom = relativeZoom.coerceIn(chosenTier.minZoomRatio, chosenTier.maxZoomRatio)
        val overflowScale = if (relativeZoom > chosenTier.maxZoomRatio && chosenTier.maxZoomRatio > 0f) {
            (relativeZoom / chosenTier.maxZoomRatio).coerceIn(1.0f, 50.0f)
        } else {
            1.0f
        }
        return ContinuousZoomResolution(
            displayZoom = quantized,
            lensTarget = chosenTier.lensTarget,
            hardwareZoomRatio = hardwareZoom,
            overflowDigitalScale = overflowScale,
            nominalBaseZoom = chosenTier.nominalZoom,
            requiresRebind = chosenTier.lensTarget != currentLensTarget
        )
    }

    fun formatPresetLabel(zoomRatio: Float): String {
        val scaled = zoomRatio * 10f
        if (!zoomRatio.isFinite() || !scaled.isFinite() || abs(scaled) >= Int.MAX_VALUE.toFloat()) {
            return "1x"
        }
        val tenths = scaled.roundToInt()
        val sign = if (tenths < 0) "-" else ""
        val absTenths = abs(tenths)
        val whole = absTenths / 10
        val frac = absTenths % 10
        return if (frac == 0) "$sign${whole}x" else "$sign$whole.${frac}x"
    }

    fun resolveExtension(
        requestedOption: CameraExtensionOption,
        cameraMode: CameraMode,
        supportedOptions: Set<CameraExtensionOption>
    ): ExtensionResolution {
        if (requestedOption == CameraExtensionOption.OFF) {
            return ExtensionResolution(
                requestedOption = requestedOption,
                effectiveOption = CameraExtensionOption.OFF,
                isExtensionActive = false,
                fallbackReason = ExtensionFallbackReason.NONE,
                statusBadge = "Ext: Off"
            )
        }
        if (cameraMode == CameraMode.VIDEO) {
            return ExtensionResolution(
                requestedOption = requestedOption,
                effectiveOption = CameraExtensionOption.OFF,
                isExtensionActive = false,
                fallbackReason = ExtensionFallbackReason.VIDEO_MODE_UNSUPPORTED,
                statusBadge = "Ext: Off (Video)"
            )
        }
        if (requestedOption in supportedOptions) {
            return ExtensionResolution(
                requestedOption = requestedOption,
                effectiveOption = requestedOption,
                isExtensionActive = true,
                fallbackReason = ExtensionFallbackReason.NONE,
                statusBadge = "Ext: ${requestedOption.label}"
            )
        }
        return ExtensionResolution(
            requestedOption = requestedOption,
            effectiveOption = CameraExtensionOption.OFF,
            isExtensionActive = false,
            fallbackReason = ExtensionFallbackReason.MODE_NOT_SUPPORTED_ON_LENS,
            statusBadge = "${requestedOption.label} N/A • Standard"
        )
    }

    fun resolveCaptureQualityConfig(
        aspectRatio: CameraAspectRatio = CameraAspectRatio.RATIO_4_3
    ): CaptureQualityConfig = CaptureQualityConfig(
        aspectRatio = aspectRatio,
        useHighestResolutionStrategy = true,
        maximizeImageQuality = true,
        jpegQuality = MAX_JPEG_QUALITY
    )

    fun nextAspectRatio(current: CameraAspectRatio): CameraAspectRatio =
        if (current == CameraAspectRatio.RATIO_4_3) CameraAspectRatio.RATIO_16_9 else CameraAspectRatio.RATIO_4_3

    fun nextFlashSetting(current: FlashSetting): FlashSetting = when (current) {
        FlashSetting.AUTO -> FlashSetting.ON
        FlashSetting.ON -> FlashSetting.OFF
        FlashSetting.OFF -> FlashSetting.AUTO
    }

    fun shouldEnableVideoTorch(cameraMode: CameraMode, flashSetting: FlashSetting): Boolean =
        cameraMode == CameraMode.VIDEO && flashSetting == FlashSetting.ON

    fun nextTimerSeconds(current: Int): Int = when (current) {
        0 -> 3
        3 -> 10
        else -> 0
    }

    fun requiresAudioToEnterPhotoMode(): Boolean = false

    fun shouldEnableRecordingAudio(
        hasMicAccess: Boolean,
        isOsRecordAudioGranted: Boolean
    ): Boolean = hasMicAccess && isOsRecordAudioGranted

    fun evaluateResumeAccess(
        hasEffectivePermission: Boolean,
        isOsGranted: Boolean,
        isStuffDenied: Boolean,
        wasGrantedOnceInSession: Boolean
    ): Pair<Boolean, Boolean> {
        if (hasEffectivePermission) {
            return true to false
        }
        if (!isOsGranted || isStuffDenied) {
            return false to false
        }
        return if (wasGrantedOnceInSession) {
            true to true
        } else {
            false to false
        }
    }

    fun evaluateCameraPermissionState(
        hasCameraAccess: Boolean,
        isOsGranted: Boolean,
        shouldShowRationale: Boolean,
        isStuffDenied: Boolean,
        hasAttemptedOsRequest: Boolean
    ): CameraPermissionEvaluation {
        if (hasCameraAccess) {
            return CameraPermissionEvaluation(
                hasCameraAccess = true,
                action = PermissionUiAction.PROCEED,
                isOsPermanentlyDenied = false,
                isStuffDenied = false,
                message = "",
                primaryButtonLabel = ""
            )
        }
        val isOsPermanentlyDenied = !isOsGranted &&
            !shouldShowRationale &&
            hasAttemptedOsRequest &&
            !isStuffDenied

        if (isOsPermanentlyDenied) {
            return CameraPermissionEvaluation(
                hasCameraAccess = false,
                action = PermissionUiAction.OPEN_SETTINGS,
                isOsPermanentlyDenied = true,
                isStuffDenied = false,
                message = "Camera permission was denied in Android settings. Open App Settings to enable Camera.",
                primaryButtonLabel = "Open Settings"
            )
        }
        if (isStuffDenied) {
            return CameraPermissionEvaluation(
                hasCameraAccess = false,
                action = PermissionUiAction.REQUEST_PERMISSION,
                isOsPermanentlyDenied = false,
                isStuffDenied = true,
                message = "Camera access is blocked in Stuff Hub permissions. Tap Grant to allow Camera for photos and video.",
                primaryButtonLabel = "Grant Camera Permission"
            )
        }
        if (shouldShowRationale) {
            return CameraPermissionEvaluation(
                hasCameraAccess = false,
                action = PermissionUiAction.REQUEST_PERMISSION,
                isOsPermanentlyDenied = false,
                isStuffDenied = false,
                message = "Camera access is required for the viewfinder and photo capture. Microphone is optional for video.",
                primaryButtonLabel = "Grant Camera Permission"
            )
        }
        return CameraPermissionEvaluation(
            hasCameraAccess = false,
            action = PermissionUiAction.REQUEST_PERMISSION,
            isOsPermanentlyDenied = false,
            isStuffDenied = false,
            message = "Camera permission is needed to preview and capture photos and videos.",
            primaryButtonLabel = "Grant Camera Permission"
        )
    }
}
