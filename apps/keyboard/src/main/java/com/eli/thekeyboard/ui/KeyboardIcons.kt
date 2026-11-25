package com.eli.thekeyboard.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Custom crisp vector icons for the keyboard and companion app.
 * Self-contained with zero external icon-pack bloat.
 */
object KeyboardIcons {

    val ShiftOutline: ImageVector by lazy {
        ImageVector.Builder("ShiftOutline", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 4f)
                lineTo(4f, 13f)
                lineTo(8.5f, 13f)
                lineTo(8.5f, 19f)
                lineTo(15.5f, 19f)
                lineTo(15.5f, 13f)
                lineTo(20f, 13f)
                close()
            }
        }.build()
    }

    val ShiftFilled: ImageVector by lazy {
        ImageVector.Builder("ShiftFilled", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero
            ) {
                moveTo(12f, 4f)
                lineTo(4f, 13f)
                lineTo(8.5f, 13f)
                lineTo(8.5f, 19f)
                lineTo(15.5f, 19f)
                lineTo(15.5f, 13f)
                lineTo(20f, 13f)
                close()
            }
        }.build()
    }

    val CapsLock: ImageVector by lazy {
        ImageVector.Builder("CapsLock", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 3f)
                lineTo(4.5f, 11.5f)
                lineTo(8.5f, 11.5f)
                lineTo(8.5f, 16.5f)
                lineTo(15.5f, 16.5f)
                lineTo(15.5f, 11.5f)
                lineTo(19.5f, 11.5f)
                close()
                moveTo(8.5f, 18.5f)
                lineTo(15.5f, 18.5f)
                lineTo(15.5f, 21f)
                lineTo(8.5f, 21f)
                close()
            }
        }.build()
    }

    val Backspace: ImageVector by lazy {
        ImageVector.Builder("Backspace", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(21f, 6f)
                lineTo(8.5f, 6f)
                lineTo(3f, 12f)
                lineTo(8.5f, 18f)
                lineTo(21f, 18f)
                close()
                moveTo(11.5f, 9.5f)
                lineTo(16.5f, 14.5f)
                moveTo(16.5f, 9.5f)
                lineTo(11.5f, 14.5f)
            }
        }.build()
    }

    val EnterReturn: ImageVector by lazy {
        ImageVector.Builder("EnterReturn", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(19f, 7f)
                lineTo(19f, 13f)
                lineTo(5f, 13f)
                moveTo(9f, 9f)
                lineTo(5f, 13f)
                lineTo(9f, 17f)
            }
        }.build()
    }

    val Search: ImageVector by lazy {
        ImageVector.Builder("Search", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(16f, 16f)
                lineTo(20.5f, 20.5f)
            }
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.1f
            ) {
                moveTo(11f, 4.5f)
                arcTo(6.5f, 6.5f, 0f, true, true, 10.99f, 4.5f)
                close()
            }
        }.build()
    }

    val Send: ImageVector by lazy {
        ImageVector.Builder("Send", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = SolidColor(Color.Black)
            ) {
                moveTo(3f, 20f)
                lineTo(21f, 12f)
                lineTo(3f, 4f)
                lineTo(3f, 10f)
                lineTo(15f, 12f)
                lineTo(3f, 14f)
                close()
            }
        }.build()
    }

    val CheckDone: ImageVector by lazy {
        ImageVector.Builder("CheckDone", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.3f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 12.5f)
                lineTo(10f, 17.5f)
                lineTo(19.5f, 7f)
            }
        }.build()
    }

    val ArrowForward: ImageVector by lazy {
        ImageVector.Builder("ArrowForward", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 12f)
                lineTo(19f, 12f)
                moveTo(13f, 6f)
                lineTo(19f, 12f)
                lineTo(13f, 18f)
            }
        }.build()
    }

    val ArrowBack: ImageVector by lazy {
        ImageVector.Builder("ArrowBack", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(19f, 12f)
                lineTo(5f, 12f)
                moveTo(11f, 6f)
                lineTo(5f, 12f)
                lineTo(11f, 18f)
            }
        }.build()
    }

    val ArrowUp: ImageVector by lazy {
        ImageVector.Builder("ArrowUp", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 19f)
                lineTo(12f, 5f)
                moveTo(6f, 11f)
                lineTo(12f, 5f)
                lineTo(18f, 11f)
            }
        }.build()
    }

    val ArrowDown: ImageVector by lazy {
        ImageVector.Builder("ArrowDown", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 5f)
                lineTo(12f, 19f)
                moveTo(6f, 13f)
                lineTo(12f, 19f)
                lineTo(18f, 13f)
            }
        }.build()
    }

    val ChevronDown: ImageVector by lazy {
        ImageVector.Builder("ChevronDown", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6f, 9f)
                lineTo(12f, 15f)
                lineTo(18f, 9f)
            }
        }.build()
    }

    val ChevronUp: ImageVector by lazy {
        ImageVector.Builder("ChevronUp", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(6f, 15f)
                lineTo(12f, 9f)
                lineTo(18f, 15f)
            }
        }.build()
    }

    val EmojiFace: ImageVector by lazy {
        ImageVector.Builder("EmojiFace", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f
            ) {
                moveTo(12f, 3f)
                arcTo(9f, 9f, 0f, true, true, 11.99f, 3f)
                close()
            }
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(8.5f, 14.5f)
                quadTo(12f, 18f, 15.5f, 14.5f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(9f, 9.5f)
                arcTo(1.3f, 1.3f, 0f, true, true, 8.99f, 9.5f)
                close()
                moveTo(15f, 9.5f)
                arcTo(1.3f, 1.3f, 0f, true, true, 14.99f, 9.5f)
                close()
            }
        }.build()
    }

    val Clipboard: ImageVector by lazy {
        ImageVector.Builder("Clipboard", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9f, 5f)
                lineTo(6f, 5f)
                lineTo(6f, 20f)
                lineTo(18f, 20f)
                lineTo(18f, 5f)
                lineTo(15f, 5f)
                moveTo(9f, 3.5f)
                lineTo(15f, 3.5f)
                lineTo(15f, 6.5f)
                lineTo(9f, 6.5f)
                close()
            }
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(9f, 11f)
                lineTo(15f, 11f)
                moveTo(9f, 15f)
                lineTo(13f, 15f)
            }
        }.build()
    }

    val CursorEdit: ImageVector by lazy {
        ImageVector.Builder("CursorEdit", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3f)
                lineTo(12f, 21f)
                moveTo(9f, 3f)
                lineTo(15f, 3f)
                moveTo(9f, 21f)
                lineTo(15f, 21f)
                moveTo(7f, 9f)
                lineTo(4f, 12f)
                lineTo(7f, 15f)
                moveTo(17f, 9f)
                lineTo(20f, 12f)
                lineTo(17f, 15f)
            }
        }.build()
    }

    val Globe: ImageVector by lazy {
        ImageVector.Builder("Globe", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f
            ) {
                moveTo(12f, 3f)
                arcTo(9f, 9f, 0f, true, true, 11.99f, 3f)
                close()
                moveTo(3.5f, 12f)
                lineTo(20.5f, 12f)
                moveTo(12f, 3f)
                quadTo(7.5f, 12f, 12f, 21f)
                moveTo(12f, 3f)
                quadTo(16.5f, 12f, 12f, 21f)
            }
        }.build()
    }

    val OneHanded: ImageVector by lazy {
        ImageVector.Builder("OneHanded", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 5f)
                lineTo(20f, 5f)
                lineTo(20f, 19f)
                lineTo(4f, 19f)
                close()
                moveTo(10f, 10f)
                lineTo(18f, 10f)
                lineTo(18f, 17f)
                lineTo(10f, 17f)
                close()
            }
        }.build()
    }

    val SettingsGear: ImageVector by lazy {
        ImageVector.Builder("SettingsGear", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f
            ) {
                moveTo(12f, 8.5f)
                arcTo(3.5f, 3.5f, 0f, true, true, 11.99f, 8.5f)
                close()
                moveTo(12f, 3.5f)
                arcTo(8.5f, 8.5f, 0f, true, true, 11.99f, 3.5f)
                close()
            }
        }.build()
    }

    val Pin: ImageVector by lazy {
        ImageVector.Builder("Pin", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9f, 4f)
                lineTo(15f, 4f)
                lineTo(14f, 10f)
                lineTo(17f, 13f)
                lineTo(7f, 13f)
                lineTo(10f, 10f)
                close()
                moveTo(12f, 13f)
                lineTo(12f, 20f)
            }
        }.build()
    }

    val TrashDelete: ImageVector by lazy {
        ImageVector.Builder("TrashDelete", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 7f)
                lineTo(19f, 7f)
                moveTo(9f, 7f)
                lineTo(9f, 4.5f)
                lineTo(15f, 4.5f)
                lineTo(15f, 7f)
                moveTo(7f, 7f)
                lineTo(8f, 19.5f)
                lineTo(16f, 19.5f)
                lineTo(17f, 7f)
            }
        }.build()
    }

    val Close: ImageVector by lazy {
        ImageVector.Builder("Close", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(6f, 6f)
                lineTo(18f, 18f)
                moveTo(18f, 6f)
                lineTo(6f, 18f)
            }
        }.build()
    }

    val Mic: ImageVector by lazy {
        ImageVector.Builder("Mic", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(9.5f, 6.5f)
                arcTo(2.5f, 2.5f, 0f, false, true, 14.5f, 6.5f)
                lineTo(14.5f, 11.5f)
                arcTo(2.5f, 2.5f, 0f, false, true, 9.5f, 11.5f)
                close()
                moveTo(6.5f, 11.5f)
                arcTo(5.5f, 5.5f, 0f, false, false, 17.5f, 11.5f)
                moveTo(12f, 17f)
                lineTo(12f, 20.5f)
                moveTo(9f, 20.5f)
                lineTo(15f, 20.5f)
            }
        }.build()
    }

    val Resize: ImageVector by lazy {
        ImageVector.Builder("Resize", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(15f, 4f)
                lineTo(20f, 4f)
                lineTo(20f, 9f)
                moveTo(20f, 4f)
                lineTo(13.5f, 10.5f)
                moveTo(9f, 20f)
                lineTo(4f, 20f)
                lineTo(4f, 15f)
                moveTo(4f, 20f)
                lineTo(10.5f, 13.5f)
            }
        }.build()
    }

    val Reset: ImageVector by lazy {
        ImageVector.Builder("Reset", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4.5f, 12f)
                arcTo(7.5f, 7.5f, 0f, true, true, 6.7f, 17.3f)
                moveTo(4.5f, 6.5f)
                lineTo(4.5f, 12f)
                lineTo(10f, 12f)
            }
        }.build()
    }
}
