package com.eli.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraPolicyTest {

    @Test
    fun selectDefaultCamera_prefersDefaultForFacingOverShorterFocalLength() {
        val ultraWide = BackCameraDescriptor(
            id = "2",
            facing = LensFacing.BACK,
            isDefaultForFacing = false,
            minFocalLengthMm = 1.43f,
            intrinsicZoomRatio = 0.6f
        )
        val mainBack = BackCameraDescriptor(
            id = "0",
            facing = LensFacing.BACK,
            isDefaultForFacing = true,
            minFocalLengthMm = 3.97f,
            intrinsicZoomRatio = 1.0f,
            minZoomRatio = 1.0f,
            maxZoomRatio = 4.0f
        )
        val front = BackCameraDescriptor(
            id = "1",
            facing = LensFacing.FRONT,
            isDefaultForFacing = true,
            minFocalLengthMm = 3.56f
        )

        val selected = CameraPolicy.selectDefaultCamera(
            facing = LensFacing.BACK,
            candidates = listOf(ultraWide, mainBack, front)
        )

        assertEquals("0", selected?.id)
        assertTrue(selected?.isDefaultForFacing == true)
    }

    @Test
    fun logicalUltraWide_resolvesOnDefaultBackWithoutRebind() {
        val mainBack = BackCameraDescriptor(
            id = "0",
            facing = LensFacing.BACK,
            isDefaultForFacing = true,
            minFocalLengthMm = 4.2f,
            minZoomRatio = 0.5f,
            maxZoomRatio = 8.0f
        )

        val resolution = CameraPolicy.resolvePresetSelection(
            requestedPreset = LensPreset.ULTRA_WIDE,
            currentPreset = LensPreset.WIDE_1X,
            currentLensTarget = LensTarget.DefaultBack,
            currentZoomRatio = 1.0f,
            facing = LensFacing.BACK,
            defaultCamera = mainBack,
            candidates = listOf(mainBack)
        )

        assertTrue(resolution.applied)
        assertFalse(resolution.requiresRebind)
        assertEquals(LensTarget.DefaultBack, resolution.lensTarget)
        assertEquals(0.6f, resolution.targetZoomRatio, 0.001f)
        assertNull(resolution.feedbackMessage)
    }

    @Test
    fun logicalUltraWide_clampsToMinZoomRatioWhenAboveZeroPointSix() {
        val mainBack = BackCameraDescriptor(
            id = "0",
            facing = LensFacing.BACK,
            isDefaultForFacing = true,
            minZoomRatio = 0.75f,
            maxZoomRatio = 4.0f
        )

        val options = CameraPolicy.buildLensPresetOptions(
            facing = LensFacing.BACK,
            defaultCamera = mainBack,
            candidates = listOf(mainBack)
        )
        val uw = options.first { it.preset == LensPreset.ULTRA_WIDE }

        assertTrue(uw.isSupported)
        assertTrue(uw.isClamped)
        assertEquals(0.75f, uw.effectiveZoomRatio, 0.001f)
        assertEquals("0.8x", uw.displayLabel)
    }

    @Test
    fun physicalUltraWide_selectsShortestFocalCandidateAndIgnoresMacroLens() {
        val mainBack = BackCameraDescriptor(
            id = "0",
            facing = LensFacing.BACK,
            isDefaultForFacing = true,
            minFocalLengthMm = 3.97f,
            intrinsicZoomRatio = 1.0f,
            minZoomRatio = 1.0f,
            maxZoomRatio = 4.0f
        )
        val macro = BackCameraDescriptor(
            id = "3",
            facing = LensFacing.BACK,
            isDefaultForFacing = false,
            minFocalLengthMm = 3.50f,
            intrinsicZoomRatio = 1.0f,
            minZoomRatio = 1.0f,
            maxZoomRatio = 1.0f
        )
        val ultraWide = BackCameraDescriptor(
            id = "2",
            facing = LensFacing.BACK,
            isDefaultForFacing = false,
            minFocalLengthMm = 1.43f,
            intrinsicZoomRatio = 1.0f,
            minZoomRatio = 1.0f,
            maxZoomRatio = 2.0f
        )

        val uwOnlyMacro = CameraPolicy.findPhysicalUltraWideCandidate(
            defaultBack = mainBack,
            candidates = listOf(mainBack, macro)
        )
        assertNull(uwOnlyMacro)

        val resolution = CameraPolicy.resolvePresetSelection(
            requestedPreset = LensPreset.ULTRA_WIDE,
            currentPreset = LensPreset.WIDE_1X,
            currentLensTarget = LensTarget.DefaultBack,
            currentZoomRatio = 1.0f,
            facing = LensFacing.BACK,
            defaultCamera = mainBack,
            candidates = listOf(mainBack, macro, ultraWide)
        )

        assertTrue(resolution.applied)
        assertTrue(resolution.requiresRebind)
        assertEquals(LensTarget.PhysicalCamera("2"), resolution.lensTarget)
        assertEquals(1.0f, resolution.targetZoomRatio, 0.001f)
    }

    @Test
    fun physicalUltraWide_detectedByIntrinsicZoomRatioEvenWithoutFocalLength() {
        val mainBack = BackCameraDescriptor(
            id = "0",
            facing = LensFacing.BACK,
            isDefaultForFacing = true,
            minZoomRatio = 1.0f,
            maxZoomRatio = 4.0f
        )
        val uwByIntrinsic = BackCameraDescriptor(
            id = "4",
            facing = LensFacing.BACK,
            isDefaultForFacing = false,
            minFocalLengthMm = null,
            intrinsicZoomRatio = 0.6f
        )

        val uw = CameraPolicy.resolveUltraWideStrategy(
            facing = LensFacing.BACK,
            defaultCamera = mainBack,
            candidates = listOf(mainBack, uwByIntrinsic)
        )

        assertEquals(UltraWideStrategy.PHYSICAL_CAMERA, uw.strategy)
        assertEquals(LensTarget.PhysicalCamera("4"), uw.lensTarget)
    }

    @Test
    fun galaxyA16SingleBackCamera_marksUltraWideUnsupportedWithoutOutOfRangeZoom() {
        val a16Back = BackCameraDescriptor(
            id = "0",
            facing = LensFacing.BACK,
            isDefaultForFacing = true,
            minFocalLengthMm = 3.97f,
            intrinsicZoomRatio = 1.0f,
            minZoomRatio = 1.0f,
            maxZoomRatio = 4.0f
        )

        val options = CameraPolicy.buildLensPresetOptions(
            facing = LensFacing.BACK,
            defaultCamera = a16Back,
            candidates = listOf(a16Back)
        )
        val uwOption = options.first { it.preset == LensPreset.ULTRA_WIDE }
        assertTrue(uwOption.isVisible)
        assertFalse(uwOption.isSupported)

        val resolution = CameraPolicy.resolvePresetSelection(
            requestedPreset = LensPreset.ULTRA_WIDE,
            currentPreset = LensPreset.WIDE_1X,
            currentLensTarget = LensTarget.DefaultBack,
            currentZoomRatio = 1.0f,
            facing = LensFacing.BACK,
            defaultCamera = a16Back,
            candidates = listOf(a16Back)
        )

        assertFalse(resolution.applied)
        assertFalse(resolution.requiresRebind)
        assertEquals(LensTarget.DefaultBack, resolution.lensTarget)
        assertEquals(1.0f, resolution.targetZoomRatio, 0.001f)
        assertTrue(!resolution.feedbackMessage.isNullOrBlank())
    }

    @Test
    fun switchingFromPhysicalUltraWideTo1xOr2x_returnsToDefaultBackAndClamps2x() {
        val mainBack = BackCameraDescriptor(
            id = "0",
            facing = LensFacing.BACK,
            isDefaultForFacing = true,
            minFocalLengthMm = 4.0f,
            minZoomRatio = 1.0f,
            maxZoomRatio = 1.6f
        )
        val uw = BackCameraDescriptor(
            id = "2",
            facing = LensFacing.BACK,
            isDefaultForFacing = false,
            minFocalLengthMm = 1.5f
        )

        val to1x = CameraPolicy.resolvePresetSelection(
            requestedPreset = LensPreset.WIDE_1X,
            currentPreset = LensPreset.ULTRA_WIDE,
            currentLensTarget = LensTarget.PhysicalCamera("2"),
            currentZoomRatio = 1.0f,
            facing = LensFacing.BACK,
            defaultCamera = mainBack,
            candidates = listOf(mainBack, uw)
        )
        assertTrue(to1x.applied)
        assertTrue(to1x.requiresRebind)
        assertEquals(LensTarget.DefaultBack, to1x.lensTarget)
        assertEquals(1.0f, to1x.targetZoomRatio, 0.001f)

        val to2x = CameraPolicy.resolvePresetSelection(
            requestedPreset = LensPreset.ZOOM_2X,
            currentPreset = LensPreset.ULTRA_WIDE,
            currentLensTarget = LensTarget.PhysicalCamera("2"),
            currentZoomRatio = 1.0f,
            facing = LensFacing.BACK,
            defaultCamera = mainBack,
            candidates = listOf(mainBack, uw)
        )
        assertTrue(to2x.applied)
        assertTrue(to2x.requiresRebind)
        assertEquals(LensTarget.DefaultBack, to2x.lensTarget)
        assertEquals(1.6f, to2x.targetZoomRatio, 0.001f)
        assertEquals("Zoom clamped to 1.6x", to2x.feedbackMessage)
    }

    @Test
    fun resetForLensFacing_resetsZoomAndTarget() {
        val frontReset = CameraPolicy.resetForLensFacing(LensFacing.FRONT)
        assertEquals(LensPreset.WIDE_1X, frontReset.selectedPreset)
        assertEquals(LensTarget.DefaultFront, frontReset.lensTarget)
        assertEquals(1.0f, frontReset.targetZoomRatio, 0.001f)
        assertTrue(frontReset.requiresRebind)

        val backReset = CameraPolicy.resetForLensFacing(LensFacing.BACK)
        assertEquals(LensPreset.WIDE_1X, backReset.selectedPreset)
        assertEquals(LensTarget.DefaultBack, backReset.lensTarget)
        assertEquals(1.0f, backReset.targetZoomRatio, 0.001f)
    }

    @Test
    fun activePresetFor_and_formatLabels_behaveConsistently() {
        val back = BackCameraDescriptor(
            id = "0",
            facing = LensFacing.BACK,
            isDefaultForFacing = true,
            minZoomRatio = 0.5f,
            maxZoomRatio = 4.0f
        )
        val options = CameraPolicy.buildLensPresetOptions(LensFacing.BACK, back, listOf(back))

        assertEquals(LensPreset.ULTRA_WIDE, CameraPolicy.activePresetFor(0.6f, LensTarget.DefaultBack, options))
        assertEquals(LensPreset.WIDE_1X, CameraPolicy.activePresetFor(1.0f, LensTarget.DefaultBack, options))
        assertEquals(LensPreset.ZOOM_2X, CameraPolicy.activePresetFor(2.0f, LensTarget.DefaultBack, options))
        assertNull(CameraPolicy.activePresetFor(3.2f, LensTarget.DefaultBack, options))
        assertEquals(LensPreset.ULTRA_WIDE, CameraPolicy.activePresetFor(1.0f, LensTarget.PhysicalCamera("2"), options))

        assertEquals("0.6x", CameraPolicy.formatZoomLabel(1.0f, isPhysicalUltraWide = true))
        assertEquals("1.0x", CameraPolicy.formatZoomLabel(1.0f))
        assertEquals("2x", CameraPolicy.formatPresetLabel(2.0f))
        assertEquals("0.6x", CameraPolicy.formatPresetLabel(0.6f))
    }

    @Test
    fun resolveExtension_appliesSupportedInPhoto_disablesInVideo_andFallsBackWhenUnsupported() {
        val supported = setOf(CameraExtensionOption.AUTO, CameraExtensionOption.HDR)

        val autoPhoto = CameraPolicy.resolveExtension(
            requestedOption = CameraExtensionOption.AUTO,
            cameraMode = CameraMode.PHOTO,
            supportedOptions = supported
        )
        assertTrue(autoPhoto.isExtensionActive)
        assertEquals(CameraExtensionOption.AUTO, autoPhoto.effectiveOption)
        assertEquals(ExtensionFallbackReason.NONE, autoPhoto.fallbackReason)

        val nightUnsupported = CameraPolicy.resolveExtension(
            requestedOption = CameraExtensionOption.NIGHT,
            cameraMode = CameraMode.PHOTO,
            supportedOptions = supported
        )
        assertFalse(nightUnsupported.isExtensionActive)
        assertEquals(CameraExtensionOption.OFF, nightUnsupported.effectiveOption)
        assertEquals(ExtensionFallbackReason.MODE_NOT_SUPPORTED_ON_LENS, nightUnsupported.fallbackReason)
        assertEquals("Night N/A • Standard", nightUnsupported.statusBadge)

        val autoInVideo = CameraPolicy.resolveExtension(
            requestedOption = CameraExtensionOption.AUTO,
            cameraMode = CameraMode.VIDEO,
            supportedOptions = supported
        )
        assertFalse(autoInVideo.isExtensionActive)
        assertEquals(CameraExtensionOption.OFF, autoInVideo.effectiveOption)
        assertEquals(ExtensionFallbackReason.VIDEO_MODE_UNSUPPORTED, autoInVideo.fallbackReason)
        assertEquals(CameraExtensionOption.AUTO, autoInVideo.requestedOption)
        assertEquals("Ext: Off (Video)", autoInVideo.statusBadge)

        val offInPhoto = CameraPolicy.resolveExtension(
            requestedOption = CameraExtensionOption.OFF,
            cameraMode = CameraMode.PHOTO,
            supportedOptions = supported
        )
        assertFalse(offInPhoto.isExtensionActive)
        assertEquals(CameraExtensionOption.OFF, offInPhoto.effectiveOption)
    }

    @Test
    fun captureQualityConfig_enforcesHighestResolutionMaxQualityAndJpeg100() {
        val config43 = CameraPolicy.resolveCaptureQualityConfig(CameraAspectRatio.RATIO_4_3)
        assertEquals(CameraAspectRatio.RATIO_4_3, config43.aspectRatio)
        assertTrue(config43.useHighestResolutionStrategy)
        assertTrue(config43.maximizeImageQuality)
        assertEquals(100, config43.jpegQuality)

        assertEquals(CameraAspectRatio.RATIO_16_9, CameraPolicy.nextAspectRatio(CameraAspectRatio.RATIO_4_3))
        assertEquals(CameraAspectRatio.RATIO_4_3, CameraPolicy.nextAspectRatio(CameraAspectRatio.RATIO_16_9))
        assertTrue(CameraPolicy.shouldEnableVideoTorch(CameraMode.VIDEO, FlashSetting.ON))
        assertFalse(CameraPolicy.shouldEnableVideoTorch(CameraMode.PHOTO, FlashSetting.ON))
    }

    @Test
    fun permissions_uncoupledPhotoFromAudio_handlesOnceAndPermanentDenial() {
        assertFalse(CameraPolicy.requiresAudioToEnterPhotoMode())
        assertFalse(CameraPolicy.shouldEnableRecordingAudio(hasMicAccess = false, isOsRecordAudioGranted = true))
        assertFalse(CameraPolicy.shouldEnableRecordingAudio(hasMicAccess = true, isOsRecordAudioGranted = false))
        assertTrue(CameraPolicy.shouldEnableRecordingAudio(hasMicAccess = true, isOsRecordAudioGranted = true))

        // "Once" grant survives ON_RESUME as long as OS is granted and Stuff is not DENY
        assertEquals(
            true to true,
            CameraPolicy.evaluateResumeAccess(
                hasEffectivePermission = false,
                isOsGranted = true,
                isStuffDenied = false,
                wasGrantedOnceInSession = true
            )
        )
        // Revoking OS permission clears "Once"
        assertEquals(
            false to false,
            CameraPolicy.evaluateResumeAccess(
                hasEffectivePermission = false,
                isOsGranted = false,
                isStuffDenied = false,
                wasGrantedOnceInSession = true
            )
        )
        // Upgrading to persistent ALLOW clears temporary "Once" flag while keeping access
        assertEquals(
            true to false,
            CameraPolicy.evaluateResumeAccess(
                hasEffectivePermission = true,
                isOsGranted = true,
                isStuffDenied = false,
                wasGrantedOnceInSession = true
            )
        )

        val initialPrompt = CameraPolicy.evaluateCameraPermissionState(
            hasCameraAccess = false,
            isOsGranted = false,
            shouldShowRationale = false,
            isStuffDenied = false,
            hasAttemptedOsRequest = false
        )
        assertEquals(PermissionUiAction.REQUEST_PERMISSION, initialPrompt.action)

        val permanentDenial = CameraPolicy.evaluateCameraPermissionState(
            hasCameraAccess = false,
            isOsGranted = false,
            shouldShowRationale = false,
            isStuffDenied = false,
            hasAttemptedOsRequest = true
        )
        assertEquals(PermissionUiAction.OPEN_SETTINGS, permanentDenial.action)
        assertTrue(permanentDenial.isOsPermanentlyDenied)
        assertEquals("Open Settings", permanentDenial.primaryButtonLabel)

        val stuffDenied = CameraPolicy.evaluateCameraPermissionState(
            hasCameraAccess = false,
            isOsGranted = false,
            shouldShowRationale = false,
            isStuffDenied = true,
            hasAttemptedOsRequest = true
        )
        assertEquals(PermissionUiAction.REQUEST_PERMISSION, stuffDenied.action)
        assertFalse(stuffDenied.isOsPermanentlyDenied)
    }

    @Test
    fun formatLabels_guardNonFiniteValuesAndPreserveNegativeSign() {
        assertEquals("1.0x", CameraPolicy.formatZoomLabel(Float.NaN))
        assertEquals("1.0x", CameraPolicy.formatZoomLabel(Float.POSITIVE_INFINITY))
        assertEquals("1.0x", CameraPolicy.formatZoomLabel(Float.NEGATIVE_INFINITY))
        assertEquals("1x", CameraPolicy.formatPresetLabel(Float.NaN))
        assertEquals("1x", CameraPolicy.formatPresetLabel(Float.POSITIVE_INFINITY))
        assertEquals("1x", CameraPolicy.formatPresetLabel(Float.NEGATIVE_INFINITY))

        assertEquals("-0.5x", CameraPolicy.formatZoomLabel(-0.5f))
        assertEquals("-1.5x", CameraPolicy.formatZoomLabel(-1.5f))
        assertEquals("0.0x", CameraPolicy.formatZoomLabel(-0.04f))
        assertEquals("-0.5x", CameraPolicy.formatPresetLabel(-0.5f))
        assertEquals("-1x", CameraPolicy.formatPresetLabel(-1.0f))

        val clamped197 = BackCameraDescriptor(
            id = "0",
            facing = LensFacing.BACK,
            isDefaultForFacing = true,
            minZoomRatio = 1.0f,
            maxZoomRatio = 1.97f
        )
        val opts = CameraPolicy.buildLensPresetOptions(LensFacing.BACK, clamped197, listOf(clamped197))
        val twoX = opts.first { it.preset == LensPreset.ZOOM_2X }
        assertTrue(twoX.isSupported)
        assertTrue(twoX.isClamped)
        assertEquals("2x", twoX.displayLabel)
    }

    @Test
    fun zoomBounds_sanitizeZeroNegativeNonFiniteAndInvertedRanges() {
        assertNull(CameraPolicy.sanitizedZoomBounds(0f, 0f))
        assertNull(CameraPolicy.sanitizedZoomBounds(-2f, -0.5f))
        assertNull(CameraPolicy.sanitizedZoomBounds(3f, 1f))
        assertNull(CameraPolicy.sanitizedZoomBounds(0.6f, Float.POSITIVE_INFINITY))
        assertEquals(1.0f to 4.0f, CameraPolicy.sanitizedZoomBounds(Float.NaN, 4.0f))
        assertEquals(1.0f to 4.0f, CameraPolicy.sanitizedZoomBounds(-1.0f, 4.0f))

        val invalidConfigs = listOf(
            BackCameraDescriptor(id = "0", isDefaultForFacing = true, minZoomRatio = 0f, maxZoomRatio = 0f),
            BackCameraDescriptor(id = "0", isDefaultForFacing = true, minZoomRatio = -2f, maxZoomRatio = -0.5f),
            BackCameraDescriptor(id = "0", isDefaultForFacing = true, minZoomRatio = 3f, maxZoomRatio = 1f),
            BackCameraDescriptor(id = "0", isDefaultForFacing = true, minZoomRatio = Float.NaN, maxZoomRatio = Float.NaN),
            BackCameraDescriptor(id = "0", isDefaultForFacing = true, minZoomRatio = 0.6f, maxZoomRatio = Float.POSITIVE_INFINITY)
        )

        invalidConfigs.forEach { bad ->
            val uw = CameraPolicy.resolveUltraWideStrategy(LensFacing.BACK, bad, listOf(bad))
            assertEquals(UltraWideStrategy.UNSUPPORTED, uw.strategy)
            assertTrue(uw.targetZoomRatio.isFinite() && uw.targetZoomRatio > 0f)

            val opts = CameraPolicy.buildLensPresetOptions(LensFacing.BACK, bad, listOf(bad))
            val uwOpt = opts.first { it.preset == LensPreset.ULTRA_WIDE }
            val oneXOpt = opts.first { it.preset == LensPreset.WIDE_1X }
            val twoXOpt = opts.first { it.preset == LensPreset.ZOOM_2X }
            assertFalse(uwOpt.isSupported)
            assertFalse(twoXOpt.isSupported)
            assertTrue(oneXOpt.isSupported)
            assertTrue(oneXOpt.effectiveZoomRatio.isFinite() && oneXOpt.effectiveZoomRatio > 0f)
            assertEquals(1.0f, oneXOpt.effectiveZoomRatio, 0.001f)
        }
    }

    @Test
    fun physicalUltraWide_rejectsMacroFalsePositivesAndPrefersIntrinsicUltraWide() {
        val main4mm = BackCameraDescriptor(
            id = "0",
            facing = LensFacing.BACK,
            isDefaultForFacing = true,
            minFocalLengthMm = 4.0f,
            intrinsicZoomRatio = 1.0f
        )
        val macro28mm = BackCameraDescriptor(
            id = "3",
            facing = LensFacing.BACK,
            isDefaultForFacing = false,
            minFocalLengthMm = 2.8f,
            intrinsicZoomRatio = 1.0f
        )
        val macro23mm = BackCameraDescriptor(
            id = "4",
            facing = LensFacing.BACK,
            isDefaultForFacing = false,
            minFocalLengthMm = 2.3f,
            intrinsicZoomRatio = 1.0f
        )
        val tele10mm = BackCameraDescriptor(
            id = "5",
            facing = LensFacing.BACK,
            isDefaultForFacing = false,
            minFocalLengthMm = 10.0f,
            intrinsicZoomRatio = 2.5f
        )
        val uwIntrinsicOnly = BackCameraDescriptor(
            id = "2",
            facing = LensFacing.BACK,
            isDefaultForFacing = false,
            minFocalLengthMm = null,
            intrinsicZoomRatio = 0.6f
        )

        // 2.8mm macro vs 4.0mm main (0.70) must NOT be classified as UW
        assertNull(
            CameraPolicy.findPhysicalUltraWideCandidate(
                main4mm,
                listOf(main4mm, macro28mm, tele10mm)
            )
        )
        // 2.3mm macro vs 4.0mm main (0.575) must NOT be classified as UW
        assertNull(
            CameraPolicy.findPhysicalUltraWideCandidate(
                main4mm,
                listOf(main4mm, macro23mm, tele10mm)
            )
        )
        // Explicit intrinsicZoomRatio <= 0.85f UW beats macro without focal length on UW
        val picked = CameraPolicy.findPhysicalUltraWideCandidate(
            main4mm,
            listOf(main4mm, macro23mm, uwIntrinsicOnly)
        )
        assertEquals("2", picked?.id)
    }

    @Test
    fun activePresetFor_handlesBoundaryOverlapAndNearMaxTwoX() {
        val min094 = BackCameraDescriptor(
            id = "0",
            facing = LensFacing.BACK,
            isDefaultForFacing = true,
            minZoomRatio = 0.94f,
            maxZoomRatio = 4.0f
        )
        val opts094 = CameraPolicy.buildLensPresetOptions(LensFacing.BACK, min094, listOf(min094))
        assertFalse(opts094.first { it.preset == LensPreset.ULTRA_WIDE }.isSupported)
        assertEquals(
            LensPreset.WIDE_1X,
            CameraPolicy.activePresetFor(1.0f, LensTarget.DefaultBack, opts094)
        )

        val min095 = min094.copy(minZoomRatio = 0.95f)
        val opts095 = CameraPolicy.buildLensPresetOptions(LensFacing.BACK, min095, listOf(min095))
        assertFalse(opts095.first { it.preset == LensPreset.ULTRA_WIDE }.isSupported)
        assertEquals(
            LensPreset.WIDE_1X,
            CameraPolicy.activePresetFor(1.0f, LensTarget.DefaultBack, opts095)
        )

        val min090 = min094.copy(minZoomRatio = 0.90f)
        val opts090 = CameraPolicy.buildLensPresetOptions(LensFacing.BACK, min090, listOf(min090))
        assertTrue(opts090.first { it.preset == LensPreset.ULTRA_WIDE }.isSupported)
        assertEquals(
            LensPreset.WIDE_1X,
            CameraPolicy.activePresetFor(1.0f, LensTarget.DefaultBack, opts090)
        )
        assertEquals(
            LensPreset.ULTRA_WIDE,
            CameraPolicy.activePresetFor(0.90f, LensTarget.DefaultBack, opts090)
        )

        val max106 = BackCameraDescriptor(
            id = "0",
            facing = LensFacing.BACK,
            isDefaultForFacing = true,
            minZoomRatio = 1.0f,
            maxZoomRatio = 1.06f
        )
        val opts106 = CameraPolicy.buildLensPresetOptions(LensFacing.BACK, max106, listOf(max106))
        assertTrue(opts106.first { it.preset == LensPreset.ZOOM_2X }.isSupported)
        assertEquals(
            LensPreset.ZOOM_2X,
            CameraPolicy.activePresetFor(1.06f, LensTarget.DefaultBack, opts106)
        )
        assertEquals(
            LensPreset.WIDE_1X,
            CameraPolicy.activePresetFor(1.0f, LensTarget.DefaultBack, opts106)
        )
        assertNull(CameraPolicy.activePresetFor(Float.NaN, LensTarget.DefaultBack, opts106))
    }
}
