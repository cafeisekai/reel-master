package com.kerneldroid.karchiver.text.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

internal object KtIcons {

    val ArrowBack: ImageVector by lazy {
        icon("ArrowBack", autoMirror = true) {
            moveTo(19f, 11f)
            horizontalLineTo(7.83f)
            lineToRelative(4.88f, -4.88f)
            curveToRelative(0.39f, -0.39f, 0.39f, -1.03f, 0f, -1.42f)
            curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
            lineToRelative(-6.59f, 6.59f)
            curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
            lineToRelative(6.59f, 6.59f)
            curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
            curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f)
            lineTo(7.83f, 13f)
            horizontalLineTo(19f)
            curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
            reflectiveCurveToRelative(-0.45f, -1f, -1f, -1f)
            close()
        }
    }

    val Undo: ImageVector by lazy {
        icon("Undo", autoMirror = true) {
            moveTo(12.5f, 8f)
            curveToRelative(-2.65f, 0f, -5.05f, 0.99f, -6.9f, 2.6f)
            lineTo(3.71f, 8.71f)
            curveTo(3.08f, 8.08f, 2f, 8.52f, 2f, 9.41f)
            verticalLineTo(15f)
            curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
            horizontalLineToRelative(5.59f)
            curveToRelative(0.89f, 0f, 1.34f, -1.08f, 0.71f, -1.71f)
            lineToRelative(-1.91f, -1.91f)
            curveToRelative(1.39f, -1.16f, 3.16f, -1.88f, 5.12f, -1.88f)
            curveToRelative(3.16f, 0f, 5.89f, 1.84f, 7.19f, 4.5f)
            curveToRelative(0.27f, 0.56f, 0.91f, 0.84f, 1.5f, 0.64f)
            curveToRelative(0.71f, -0.23f, 1.07f, -1.04f, 0.75f, -1.72f)
            curveTo(20.23f, 10.42f, 16.65f, 8f, 12.5f, 8f)
            close()
        }
    }

    val Redo: ImageVector by lazy {
        icon("Redo", autoMirror = true) {
            moveTo(18.4f, 10.6f)
            curveTo(16.55f, 8.99f, 14.15f, 8f, 11.5f, 8f)
            curveToRelative(-4.16f, 0f, -7.74f, 2.42f, -9.44f, 5.93f)
            curveToRelative(-0.32f, 0.67f, 0.04f, 1.49f, 0.75f, 1.72f)
            curveToRelative(0.59f, 0.19f, 1.23f, -0.09f, 1.5f, -0.64f)
            curveToRelative(1.3f, -2.66f, 4.03f, -4.5f, 7.19f, -4.5f)
            curveToRelative(1.95f, 0f, 3.73f, 0.72f, 5.12f, 1.88f)
            lineToRelative(-1.91f, 1.91f)
            curveToRelative(-0.63f, 0.63f, -0.19f, 1.71f, 0.7f, 1.71f)
            horizontalLineTo(21f)
            curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
            verticalLineTo(9.41f)
            curveToRelative(0f, -0.89f, -1.08f, -1.34f, -1.71f, -0.71f)
            lineTo(18.4f, 10.6f)
            close()
        }
    }

    val Close: ImageVector by lazy {
        icon("Close") {
            moveTo(18.3f, 5.71f)
            curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
            lineTo(12f, 10.59f)
            lineTo(7.11f, 5.7f)
            curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
            curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
            lineTo(10.59f, 12f)
            lineTo(5.7f, 16.89f)
            curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
            curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
            lineTo(12f, 13.41f)
            lineToRelative(4.89f, 4.89f)
            curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
            curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f)
            lineTo(13.41f, 12f)
            lineToRelative(4.89f, -4.89f)
            curveToRelative(0.38f, -0.38f, 0.38f, -1.02f, 0f, -1.4f)
            close()
        }
    }

    val Edit: ImageVector by lazy {
        icon("Edit") {
            moveTo(3f, 17.46f)
            verticalLineToRelative(3.04f)
            curveToRelative(0f, 0.28f, 0.22f, 0.5f, 0.5f, 0.5f)
            horizontalLineToRelative(3.04f)
            curveToRelative(0.13f, 0f, 0.26f, -0.05f, 0.35f, -0.15f)
            lineTo(17.81f, 9.94f)
            lineToRelative(-3.75f, -3.75f)
            lineTo(3.15f, 17.1f)
            curveToRelative(-0.1f, 0.1f, -0.15f, 0.22f, -0.15f, 0.36f)
            close()
            moveTo(20.71f, 7.04f)
            curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f)
            lineToRelative(-2.34f, -2.34f)
            curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
            lineToRelative(-1.83f, 1.83f)
            lineToRelative(3.75f, 3.75f)
            lineToRelative(1.83f, -1.83f)
            close()
        }
    }

    val Visibility: ImageVector by lazy {
        icon("Visibility") {
            moveTo(12f, 4.5f)
            curveTo(7f, 4.5f, 2.73f, 7.61f, 1f, 12f)
            curveToRelative(1.73f, 4.39f, 6f, 7.5f, 11f, 7.5f)
            reflectiveCurveToRelative(9.27f, -3.11f, 11f, -7.5f)
            curveToRelative(-1.73f, -4.39f, -6f, -7.5f, -11f, -7.5f)
            close()
            moveTo(12f, 17f)
            curveToRelative(-2.76f, 0f, -5f, -2.24f, -5f, -5f)
            reflectiveCurveToRelative(2.24f, -5f, 5f, -5f)
            reflectiveCurveToRelative(5f, 2.24f, 5f, 5f)
            reflectiveCurveToRelative(-2.24f, 5f, -5f, 5f)
            close()
            moveTo(12f, 9f)
            curveToRelative(-1.66f, 0f, -3f, 1.34f, -3f, 3f)
            reflectiveCurveToRelative(1.34f, 3f, 3f, 3f)
            reflectiveCurveToRelative(3f, -1.34f, 3f, -3f)
            reflectiveCurveToRelative(-1.34f, -3f, -3f, -3f)
            close()
        }
    }

    val Search: ImageVector by lazy {
        icon("Search") {
            moveTo(15.5f, 14f)
            horizontalLineToRelative(-0.79f)
            lineToRelative(-0.28f, -0.27f)
            curveToRelative(1.2f, -1.4f, 1.82f, -3.31f, 1.48f, -5.34f)
            curveToRelative(-0.47f, -2.78f, -2.79f, -5f, -5.59f, -5.34f)
            curveToRelative(-4.23f, -0.52f, -7.79f, 3.04f, -7.27f, 7.27f)
            curveToRelative(0.34f, 2.8f, 2.56f, 5.12f, 5.34f, 5.59f)
            curveToRelative(2.03f, 0.34f, 3.94f, -0.28f, 5.34f, -1.48f)
            lineToRelative(0.27f, 0.28f)
            verticalLineToRelative(0.79f)
            lineToRelative(4.25f, 4.25f)
            curveToRelative(0.41f, 0.41f, 1.08f, 0.41f, 1.49f, 0f)
            curveToRelative(0.41f, -0.41f, 0.41f, -1.08f, 0f, -1.49f)
            lineTo(15.5f, 14f)
            close()
            moveTo(9.5f, 14f)
            curveTo(7.01f, 14f, 5f, 11.99f, 5f, 9.5f)
            reflectiveCurveTo(7.01f, 5f, 9.5f, 5f)
            reflectiveCurveTo(14f, 7.01f, 14f, 9.5f)
            reflectiveCurveTo(11.99f, 14f, 9.5f, 14f)
            close()
        }
    }

    val Save: ImageVector by lazy {
        icon("Save") {
            moveTo(17.59f, 3.59f)
            curveTo(17.21f, 3.21f, 16.7f, 3f, 16.17f, 3f)
            horizontalLineTo(5f)
            curveToRelative(-1.11f, 0f, -2f, 0.9f, -2f, 2f)
            verticalLineToRelative(14f)
            curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
            horizontalLineToRelative(14f)
            curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
            verticalLineTo(7.83f)
            curveToRelative(0f, -0.53f, -0.21f, -1.04f, -0.59f, -1.41f)
            lineToRelative(-2.82f, -2.83f)
            close()
            moveTo(12f, 19f)
            curveToRelative(-1.66f, 0f, -3f, -1.34f, -3f, -3f)
            reflectiveCurveToRelative(1.34f, -3f, 3f, -3f)
            reflectiveCurveToRelative(3f, 1.34f, 3f, 3f)
            reflectiveCurveToRelative(-1.34f, 3f, -3f, 3f)
            close()
            moveTo(13f, 9f)
            horizontalLineTo(7f)
            curveToRelative(-1.1f, 0f, -2f, -0.9f, -2f, -2f)
            reflectiveCurveToRelative(0.9f, -2f, 2f, -2f)
            horizontalLineToRelative(6f)
            curveToRelative(1.1f, 0f, 2f, 0.9f, 2f, 2f)
            reflectiveCurveToRelative(-0.9f, 2f, -2f, 2f)
            close()
        }
    }

    val MoreVert: ImageVector by lazy {
        icon("MoreVert") {
            moveTo(12f, 8f)
            curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
            reflectiveCurveToRelative(-0.9f, -2f, -2f, -2f)
            reflectiveCurveToRelative(-2f, 0.9f, -2f, 2f)
            reflectiveCurveToRelative(0.9f, 2f, 2f, 2f)
            close()
            moveTo(12f, 10f)
            curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
            reflectiveCurveToRelative(0.9f, 2f, 2f, 2f)
            reflectiveCurveToRelative(2f, -0.9f, 2f, -2f)
            reflectiveCurveToRelative(-0.9f, -2f, -2f, -2f)
            close()
            moveTo(12f, 16f)
            curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
            reflectiveCurveToRelative(0.9f, 2f, 2f, 2f)
            reflectiveCurveToRelative(2f, -0.9f, 2f, -2f)
            reflectiveCurveToRelative(-0.9f, -2f, -2f, -2f)
            close()
        }
    }

    val Shield: ImageVector by lazy {
        icon("Shield") {
            moveTo(12f, 1f)
            lineTo(3f, 5f)
            verticalLineToRelative(6f)
            curveToRelative(0f, 5.55f, 3.84f, 10.74f, 9f, 12f)
            curveToRelative(5.16f, -1.26f, 9f, -6.45f, 9f, -12f)
            verticalLineTo(5f)
            lineToRelative(-9f, -4f)
            close()
        }
    }

    val Lock: ImageVector by lazy {
        icon("Lock") {
            moveTo(18f, 8f)
            horizontalLineToRelative(-1f)
            verticalLineTo(6f)
            curveToRelative(0f, -2.76f, -2.24f, -5f, -5f, -5f)
            reflectiveCurveTo(7f, 3.24f, 7f, 6f)
            verticalLineToRelative(2f)
            horizontalLineTo(6f)
            curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
            verticalLineToRelative(10f)
            curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
            horizontalLineToRelative(12f)
            curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
            verticalLineTo(10f)
            curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
            close()
            moveTo(12f, 17f)
            curveToRelative(-1.1f, 0f, -2f, -0.9f, -2f, -2f)
            reflectiveCurveToRelative(0.9f, -2f, 2f, -2f)
            reflectiveCurveToRelative(2f, 0.9f, 2f, 2f)
            reflectiveCurveToRelative(-0.9f, 2f, -2f, 2f)
            close()
            moveTo(15.1f, 8f)
            horizontalLineTo(8.9f)
            verticalLineTo(6f)
            curveToRelative(0f, -1.71f, 1.39f, -3.1f, 3.1f, -3.1f)
            curveToRelative(1.71f, 0f, 3.1f, 1.39f, 3.1f, 3.1f)
            verticalLineToRelative(2f)
            close()
        }
    }

    val KeyboardArrowUp: ImageVector by lazy {
        icon("KeyboardArrowUp") {
            moveTo(8.12f, 14.71f)
            lineTo(12f, 10.83f)
            lineToRelative(3.88f, 3.88f)
            curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
            curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f)
            lineTo(12.7f, 8.71f)
            curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
            lineTo(6.7f, 13.3f)
            curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
            curveToRelative(0.39f, 0.38f, 1.03f, 0.39f, 1.42f, 0f)
            close()
        }
    }

    val KeyboardArrowDown: ImageVector by lazy {
        icon("KeyboardArrowDown") {
            moveTo(8.12f, 9.29f)
            lineTo(12f, 13.17f)
            lineToRelative(3.88f, -3.88f)
            curveToRelative(0.39f, -0.39f, 1.02f, -0.39f, 1.41f, 0f)
            curveToRelative(0.39f, 0.39f, 0.39f, 1.02f, 0f, 1.41f)
            lineToRelative(-4.59f, 4.59f)
            curveToRelative(-0.39f, 0.39f, -1.02f, 0.39f, -1.41f, 0f)
            lineTo(6.7f, 10.7f)
            curveToRelative(-0.39f, -0.39f, -0.39f, -1.02f, 0f, -1.41f)
            curveToRelative(0.39f, -0.38f, 1.03f, -0.39f, 1.42f, 0f)
            close()
        }
    }

    val FindReplace: ImageVector by lazy {
        icon("FindReplace") {
            moveTo(11f, 6f)
            curveToRelative(1.38f, 0f, 2.63f, 0.56f, 3.54f, 1.46f)
            lineTo(12f, 10f)
            horizontalLineToRelative(6f)
            verticalLineTo(4f)
            lineToRelative(-2.05f, 2.05f)
            curveTo(14.68f, 4.78f, 12.93f, 4f, 11f, 4f)
            curveToRelative(-3.53f, 0f, -6.43f, 2.61f, -6.92f, 6f)
            horizontalLineTo(6.1f)
            curveToRelative(0.46f, -2.28f, 2.48f, -4f, 4.9f, -4f)
            close()
            moveTo(16.64f, 15.14f)
            curveToRelative(0.66f, -0.9f, 1.12f, -1.97f, 1.28f, -3.14f)
            horizontalLineTo(15.9f)
            curveToRelative(-0.46f, 2.28f, -2.48f, 4f, -4.9f, 4f)
            curveToRelative(-1.38f, 0f, -2.63f, -0.56f, -3.54f, -1.46f)
            lineTo(10f, 12f)
            horizontalLineTo(4f)
            verticalLineToRelative(6f)
            lineToRelative(2.05f, -2.05f)
            curveTo(7.32f, 17.22f, 9.07f, 18f, 11f, 18f)
            curveToRelative(1.55f, 0f, 2.98f, -0.51f, 4.14f, -1.36f)
            lineTo(20f, 21.49f)
            lineTo(21.49f, 20f)
            lineToRelative(-4.85f, -4.86f)
            close()
        }
    }

    val Folder: ImageVector by lazy {
        icon("Folder") {
            moveTo(10.59f, 4.59f)
            curveTo(10.21f, 4.21f, 9.7f, 4f, 9.17f, 4f)
            horizontalLineTo(4f)
            curveToRelative(-1.1f, 0f, -1.99f, 0.9f, -1.99f, 2f)
            lineTo(2f, 18f)
            curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
            horizontalLineToRelative(16f)
            curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
            verticalLineTo(8f)
            curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
            horizontalLineToRelative(-8f)
            lineToRelative(-1.41f, -1.41f)
            close()
        }
    }

    val FolderOpen: ImageVector by lazy {
        icon("FolderOpen") {
            moveTo(20f, 6f)
            horizontalLineToRelative(-8f)
            lineToRelative(-1.41f, -1.41f)
            curveTo(10.21f, 4.21f, 9.7f, 4f, 9.17f, 4f)
            horizontalLineTo(4f)
            curveToRelative(-1.1f, 0f, -1.99f, 0.9f, -1.99f, 2f)
            lineTo(2f, 18f)
            curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
            horizontalLineToRelative(16f)
            curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
            verticalLineTo(8f)
            curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
            close()
            moveTo(19f, 18f)
            horizontalLineTo(5f)
            curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
            verticalLineTo(9f)
            curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f)
            horizontalLineToRelative(14f)
            curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f)
            verticalLineToRelative(8f)
            curveToRelative(0f, 0.55f, -0.45f, 1f, -1f, 1f)
            close()
        }
    }

    private inline fun icon(
        name: String,
        autoMirror: Boolean = false,
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = autoMirror
    ).apply {
        path(fill = SolidColor(Color.Black)) { block() }
    }.build()
}
