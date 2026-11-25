package com.eli.notes.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.yilai.stuff.core.StuffThemeHelper

private val DarkColorScheme = darkColorScheme(
    primary = NotesPrimaryDark,
    onPrimary = NotesOnPrimaryDark,
    primaryContainer = NotesPrimaryContainerDark,
    onPrimaryContainer = NotesOnPrimaryContainerDark,
    secondary = NotesSecondaryDark,
    onSecondary = NotesOnSecondaryDark,
    secondaryContainer = NotesSecondaryContainerDark,
    onSecondaryContainer = NotesOnSecondaryContainerDark,
    tertiary = NotesTertiaryDark,
    onTertiary = NotesOnTertiaryDark,
    tertiaryContainer = NotesTertiaryContainerDark,
    onTertiaryContainer = NotesOnTertiaryContainerDark,
    background = NotesBackgroundDark,
    surface = NotesSurfaceDark,
    surfaceContainer = NotesSurfaceContainerDark
)

private val LightColorScheme = lightColorScheme(
    primary = NotesPrimaryLight,
    onPrimary = NotesOnPrimaryLight,
    primaryContainer = NotesPrimaryContainerLight,
    onPrimaryContainer = NotesOnPrimaryContainerLight,
    secondary = NotesSecondaryLight,
    onSecondary = NotesOnSecondaryLight,
    secondaryContainer = NotesSecondaryContainerLight,
    onSecondaryContainer = NotesOnSecondaryContainerLight,
    tertiary = NotesTertiaryLight,
    onTertiary = NotesOnTertiaryLight,
    tertiaryContainer = NotesTertiaryContainerLight,
    onTertiaryContainer = NotesOnTertiaryContainerLight,
    background = NotesBackgroundLight,
    surface = NotesSurfaceLight,
    surfaceContainer = NotesSurfaceContainerLight
)

@Composable
fun NotesTheme(
    darkTheme: Boolean = StuffThemeHelper.isDarkTheme(),
    dynamicColor: Boolean = StuffThemeHelper.useDynamicColor(),
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context.findActivity()
            if (activity != null) {
                val controller = WindowCompat.getInsetsController(activity.window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
