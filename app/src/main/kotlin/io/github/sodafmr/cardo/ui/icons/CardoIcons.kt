package io.github.sodafmr.cardo.ui.icons

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.unit.dp

/**
 * Every icon Cardo draws, in one place: the panel, its cards and the app screens share this set.
 *
 * The glyphs are Material Icons (Rounded), copied from `androidx.compose.material:material-icons-extended` 1.7.8.
 * Material Symbols / Icons are © Google, licensed under the Apache License 2.0 (the same licence as the Compose
 * libraries already shipped); the licences screen credits them. Copying only the paths we use keeps the multi-megabyte
 * icon library out of the debug APK and off the compile classpath.
 *
 * Add new icons here (one `by lazy` property each) instead of per-screen copies.
 */
internal object CardoIcons {
    val Keyboard: ImageVector by lazy {
        icon("Keyboard", autoMirror = false) {
            materialPath {
                moveTo(20f, 5f)
                lineTo(4f, 5f)
                curveToRelative(-1.1f, 0f, -1.99f, 0.9f, -1.99f, 2f)
                lineTo(2f, 17f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
                horizontalLineToRelative(16f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                lineTo(22f, 7f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
                close()
                moveTo(11f, 8f)
                horizontalLineToRelative(2f)
                verticalLineToRelative(2f)
                horizontalLineToRelative(-2f)
                lineTo(11f, 8f)
                close()
                moveTo(11f, 11f)
                horizontalLineToRelative(2f)
                verticalLineToRelative(2f)
                horizontalLineToRelative(-2f)
                verticalLineToRelative(-2f)
                close()
                moveTo(8f, 8f)
                horizontalLineToRelative(2f)
                verticalLineToRelative(2f)
                lineTo(8f, 10f)
                lineTo(8f, 8f)
                close()
                moveTo(8f, 11f)
                horizontalLineToRelative(2f)
                verticalLineToRelative(2f)
                lineTo(8f, 13f)
                verticalLineToRelative(-2f)
                close()
                moveTo(7f, 13f)
                lineTo(5f, 13f)
                verticalLineToRelative(-2f)
                horizontalLineToRelative(2f)
                verticalLineToRelative(2f)
                close()
                moveTo(7f, 10f)
                lineTo(5f, 10f)
                lineTo(5f, 8f)
                horizontalLineToRelative(2f)
                verticalLineToRelative(2f)
                close()
                moveTo(15f, 17f)
                lineTo(9f, 17f)
                curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                reflectiveCurveToRelative(0.45f, -1f, 1f, -1f)
                horizontalLineToRelative(6f)
                curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f)
                reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f)
                close()
                moveTo(16f, 13f)
                horizontalLineToRelative(-2f)
                verticalLineToRelative(-2f)
                horizontalLineToRelative(2f)
                verticalLineToRelative(2f)
                close()
                moveTo(16f, 10f)
                horizontalLineToRelative(-2f)
                lineTo(14f, 8f)
                horizontalLineToRelative(2f)
                verticalLineToRelative(2f)
                close()
                moveTo(19f, 13f)
                horizontalLineToRelative(-2f)
                verticalLineToRelative(-2f)
                horizontalLineToRelative(2f)
                verticalLineToRelative(2f)
                close()
                moveTo(19f, 10f)
                horizontalLineToRelative(-2f)
                lineTo(17f, 8f)
                horizontalLineToRelative(2f)
                verticalLineToRelative(2f)
                close()
            }
        }
    }

    val Close: ImageVector by lazy {
        icon("Close", autoMirror = false) {
            materialPath {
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
    }

    val Timer: ImageVector by lazy {
        icon("Timer", autoMirror = false) {
            materialPath {
                moveTo(10f, 3f)
                horizontalLineToRelative(4f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
                horizontalLineToRelative(-4f)
                curveTo(9.45f, 1f, 9f, 1.45f, 9f, 2f)
                curveTo(9f, 2.55f, 9.45f, 3f, 10f, 3f)
                close()
            }
            materialPath {
                moveTo(19.03f, 7.39f)
                lineToRelative(0.75f, -0.75f)
                curveToRelative(0.38f, -0.38f, 0.39f, -1.01f, 0f, -1.4f)
                curveToRelative(0f, 0f, -0.01f, -0.01f, -0.01f, -0.01f)
                curveToRelative(-0.39f, -0.39f, -1.01f, -0.38f, -1.4f, 0f)
                lineToRelative(-0.75f, 0.75f)
                curveTo(16.07f, 4.74f, 14.12f, 4f, 12f, 4f)
                curveToRelative(-4.8f, 0f, -8.88f, 3.96f, -9f, 8.76f)
                curveTo(2.87f, 17.84f, 6.94f, 22f, 12f, 22f)
                curveToRelative(4.98f, 0f, 9f, -4.03f, 9f, -9f)
                curveTo(21f, 10.88f, 20.26f, 8.93f, 19.03f, 7.39f)
                close()
                moveTo(13f, 13f)
                curveToRelative(0f, 0.55f, -0.45f, 1f, -1f, 1f)
                reflectiveCurveToRelative(-1f, -0.45f, -1f, -1f)
                verticalLineTo(9f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f)
                reflectiveCurveToRelative(1f, 0.45f, 1f, 1f)
                verticalLineTo(13f)
                close()
            }
        }
    }

    val Alarm: ImageVector by lazy {
        icon("Alarm", autoMirror = false) {
            materialPath {
                moveTo(15.87f, 15.25f)
                lineToRelative(-3.37f, -2f)
                lineTo(12.5f, 8.72f)
                curveToRelative(0f, -0.4f, -0.32f, -0.72f, -0.72f, -0.72f)
                horizontalLineToRelative(-0.06f)
                curveToRelative(-0.4f, 0f, -0.72f, 0.32f, -0.72f, 0.72f)
                verticalLineToRelative(4.72f)
                curveToRelative(0f, 0.35f, 0.18f, 0.68f, 0.49f, 0.86f)
                lineToRelative(3.65f, 2.19f)
                curveToRelative(0.34f, 0.2f, 0.78f, 0.1f, 0.98f, -0.24f)
                curveToRelative(0.21f, -0.35f, 0.1f, -0.8f, -0.25f, -1f)
                close()
                moveTo(21.18f, 5.01f)
                lineTo(18.1f, 2.45f)
                curveToRelative(-0.42f, -0.35f, -1.05f, -0.3f, -1.41f, 0.13f)
                curveToRelative(-0.35f, 0.42f, -0.29f, 1.05f, 0.13f, 1.41f)
                lineToRelative(3.07f, 2.56f)
                curveToRelative(0.42f, 0.35f, 1.05f, 0.3f, 1.41f, -0.13f)
                curveToRelative(0.36f, -0.42f, 0.3f, -1.05f, -0.12f, -1.41f)
                close()
                moveTo(4.1f, 6.55f)
                lineToRelative(3.07f, -2.56f)
                curveToRelative(0.43f, -0.36f, 0.49f, -0.99f, 0.13f, -1.41f)
                curveToRelative(-0.35f, -0.43f, -0.98f, -0.48f, -1.4f, -0.13f)
                lineTo(2.82f, 5.01f)
                curveToRelative(-0.42f, 0.36f, -0.48f, 0.99f, -0.12f, 1.41f)
                curveToRelative(0.35f, 0.43f, 0.98f, 0.48f, 1.4f, 0.13f)
                close()
                moveTo(12f, 4f)
                curveToRelative(-4.97f, 0f, -9f, 4.03f, -9f, 9f)
                reflectiveCurveToRelative(4.03f, 9f, 9f, 9f)
                reflectiveCurveToRelative(9f, -4.03f, 9f, -9f)
                reflectiveCurveToRelative(-4.03f, -9f, -9f, -9f)
                close()
                moveTo(12f, 20f)
                curveToRelative(-3.86f, 0f, -7f, -3.14f, -7f, -7f)
                reflectiveCurveToRelative(3.14f, -7f, 7f, -7f)
                reflectiveCurveToRelative(7f, 3.14f, 7f, 7f)
                reflectiveCurveToRelative(-3.14f, 7f, -7f, 7f)
                close()
            }
        }
    }

    val Call: ImageVector by lazy {
        icon("Call", autoMirror = false) {
            materialPath {
                moveTo(19.23f, 15.26f)
                lineToRelative(-2.54f, -0.29f)
                curveToRelative(-0.61f, -0.07f, -1.21f, 0.14f, -1.64f, 0.57f)
                lineToRelative(-1.84f, 1.84f)
                curveToRelative(-2.83f, -1.44f, -5.15f, -3.75f, -6.59f, -6.59f)
                lineToRelative(1.85f, -1.85f)
                curveToRelative(0.43f, -0.43f, 0.64f, -1.03f, 0.57f, -1.64f)
                lineToRelative(-0.29f, -2.52f)
                curveToRelative(-0.12f, -1.01f, -0.97f, -1.77f, -1.99f, -1.77f)
                horizontalLineTo(5.03f)
                curveToRelative(-1.13f, 0f, -2.07f, 0.94f, -2f, 2.07f)
                curveToRelative(0.53f, 8.54f, 7.36f, 15.36f, 15.89f, 15.89f)
                curveToRelative(1.13f, 0.07f, 2.07f, -0.87f, 2.07f, -2f)
                verticalLineToRelative(-1.73f)
                curveToRelative(0.01f, -1.01f, -0.75f, -1.86f, -1.76f, -1.98f)
                close()
            }
        }
    }

    val Event: ImageVector by lazy {
        icon("Event", autoMirror = false) {
            materialPath {
                moveTo(16f, 13f)
                horizontalLineToRelative(-3f)
                curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f)
                verticalLineToRelative(3f)
                curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
                horizontalLineToRelative(3f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
                verticalLineToRelative(-3f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
                close()
                moveTo(16f, 3f)
                verticalLineToRelative(1f)
                lineTo(8f, 4f)
                lineTo(8f, 3f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
                reflectiveCurveToRelative(-1f, 0.45f, -1f, 1f)
                verticalLineToRelative(1f)
                lineTo(5f, 4f)
                curveToRelative(-1.11f, 0f, -1.99f, 0.9f, -1.99f, 2f)
                lineTo(3f, 20f)
                curveToRelative(0f, 1.1f, 0.89f, 2f, 2f, 2f)
                horizontalLineToRelative(14f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                lineTo(21f, 6f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
                horizontalLineToRelative(-1f)
                lineTo(18f, 3f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
                reflectiveCurveToRelative(-1f, 0.45f, -1f, 1f)
                close()
                moveTo(18f, 20f)
                lineTo(6f, 20f)
                curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                lineTo(5f, 9f)
                horizontalLineToRelative(14f)
                verticalLineToRelative(10f)
                curveToRelative(0f, 0.55f, -0.45f, 1f, -1f, 1f)
                close()
            }
        }
    }

    val Notifications: ImageVector by lazy {
        icon("Notifications", autoMirror = false) {
            materialPath {
                moveTo(12f, 22f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                horizontalLineToRelative(-4f)
                curveToRelative(0f, 1.1f, 0.89f, 2f, 2f, 2f)
                close()
                moveTo(18f, 16f)
                verticalLineToRelative(-5f)
                curveToRelative(0f, -3.07f, -1.64f, -5.64f, -4.5f, -6.32f)
                lineTo(13.5f, 4f)
                curveToRelative(0f, -0.83f, -0.67f, -1.5f, -1.5f, -1.5f)
                reflectiveCurveToRelative(-1.5f, 0.67f, -1.5f, 1.5f)
                verticalLineToRelative(0.68f)
                curveTo(7.63f, 5.36f, 6f, 7.92f, 6f, 11f)
                verticalLineToRelative(5f)
                lineToRelative(-1.29f, 1.29f)
                curveToRelative(-0.63f, 0.63f, -0.19f, 1.71f, 0.7f, 1.71f)
                horizontalLineToRelative(13.17f)
                curveToRelative(0.89f, 0f, 1.34f, -1.08f, 0.71f, -1.71f)
                lineTo(18f, 16f)
                close()
            }
        }
    }

    val StickyNote2: ImageVector by lazy {
        icon("StickyNote2", autoMirror = false) {
            materialPath {
                moveTo(19f, 3f)
                horizontalLineTo(4.99f)
                curveTo(3.89f, 3f, 3f, 3.9f, 3f, 5f)
                lineToRelative(0.01f, 14f)
                curveToRelative(0f, 1.1f, 0.89f, 2f, 1.99f, 2f)
                horizontalLineToRelative(10f)
                lineToRelative(6f, -6f)
                verticalLineTo(5f)
                curveTo(21f, 3.9f, 20.1f, 3f, 19f, 3f)
                close()
                moveTo(8f, 8f)
                horizontalLineToRelative(8f)
                curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f)
                verticalLineToRelative(0f)
                curveToRelative(0f, 0.55f, -0.45f, 1f, -1f, 1f)
                horizontalLineTo(8f)
                curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                verticalLineToRelative(0f)
                curveTo(7f, 8.45f, 7.45f, 8f, 8f, 8f)
                close()
                moveTo(11f, 14f)
                horizontalLineTo(8f)
                curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                verticalLineToRelative(0f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f)
                horizontalLineToRelative(3f)
                curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f)
                verticalLineToRelative(0f)
                curveTo(12f, 13.55f, 11.55f, 14f, 11f, 14f)
                close()
                moveTo(14f, 19.5f)
                verticalLineTo(15f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f)
                horizontalLineToRelative(4.5f)
                lineTo(14f, 19.5f)
                close()
            }
        }
    }

    val Calculate: ImageVector by lazy {
        icon("Calculate", autoMirror = false) {
            materialPath {
                moveTo(19f, 3f)
                horizontalLineTo(5f)
                curveTo(3.9f, 3f, 3f, 3.9f, 3f, 5f)
                verticalLineToRelative(14f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
                horizontalLineToRelative(14f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                verticalLineTo(5f)
                curveTo(21f, 3.9f, 20.1f, 3f, 19f, 3f)
                close()
                moveTo(13.56f, 6.53f)
                lineTo(13.56f, 6.53f)
                curveToRelative(0.29f, -0.29f, 0.77f, -0.29f, 1.06f, 0f)
                lineToRelative(0.88f, 0.88f)
                lineToRelative(0.88f, -0.88f)
                curveToRelative(0.29f, -0.29f, 0.77f, -0.29f, 1.06f, 0f)
                lineToRelative(0f, 0f)
                curveToRelative(0.29f, 0.29f, 0.29f, 0.77f, 0f, 1.06f)
                lineToRelative(-0.88f, 0.88f)
                lineToRelative(0.88f, 0.88f)
                curveToRelative(0.29f, 0.29f, 0.29f, 0.77f, 0f, 1.06f)
                verticalLineToRelative(0f)
                curveToRelative(-0.29f, 0.29f, -0.77f, 0.29f, -1.06f, 0f)
                lineTo(15.5f, 9.54f)
                lineToRelative(-0.88f, 0.88f)
                curveToRelative(-0.29f, 0.29f, -0.77f, 0.29f, -1.06f, 0f)
                lineToRelative(0f, 0f)
                curveToRelative(-0.29f, -0.29f, -0.29f, -0.77f, 0f, -1.06f)
                lineToRelative(0.88f, -0.88f)
                lineToRelative(-0.88f, -0.88f)
                curveTo(13.26f, 7.3f, 13.26f, 6.82f, 13.56f, 6.53f)
                close()
                moveTo(7f, 7.72f)
                horizontalLineToRelative(3.5f)
                curveToRelative(0.41f, 0f, 0.75f, 0.34f, 0.75f, 0.75f)
                verticalLineToRelative(0f)
                curveToRelative(0f, 0.41f, -0.34f, 0.75f, -0.75f, 0.75f)
                horizontalLineTo(7f)
                curveToRelative(-0.41f, 0f, -0.75f, -0.34f, -0.75f, -0.75f)
                verticalLineToRelative(0f)
                curveTo(6.25f, 8.06f, 6.59f, 7.72f, 7f, 7.72f)
                close()
                moveTo(10.75f, 16f)
                horizontalLineTo(9.5f)
                verticalLineToRelative(1.25f)
                curveTo(9.5f, 17.66f, 9.16f, 18f, 8.75f, 18f)
                horizontalLineToRelative(0f)
                curveTo(8.34f, 18f, 8f, 17.66f, 8f, 17.25f)
                verticalLineTo(16f)
                horizontalLineTo(6.75f)
                curveTo(6.34f, 16f, 6f, 15.66f, 6f, 15.25f)
                verticalLineToRelative(0f)
                curveToRelative(0f, -0.41f, 0.34f, -0.75f, 0.75f, -0.75f)
                horizontalLineTo(8f)
                verticalLineToRelative(-1.25f)
                curveToRelative(0f, -0.41f, 0.34f, -0.75f, 0.75f, -0.75f)
                horizontalLineToRelative(0f)
                curveToRelative(0.41f, 0f, 0.75f, 0.34f, 0.75f, 0.75f)
                verticalLineToRelative(1.25f)
                horizontalLineToRelative(1.25f)
                curveToRelative(0.41f, 0f, 0.75f, 0.34f, 0.75f, 0.75f)
                verticalLineToRelative(0f)
                curveTo(11.5f, 15.66f, 11.16f, 16f, 10.75f, 16f)
                close()
                moveTo(17.25f, 17.25f)
                horizontalLineToRelative(-3.5f)
                curveToRelative(-0.41f, 0f, -0.75f, -0.34f, -0.75f, -0.75f)
                lineToRelative(0f, 0f)
                curveToRelative(0f, -0.41f, 0.34f, -0.75f, 0.75f, -0.75f)
                horizontalLineToRelative(3.5f)
                curveToRelative(0.41f, 0f, 0.75f, 0.34f, 0.75f, 0.75f)
                lineToRelative(0f, 0f)
                curveTo(18f, 16.91f, 17.66f, 17.25f, 17.25f, 17.25f)
                close()
                moveTo(17.25f, 14.75f)
                horizontalLineToRelative(-3.5f)
                curveTo(13.34f, 14.75f, 13f, 14.41f, 13f, 14f)
                verticalLineToRelative(0f)
                curveToRelative(0f, -0.41f, 0.34f, -0.75f, 0.75f, -0.75f)
                horizontalLineToRelative(3.5f)
                curveToRelative(0.41f, 0f, 0.75f, 0.34f, 0.75f, 0.75f)
                verticalLineToRelative(0f)
                curveTo(18f, 14.41f, 17.66f, 14.75f, 17.25f, 14.75f)
                close()
            }
        }
    }

    val Info: ImageVector by lazy {
        icon("Info", autoMirror = false) {
            materialPath {
                moveTo(12f, 2f)
                curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
                reflectiveCurveToRelative(4.48f, 10f, 10f, 10f)
                reflectiveCurveToRelative(10f, -4.48f, 10f, -10f)
                reflectiveCurveTo(17.52f, 2f, 12f, 2f)
                close()
                moveTo(12f, 17f)
                curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                verticalLineToRelative(-4f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f)
                reflectiveCurveToRelative(1f, 0.45f, 1f, 1f)
                verticalLineToRelative(4f)
                curveToRelative(0f, 0.55f, -0.45f, 1f, -1f, 1f)
                close()
                moveTo(13f, 9f)
                horizontalLineToRelative(-2f)
                lineTo(11f, 7f)
                horizontalLineToRelative(2f)
                verticalLineToRelative(2f)
                close()
            }
        }
    }

    val Repeat: ImageVector by lazy {
        icon("Repeat", autoMirror = false) {
            materialPath {
                moveTo(7f, 7f)
                horizontalLineToRelative(10f)
                verticalLineToRelative(1.79f)
                curveToRelative(0f, 0.45f, 0.54f, 0.67f, 0.85f, 0.35f)
                lineToRelative(2.79f, -2.79f)
                curveToRelative(0.2f, -0.2f, 0.2f, -0.51f, 0f, -0.71f)
                lineToRelative(-2.79f, -2.79f)
                curveToRelative(-0.31f, -0.31f, -0.85f, -0.09f, -0.85f, 0.36f)
                lineTo(17f, 5f)
                lineTo(6f, 5f)
                curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f)
                verticalLineToRelative(4f)
                curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
                reflectiveCurveToRelative(1f, -0.45f, 1f, -1f)
                lineTo(7f, 7f)
                close()
                moveTo(17f, 17f)
                lineTo(7f, 17f)
                verticalLineToRelative(-1.79f)
                curveToRelative(0f, -0.45f, -0.54f, -0.67f, -0.85f, -0.35f)
                lineToRelative(-2.79f, 2.79f)
                curveToRelative(-0.2f, 0.2f, -0.2f, 0.51f, 0f, 0.71f)
                lineToRelative(2.79f, 2.79f)
                curveToRelative(0.31f, 0.31f, 0.85f, 0.09f, 0.85f, -0.36f)
                lineTo(7f, 19f)
                horizontalLineToRelative(11f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
                verticalLineToRelative(-4f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
                reflectiveCurveToRelative(-1f, 0.45f, -1f, 1f)
                verticalLineToRelative(3f)
                close()
            }
        }
    }

    val Schedule: ImageVector by lazy {
        icon("Schedule", autoMirror = false) {
            materialPath {
                moveTo(11.99f, 2f)
                curveTo(6.47f, 2f, 2f, 6.48f, 2f, 12f)
                reflectiveCurveToRelative(4.47f, 10f, 9.99f, 10f)
                curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f)
                reflectiveCurveTo(17.52f, 2f, 11.99f, 2f)
                close()
                moveTo(12f, 20f)
                curveToRelative(-4.42f, 0f, -8f, -3.58f, -8f, -8f)
                reflectiveCurveToRelative(3.58f, -8f, 8f, -8f)
                reflectiveCurveToRelative(8f, 3.58f, 8f, 8f)
                reflectiveCurveToRelative(-3.58f, 8f, -8f, 8f)
                close()
                moveTo(11.78f, 7f)
                horizontalLineToRelative(-0.06f)
                curveToRelative(-0.4f, 0f, -0.72f, 0.32f, -0.72f, 0.72f)
                verticalLineToRelative(4.72f)
                curveToRelative(0f, 0.35f, 0.18f, 0.68f, 0.49f, 0.86f)
                lineToRelative(4.15f, 2.49f)
                curveToRelative(0.34f, 0.2f, 0.78f, 0.1f, 0.98f, -0.24f)
                curveToRelative(0.21f, -0.34f, 0.1f, -0.79f, -0.25f, -0.99f)
                lineToRelative(-3.87f, -2.3f)
                lineTo(12.5f, 7.72f)
                curveToRelative(0f, -0.4f, -0.32f, -0.72f, -0.72f, -0.72f)
                close()
            }
        }
    }

    val Lock: ImageVector by lazy {
        icon("Lock", autoMirror = false) {
            materialPath {
                moveTo(18f, 8f)
                horizontalLineToRelative(-1f)
                lineTo(17f, 6f)
                curveToRelative(0f, -2.76f, -2.24f, -5f, -5f, -5f)
                reflectiveCurveTo(7f, 3.24f, 7f, 6f)
                verticalLineToRelative(2f)
                lineTo(6f, 8f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                verticalLineToRelative(10f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
                horizontalLineToRelative(12f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                lineTo(20f, 10f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
                close()
                moveTo(12f, 17f)
                curveToRelative(-1.1f, 0f, -2f, -0.9f, -2f, -2f)
                reflectiveCurveToRelative(0.9f, -2f, 2f, -2f)
                reflectiveCurveToRelative(2f, 0.9f, 2f, 2f)
                reflectiveCurveToRelative(-0.9f, 2f, -2f, 2f)
                close()
                moveTo(9f, 8f)
                lineTo(9f, 6f)
                curveToRelative(0f, -1.66f, 1.34f, -3f, 3f, -3f)
                reflectiveCurveToRelative(3f, 1.34f, 3f, 3f)
                verticalLineToRelative(2f)
                lineTo(9f, 8f)
                close()
            }
        }
    }

    val Settings: ImageVector by lazy {
        icon("Settings", autoMirror = false) {
            materialPath {
                moveTo(19.5f, 12f)
                curveToRelative(0f, -0.23f, -0.01f, -0.45f, -0.03f, -0.68f)
                lineToRelative(1.86f, -1.41f)
                curveToRelative(0.4f, -0.3f, 0.51f, -0.86f, 0.26f, -1.3f)
                lineToRelative(-1.87f, -3.23f)
                curveToRelative(-0.25f, -0.44f, -0.79f, -0.62f, -1.25f, -0.42f)
                lineToRelative(-2.15f, 0.91f)
                curveToRelative(-0.37f, -0.26f, -0.76f, -0.49f, -1.17f, -0.68f)
                lineToRelative(-0.29f, -2.31f)
                curveTo(14.8f, 2.38f, 14.37f, 2f, 13.87f, 2f)
                horizontalLineToRelative(-3.73f)
                curveTo(9.63f, 2f, 9.2f, 2.38f, 9.14f, 2.88f)
                lineTo(8.85f, 5.19f)
                curveToRelative(-0.41f, 0.19f, -0.8f, 0.42f, -1.17f, 0.68f)
                lineTo(5.53f, 4.96f)
                curveToRelative(-0.46f, -0.2f, -1f, -0.02f, -1.25f, 0.42f)
                lineTo(2.41f, 8.62f)
                curveToRelative(-0.25f, 0.44f, -0.14f, 0.99f, 0.26f, 1.3f)
                lineToRelative(1.86f, 1.41f)
                curveTo(4.51f, 11.55f, 4.5f, 11.77f, 4.5f, 12f)
                reflectiveCurveToRelative(0.01f, 0.45f, 0.03f, 0.68f)
                lineToRelative(-1.86f, 1.41f)
                curveToRelative(-0.4f, 0.3f, -0.51f, 0.86f, -0.26f, 1.3f)
                lineToRelative(1.87f, 3.23f)
                curveToRelative(0.25f, 0.44f, 0.79f, 0.62f, 1.25f, 0.42f)
                lineToRelative(2.15f, -0.91f)
                curveToRelative(0.37f, 0.26f, 0.76f, 0.49f, 1.17f, 0.68f)
                lineToRelative(0.29f, 2.31f)
                curveTo(9.2f, 21.62f, 9.63f, 22f, 10.13f, 22f)
                horizontalLineToRelative(3.73f)
                curveToRelative(0.5f, 0f, 0.93f, -0.38f, 0.99f, -0.88f)
                lineToRelative(0.29f, -2.31f)
                curveToRelative(0.41f, -0.19f, 0.8f, -0.42f, 1.17f, -0.68f)
                lineToRelative(2.15f, 0.91f)
                curveToRelative(0.46f, 0.2f, 1f, 0.02f, 1.25f, -0.42f)
                lineToRelative(1.87f, -3.23f)
                curveToRelative(0.25f, -0.44f, 0.14f, -0.99f, -0.26f, -1.3f)
                lineToRelative(-1.86f, -1.41f)
                curveTo(19.49f, 12.45f, 19.5f, 12.23f, 19.5f, 12f)
                close()
                moveTo(12.04f, 15.5f)
                curveToRelative(-1.93f, 0f, -3.5f, -1.57f, -3.5f, -3.5f)
                reflectiveCurveToRelative(1.57f, -3.5f, 3.5f, -3.5f)
                reflectiveCurveToRelative(3.5f, 1.57f, 3.5f, 3.5f)
                reflectiveCurveTo(13.97f, 15.5f, 12.04f, 15.5f)
                close()
            }
        }
    }

    val LocationOn: ImageVector by lazy {
        icon("LocationOn", autoMirror = false) {
            materialPath {
                moveTo(12f, 2f)
                curveToRelative(-4.2f, 0f, -8f, 3.22f, -8f, 8.2f)
                curveToRelative(0f, 3.18f, 2.45f, 6.92f, 7.34f, 11.23f)
                curveToRelative(0.38f, 0.33f, 0.95f, 0.33f, 1.33f, 0f)
                curveTo(17.55f, 17.12f, 20f, 13.38f, 20f, 10.2f)
                curveTo(20f, 5.22f, 16.2f, 2f, 12f, 2f)
                close()
                moveTo(12f, 12f)
                curveToRelative(-1.1f, 0f, -2f, -0.9f, -2f, -2f)
                curveToRelative(0f, -1.1f, 0.9f, -2f, 2f, -2f)
                curveToRelative(1.1f, 0f, 2f, 0.9f, 2f, 2f)
                curveTo(14f, 11.1f, 13.1f, 12f, 12f, 12f)
                close()
            }
        }
    }

    val ChatBubble: ImageVector by lazy {
        icon("ChatBubble", autoMirror = false) {
            materialPath {
                moveTo(20f, 2f)
                horizontalLineTo(4f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                verticalLineToRelative(18f)
                lineToRelative(4f, -4f)
                horizontalLineToRelative(14f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                verticalLineTo(4f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
                close()
            }
        }
    }

    val ArrowUpward: ImageVector by lazy {
        icon("ArrowUpward", autoMirror = false) {
            materialPath {
                moveTo(13f, 19f)
                verticalLineTo(7.83f)
                lineToRelative(4.88f, 4.88f)
                curveToRelative(0.39f, 0.39f, 1.03f, 0.39f, 1.42f, 0f)
                curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f)
                lineToRelative(-6.59f, -6.59f)
                curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
                lineToRelative(-6.6f, 6.58f)
                curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
                curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
                lineTo(11f, 7.83f)
                verticalLineTo(19f)
                curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
                reflectiveCurveToRelative(1f, -0.45f, 1f, -1f)
                close()
            }
        }
    }

    val Person: ImageVector by lazy {
        icon("Person", autoMirror = false) {
            materialPath {
                moveTo(12f, 12f)
                curveToRelative(2.21f, 0f, 4f, -1.79f, 4f, -4f)
                reflectiveCurveToRelative(-1.79f, -4f, -4f, -4f)
                reflectiveCurveToRelative(-4f, 1.79f, -4f, 4f)
                reflectiveCurveToRelative(1.79f, 4f, 4f, 4f)
                close()
                moveTo(12f, 14f)
                curveToRelative(-2.67f, 0f, -8f, 1.34f, -8f, 4f)
                verticalLineToRelative(1f)
                curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
                horizontalLineToRelative(14f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
                verticalLineToRelative(-1f)
                curveToRelative(0f, -2.66f, -5.33f, -4f, -8f, -4f)
                close()
            }
        }
    }

    val Send: ImageVector by lazy {
        icon("Send", autoMirror = true) {
            materialPath {
                moveTo(3.4f, 20.4f)
                lineToRelative(17.45f, -7.48f)
                curveToRelative(0.81f, -0.35f, 0.81f, -1.49f, 0f, -1.84f)
                lineTo(3.4f, 3.6f)
                curveToRelative(-0.66f, -0.29f, -1.39f, 0.2f, -1.39f, 0.91f)
                lineTo(2f, 9.12f)
                curveToRelative(0f, 0.5f, 0.37f, 0.93f, 0.87f, 0.99f)
                lineTo(17f, 12f)
                lineTo(2.87f, 13.88f)
                curveToRelative(-0.5f, 0.07f, -0.87f, 0.5f, -0.87f, 1f)
                lineToRelative(0.01f, 4.61f)
                curveToRelative(0f, 0.71f, 0.73f, 1.2f, 1.39f, 0.91f)
                close()
            }
        }
    }

    val CallMissed: ImageVector by lazy {
        icon("CallMissed", autoMirror = true) {
            materialPath {
                moveTo(18.89f, 7.7f)
                lineTo(12f, 14.59f)
                lineTo(6.41f, 9f)
                horizontalLineTo(10f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
                reflectiveCurveToRelative(-0.45f, -1f, -1f, -1f)
                horizontalLineTo(4f)
                curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f)
                verticalLineToRelative(6f)
                curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
                reflectiveCurveToRelative(1f, -0.45f, 1f, -1f)
                verticalLineToRelative(-3.59f)
                lineToRelative(6.29f, 6.29f)
                curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
                lineToRelative(7.59f, -7.59f)
                curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f)
                curveToRelative(-0.38f, -0.38f, -1.02f, -0.38f, -1.4f, 0f)
                close()
            }
        }
    }

    val OpenInNew: ImageVector by lazy {
        icon("OpenInNew", autoMirror = true) {
            materialPath {
                moveTo(18f, 19f)
                horizontalLineTo(6f)
                curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                verticalLineTo(6f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f)
                horizontalLineToRelative(5f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
                reflectiveCurveToRelative(-0.45f, -1f, -1f, -1f)
                horizontalLineTo(5f)
                curveToRelative(-1.11f, 0f, -2f, 0.9f, -2f, 2f)
                verticalLineToRelative(14f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
                horizontalLineToRelative(14f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                verticalLineToRelative(-6f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
                reflectiveCurveToRelative(-1f, 0.45f, -1f, 1f)
                verticalLineToRelative(5f)
                curveToRelative(0f, 0.55f, -0.45f, 1f, -1f, 1f)
                close()
                moveTo(14f, 4f)
                curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
                horizontalLineToRelative(2.59f)
                lineToRelative(-9.13f, 9.13f)
                curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
                curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
                lineTo(19f, 6.41f)
                verticalLineTo(9f)
                curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
                reflectiveCurveToRelative(1f, -0.45f, 1f, -1f)
                verticalLineTo(4f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
                horizontalLineToRelative(-5f)
                curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f)
                close()
            }
        }
    }

    // --- app screens (onboarding) ---------------------------------------------------------------------

    val ArrowBack: ImageVector by lazy {
        icon("ArrowBack", autoMirror = true) {
            materialPath {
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
    }

    val Mic: ImageVector by lazy {
        icon("Mic", autoMirror = false) {
            materialPath {
                moveTo(12f, 14f)
                curveToRelative(1.66f, 0f, 3f, -1.34f, 3f, -3f)
                lineTo(15f, 5f)
                curveToRelative(0f, -1.66f, -1.34f, -3f, -3f, -3f)
                reflectiveCurveTo(9f, 3.34f, 9f, 5f)
                verticalLineToRelative(6f)
                curveToRelative(0f, 1.66f, 1.34f, 3f, 3f, 3f)
                close()
                moveTo(17.91f, 11f)
                curveToRelative(-0.49f, 0f, -0.9f, 0.36f, -0.98f, 0.85f)
                curveTo(16.52f, 14.2f, 14.47f, 16f, 12f, 16f)
                reflectiveCurveToRelative(-4.52f, -1.8f, -4.93f, -4.15f)
                curveToRelative(-0.08f, -0.49f, -0.49f, -0.85f, -0.98f, -0.85f)
                curveToRelative(-0.61f, 0f, -1.09f, 0.54f, -1f, 1.14f)
                curveToRelative(0.49f, 3f, 2.89f, 5.35f, 5.91f, 5.78f)
                lineTo(11f, 20f)
                curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
                reflectiveCurveToRelative(1f, -0.45f, 1f, -1f)
                verticalLineToRelative(-2.08f)
                curveToRelative(3.02f, -0.43f, 5.42f, -2.78f, 5.91f, -5.78f)
                curveToRelative(0.1f, -0.6f, -0.39f, -1.14f, -1f, -1.14f)
                close()
            }
        }
    }

    val WifiOff: ImageVector by lazy {
        icon("WifiOff", autoMirror = false) {
            materialPath {
                moveTo(20.06f, 10.14f)
                curveToRelative(0.56f, 0.46f, 1.38f, 0.42f, 1.89f, -0.09f)
                curveToRelative(0.59f, -0.59f, 0.55f, -1.57f, -0.1f, -2.1f)
                curveToRelative(-3.59f, -2.94f, -8.2f, -4.03f, -12.55f, -3.26f)
                lineToRelative(2.59f, 2.59f)
                curveToRelative(2.89f, -0.03f, 5.8f, 0.92f, 8.17f, 2.86f)
                close()
                moveTo(17.79f, 11.97f)
                curveToRelative(-0.78f, -0.57f, -1.63f, -1f, -2.52f, -1.3f)
                lineToRelative(2.95f, 2.95f)
                curveToRelative(0.24f, -0.58f, 0.1f, -1.27f, -0.43f, -1.65f)
                close()
                moveTo(13.95f, 16.23f)
                curveToRelative(-1.22f, -0.63f, -2.68f, -0.63f, -3.91f, 0f)
                curveToRelative(-0.59f, 0.31f, -0.7f, 1.12f, -0.23f, 1.59f)
                lineToRelative(1.47f, 1.47f)
                curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
                lineToRelative(1.47f, -1.47f)
                curveToRelative(0.49f, -0.47f, 0.39f, -1.28f, -0.21f, -1.59f)
                close()
                moveTo(19.68f, 17.9f)
                lineTo(4.12f, 2.34f)
                curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
                curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
                lineTo(5.05f, 6.1f)
                curveToRelative(-1.01f, 0.5f, -1.99f, 1.11f, -2.89f, 1.85f)
                curveToRelative(-0.65f, 0.53f, -0.69f, 1.51f, -0.1f, 2.1f)
                curveToRelative(0.51f, 0.51f, 1.32f, 0.56f, 1.87f, 0.1f)
                curveToRelative(1f, -0.82f, 2.1f, -1.46f, 3.25f, -1.93f)
                lineToRelative(2.23f, 2.23f)
                curveToRelative(-1.13f, 0.3f, -2.21f, 0.8f, -3.19f, 1.51f)
                curveToRelative(-0.69f, 0.5f, -0.73f, 1.51f, -0.13f, 2.11f)
                lineToRelative(0.01f, 0.01f)
                curveToRelative(0.49f, 0.49f, 1.26f, 0.54f, 1.83f, 0.13f)
                curveToRelative(1.19f, -0.84f, 2.58f, -1.26f, 3.97f, -1.29f)
                lineToRelative(6.37f, 6.37f)
                curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
                curveToRelative(0.39f, -0.37f, 0.39f, -1f, 0f, -1.39f)
                close()
            }
        }
    }

    val Check: ImageVector by lazy {
        icon("Check", autoMirror = false) {
            materialPath {
                moveTo(9f, 16.17f)
                lineTo(5.53f, 12.7f)
                curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
                curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
                lineToRelative(4.18f, 4.18f)
                curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
                lineTo(20.29f, 7.71f)
                curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f)
                curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
                lineTo(9f, 16.17f)
                close()
            }
        }
    }

    val CheckCircle: ImageVector by lazy {
        icon("CheckCircle", autoMirror = false) {
            materialPath {
                moveTo(12f, 2f)
                curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
                reflectiveCurveToRelative(4.48f, 10f, 10f, 10f)
                reflectiveCurveToRelative(10f, -4.48f, 10f, -10f)
                reflectiveCurveTo(17.52f, 2f, 12f, 2f)
                close()
                moveTo(9.29f, 16.29f)
                lineTo(5.7f, 12.7f)
                curveToRelative(-0.39f, -0.39f, -0.39f, -1.02f, 0f, -1.41f)
                curveToRelative(0.39f, -0.39f, 1.02f, -0.39f, 1.41f, 0f)
                lineTo(10f, 14.17f)
                lineToRelative(6.88f, -6.88f)
                curveToRelative(0.39f, -0.39f, 1.02f, -0.39f, 1.41f, 0f)
                curveToRelative(0.39f, 0.39f, 0.39f, 1.02f, 0f, 1.41f)
                lineToRelative(-7.59f, 7.59f)
                curveToRelative(-0.38f, 0.39f, -1.02f, 0.39f, -1.41f, 0f)
                close()
            }
        }
    }

    val BatteryChargingFull: ImageVector by lazy {
        icon("BatteryChargingFull", autoMirror = false) {
            materialPath {
                moveTo(15.67f, 4f)
                lineTo(14f, 4f)
                lineTo(14f, 3f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
                horizontalLineToRelative(-2f)
                curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f)
                verticalLineToRelative(1f)
                lineTo(8.33f, 4f)
                curveTo(7.6f, 4f, 7f, 4.6f, 7f, 5.33f)
                verticalLineToRelative(15.33f)
                curveTo(7f, 21.4f, 7.6f, 22f, 8.34f, 22f)
                horizontalLineToRelative(7.32f)
                curveToRelative(0.74f, 0f, 1.34f, -0.6f, 1.34f, -1.33f)
                lineTo(17f, 5.33f)
                curveTo(17f, 4.6f, 16.4f, 4f, 15.67f, 4f)
                close()
                moveTo(14.61f, 13.24f)
                lineToRelative(-2.67f, 5f)
                curveToRelative(-0.24f, 0.45f, -0.94f, 0.28f, -0.94f, -0.24f)
                verticalLineToRelative(-3.5f)
                lineTo(9.83f, 14.5f)
                curveToRelative(-0.38f, 0f, -0.62f, -0.4f, -0.44f, -0.74f)
                lineToRelative(2.67f, -5f)
                curveToRelative(0.24f, -0.45f, 0.94f, -0.28f, 0.94f, 0.24f)
                verticalLineToRelative(3.5f)
                horizontalLineToRelative(1.17f)
                curveToRelative(0.37f, 0f, 0.62f, 0.4f, 0.44f, 0.74f)
                close()
            }
        }
    }

    val Assistant: ImageVector by lazy {
        icon("Assistant", autoMirror = false) {
            materialPath {
                moveTo(19f, 2f)
                lineTo(5f, 2f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                verticalLineToRelative(14f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
                horizontalLineToRelative(4f)
                lineToRelative(2.29f, 2.29f)
                curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
                lineTo(15f, 20f)
                horizontalLineToRelative(4f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                lineTo(21f, 4f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
                close()
                moveTo(13.88f, 12.88f)
                lineTo(12f, 17f)
                lineToRelative(-1.88f, -4.12f)
                lineTo(6f, 11f)
                lineToRelative(4.12f, -1.88f)
                lineTo(12f, 5f)
                lineToRelative(1.88f, 4.12f)
                lineTo(18f, 11f)
                lineToRelative(-4.12f, 1.88f)
                close()
            }
        }
    }

    val History: ImageVector by lazy {
        icon("History", autoMirror = false) {
            materialPath {
                moveTo(13.26f, 3f)
                curveTo(8.17f, 2.86f, 4f, 6.95f, 4f, 12f)
                lineTo(2.21f, 12f)
                curveToRelative(-0.45f, 0f, -0.67f, 0.54f, -0.35f, 0.85f)
                lineToRelative(2.79f, 2.8f)
                curveToRelative(0.2f, 0.2f, 0.51f, 0.2f, 0.71f, 0f)
                lineToRelative(2.79f, -2.8f)
                curveToRelative(0.31f, -0.31f, 0.09f, -0.85f, -0.36f, -0.85f)
                lineTo(6f, 12f)
                curveToRelative(0f, -3.9f, 3.18f, -7.05f, 7.1f, -7f)
                curveToRelative(3.72f, 0.05f, 6.85f, 3.18f, 6.9f, 6.9f)
                curveToRelative(0.05f, 3.91f, -3.1f, 7.1f, -7f, 7.1f)
                curveToRelative(-1.61f, 0f, -3.1f, -0.55f, -4.28f, -1.48f)
                curveToRelative(-0.4f, -0.31f, -0.96f, -0.28f, -1.32f, 0.08f)
                curveToRelative(-0.42f, 0.42f, -0.39f, 1.13f, 0.08f, 1.49f)
                curveTo(9f, 20.29f, 10.91f, 21f, 13f, 21f)
                curveToRelative(5.05f, 0f, 9.14f, -4.17f, 9f, -9.26f)
                curveToRelative(-0.13f, -4.69f, -4.05f, -8.61f, -8.74f, -8.74f)
                close()
                moveTo(12.75f, 8f)
                curveToRelative(-0.41f, 0f, -0.75f, 0.34f, -0.75f, 0.75f)
                verticalLineToRelative(3.68f)
                curveToRelative(0f, 0.35f, 0.19f, 0.68f, 0.49f, 0.86f)
                lineToRelative(3.12f, 1.85f)
                curveToRelative(0.36f, 0.21f, 0.82f, 0.09f, 1.03f, -0.26f)
                curveToRelative(0.21f, -0.36f, 0.09f, -0.82f, -0.26f, -1.03f)
                lineToRelative(-2.88f, -1.71f)
                verticalLineToRelative(-3.4f)
                curveToRelative(0f, -0.4f, -0.34f, -0.74f, -0.75f, -0.74f)
                close()
            }
        }
    }

    val VerifiedUser: ImageVector by lazy {
        icon("VerifiedUser", autoMirror = false) {
            materialPath {
                moveTo(11.19f, 1.36f)
                lineToRelative(-7f, 3.11f)
                curveTo(3.47f, 4.79f, 3f, 5.51f, 3f, 6.3f)
                lineTo(3f, 11f)
                curveToRelative(0f, 5.55f, 3.84f, 10.74f, 9f, 12f)
                curveToRelative(5.16f, -1.26f, 9f, -6.45f, 9f, -12f)
                lineTo(21f, 6.3f)
                curveToRelative(0f, -0.79f, -0.47f, -1.51f, -1.19f, -1.83f)
                lineToRelative(-7f, -3.11f)
                curveToRelative(-0.51f, -0.23f, -1.11f, -0.23f, -1.62f, 0f)
                close()
                moveTo(9.29f, 16.29f)
                lineTo(6.7f, 13.7f)
                curveToRelative(-0.39f, -0.39f, -0.39f, -1.02f, 0f, -1.41f)
                curveToRelative(0.39f, -0.39f, 1.02f, -0.39f, 1.41f, 0f)
                lineTo(10f, 14.17f)
                lineToRelative(5.88f, -5.88f)
                curveToRelative(0.39f, -0.39f, 1.02f, -0.39f, 1.41f, 0f)
                curveToRelative(0.39f, 0.39f, 0.39f, 1.02f, 0f, 1.41f)
                lineToRelative(-6.59f, 6.59f)
                curveToRelative(-0.38f, 0.39f, -1.02f, 0.39f, -1.41f, 0f)
                close()
            }
        }
    }

    val MicOff: ImageVector by lazy {
        icon("MicOff", autoMirror = false) {
            materialPath {
                moveTo(15f, 10.6f)
                lineTo(15f, 5f)
                curveToRelative(0f, -1.66f, -1.34f, -3f, -3f, -3f)
                curveToRelative(-1.54f, 0f, -2.79f, 1.16f, -2.96f, 2.65f)
                lineTo(15f, 10.6f)
                close()
                moveTo(18.08f, 11f)
                curveToRelative(-0.41f, 0f, -0.77f, 0.3f, -0.83f, 0.71f)
                curveToRelative(-0.05f, 0.32f, -0.12f, 0.64f, -0.22f, 0.93f)
                lineToRelative(1.27f, 1.27f)
                curveToRelative(0.3f, -0.6f, 0.52f, -1.25f, 0.63f, -1.94f)
                curveToRelative(0.07f, -0.51f, -0.33f, -0.97f, -0.85f, -0.97f)
                close()
                moveTo(3.71f, 3.56f)
                curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
                lineTo(9f, 10.27f)
                verticalLineToRelative(0.43f)
                curveToRelative(0f, 1.19f, 0.6f, 2.32f, 1.63f, 2.91f)
                curveToRelative(0.75f, 0.43f, 1.41f, 0.44f, 2.02f, 0.31f)
                lineToRelative(1.66f, 1.66f)
                curveToRelative(-0.71f, 0.33f, -1.5f, 0.52f, -2.31f, 0.52f)
                curveToRelative(-2.54f, 0f, -4.88f, -1.77f, -5.25f, -4.39f)
                curveToRelative(-0.06f, -0.41f, -0.42f, -0.71f, -0.83f, -0.71f)
                curveToRelative(-0.52f, 0f, -0.92f, 0.46f, -0.85f, 0.97f)
                curveToRelative(0.46f, 2.96f, 2.96f, 5.3f, 5.93f, 5.75f)
                lineTo(11f, 20f)
                curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
                reflectiveCurveToRelative(1f, -0.45f, 1f, -1f)
                verticalLineToRelative(-2.28f)
                curveToRelative(0.91f, -0.13f, 1.77f, -0.45f, 2.55f, -0.9f)
                lineToRelative(3.49f, 3.49f)
                curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
                curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f)
                lineTo(5.12f, 3.56f)
                curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
                close()
            }
        }
    }

    val StickyNote: ImageVector by lazy {
        icon("StickyNote", autoMirror = true) {
            materialPath {
                moveTo(19f, 3f)
                horizontalLineTo(4.99f)
                curveTo(3.89f, 3f, 3f, 3.9f, 3f, 5f)
                lineToRelative(0.01f, 14f)
                curveToRelative(0f, 1.1f, 0.89f, 2f, 1.99f, 2f)
                horizontalLineToRelative(10f)
                lineToRelative(6f, -6f)
                verticalLineTo(5f)
                curveTo(21f, 3.9f, 20.1f, 3f, 19f, 3f)
                close()
                moveTo(8f, 8f)
                horizontalLineToRelative(8f)
                curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f)
                verticalLineToRelative(0f)
                curveToRelative(0f, 0.55f, -0.45f, 1f, -1f, 1f)
                horizontalLineTo(8f)
                curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                verticalLineToRelative(0f)
                curveTo(7f, 8.45f, 7.45f, 8f, 8f, 8f)
                close()
                moveTo(11f, 14f)
                horizontalLineTo(8f)
                curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                verticalLineToRelative(0f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f)
                horizontalLineToRelative(3f)
                curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f)
                verticalLineToRelative(0f)
                curveTo(12f, 13.55f, 11.55f, 14f, 11f, 14f)
                close()
                moveTo(14f, 19.5f)
                verticalLineTo(15f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f)
                horizontalLineToRelative(4.5f)
                lineTo(14f, 19.5f)
                close()
            }
        }
    }

    val ChevronForward: ImageVector by lazy {
        icon("ChevronForward", autoMirror = true) {
            materialPath {
                moveTo(9.29f, 15.88f)
                lineTo(13.17f, 12f)
                lineTo(9.29f, 8.12f)
                curveToRelative(-0.39f, -0.39f, -0.39f, -1.02f, 0f, -1.41f)
                curveToRelative(0.39f, -0.39f, 1.02f, -0.39f, 1.41f, 0f)
                lineToRelative(4.59f, 4.59f)
                curveToRelative(0.39f, 0.39f, 0.39f, 1.02f, 0f, 1.41f)
                lineTo(10.7f, 17.3f)
                curveToRelative(-0.39f, 0.39f, -1.02f, 0.39f, -1.41f, 0f)
                curveToRelative(-0.38f, -0.39f, -0.39f, -1.03f, 0f, -1.42f)
                close()
            }
        }
    }

    val Delete: ImageVector by lazy {
        icon("Delete", autoMirror = false) {
            materialPath {
                moveTo(6f, 19f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
                horizontalLineToRelative(8f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                verticalLineTo(9f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
                horizontalLineTo(8f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                verticalLineToRelative(10f)
                close()
                moveTo(18f, 4f)
                horizontalLineToRelative(-2.5f)
                lineToRelative(-0.71f, -0.71f)
                curveToRelative(-0.18f, -0.18f, -0.44f, -0.29f, -0.7f, -0.29f)
                horizontalLineTo(9.91f)
                curveToRelative(-0.26f, 0f, -0.52f, 0.11f, -0.7f, 0.29f)
                lineTo(8.5f, 4f)
                horizontalLineTo(6f)
                curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f)
                reflectiveCurveToRelative(0.45f, 1f, 1f, 1f)
                horizontalLineToRelative(12f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
                reflectiveCurveToRelative(-0.45f, -1f, -1f, -1f)
                close()
            }
        }
    }

    val DeleteForever: ImageVector by lazy {
        icon("DeleteForever", autoMirror = false) {
            materialPath {
                moveTo(6f, 19f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
                horizontalLineToRelative(8f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                verticalLineTo(7f)
                horizontalLineTo(6f)
                verticalLineTo(19f)
                close()
                moveTo(9.17f, 12.59f)
                curveToRelative(-0.39f, -0.39f, -0.39f, -1.02f, 0f, -1.41f)
                curveToRelative(0.39f, -0.39f, 1.02f, -0.39f, 1.41f, 0f)
                lineTo(12f, 12.59f)
                lineToRelative(1.41f, -1.41f)
                curveToRelative(0.39f, -0.39f, 1.02f, -0.39f, 1.41f, 0f)
                reflectiveCurveToRelative(0.39f, 1.02f, 0f, 1.41f)
                lineTo(13.41f, 14f)
                lineToRelative(1.41f, 1.41f)
                curveToRelative(0.39f, 0.39f, 0.39f, 1.02f, 0f, 1.41f)
                reflectiveCurveToRelative(-1.02f, 0.39f, -1.41f, 0f)
                lineTo(12f, 15.41f)
                lineToRelative(-1.41f, 1.41f)
                curveToRelative(-0.39f, 0.39f, -1.02f, 0.39f, -1.41f, 0f)
                curveToRelative(-0.39f, -0.39f, -0.39f, -1.02f, 0f, -1.41f)
                lineTo(10.59f, 14f)
                lineTo(9.17f, 12.59f)
                close()
                moveTo(18f, 4f)
                horizontalLineToRelative(-2.5f)
                lineToRelative(-0.71f, -0.71f)
                curveTo(14.61f, 3.11f, 14.35f, 3f, 14.09f, 3f)
                horizontalLineTo(9.91f)
                curveToRelative(-0.26f, 0f, -0.52f, 0.11f, -0.7f, 0.29f)
                lineTo(8.5f, 4f)
                horizontalLineTo(6f)
                curveTo(5.45f, 4f, 5f, 4.45f, 5f, 5f)
                reflectiveCurveToRelative(0.45f, 1f, 1f, 1f)
                horizontalLineToRelative(12f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
                reflectiveCurveTo(18.55f, 4f, 18f, 4f)
                close()
            }
        }
    }

    val Search: ImageVector by lazy {
        icon("Search", autoMirror = false) {
            materialPath {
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
    }

    val Add: ImageVector by lazy {
        icon("Add", autoMirror = false) {
            materialPath {
                moveTo(18f, 13f)
                horizontalLineToRelative(-5f)
                verticalLineToRelative(5f)
                curveToRelative(0f, 0.55f, -0.45f, 1f, -1f, 1f)
                reflectiveCurveToRelative(-1f, -0.45f, -1f, -1f)
                verticalLineToRelative(-5f)
                horizontalLineTo(6f)
                curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                reflectiveCurveToRelative(0.45f, -1f, 1f, -1f)
                horizontalLineToRelative(5f)
                verticalLineTo(6f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f)
                reflectiveCurveToRelative(1f, 0.45f, 1f, 1f)
                verticalLineToRelative(5f)
                horizontalLineToRelative(5f)
                curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f)
                reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f)
                close()
            }
        }
    }

    val Translate: ImageVector by lazy {
        icon("Translate", autoMirror = false) {
            materialPath {
                moveTo(12.65f, 15.67f)
                curveToRelative(0.14f, -0.36f, 0.05f, -0.77f, -0.23f, -1.05f)
                lineToRelative(-2.09f, -2.06f)
                lineToRelative(0.03f, -0.03f)
                curveToRelative(1.74f, -1.94f, 2.98f, -4.17f, 3.71f, -6.53f)
                horizontalLineToRelative(1.94f)
                curveToRelative(0.54f, 0f, 0.99f, -0.45f, 0.99f, -0.99f)
                verticalLineToRelative(-0.02f)
                curveToRelative(0f, -0.54f, -0.45f, -0.99f, -0.99f, -0.99f)
                lineTo(10f, 4f)
                lineTo(10f, 3f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
                reflectiveCurveToRelative(-1f, 0.45f, -1f, 1f)
                verticalLineToRelative(1f)
                lineTo(1.99f, 4f)
                curveToRelative(-0.54f, 0f, -0.99f, 0.45f, -0.99f, 0.99f)
                curveToRelative(0f, 0.55f, 0.45f, 0.99f, 0.99f, 0.99f)
                horizontalLineToRelative(10.18f)
                curveTo(11.5f, 7.92f, 10.44f, 9.75f, 9f, 11.35f)
                curveToRelative(-0.81f, -0.89f, -1.49f, -1.86f, -2.06f, -2.88f)
                curveToRelative(-0.16f, -0.29f, -0.45f, -0.47f, -0.78f, -0.47f)
                curveToRelative(-0.69f, 0f, -1.13f, 0.75f, -0.79f, 1.35f)
                curveToRelative(0.63f, 1.13f, 1.4f, 2.21f, 2.3f, 3.21f)
                lineTo(3.3f, 16.87f)
                curveToRelative(-0.4f, 0.39f, -0.4f, 1.03f, 0f, 1.42f)
                curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.42f, 0f)
                lineTo(9f, 14f)
                lineToRelative(2.02f, 2.02f)
                curveToRelative(0.51f, 0.51f, 1.38f, 0.32f, 1.63f, -0.35f)
                close()
                moveTo(17.5f, 10f)
                curveToRelative(-0.6f, 0f, -1.14f, 0.37f, -1.35f, 0.94f)
                lineToRelative(-3.67f, 9.8f)
                curveToRelative(-0.24f, 0.61f, 0.22f, 1.26f, 0.87f, 1.26f)
                curveToRelative(0.39f, 0f, 0.74f, -0.24f, 0.88f, -0.61f)
                lineToRelative(0.89f, -2.39f)
                horizontalLineToRelative(4.75f)
                lineToRelative(0.9f, 2.39f)
                curveToRelative(0.14f, 0.36f, 0.49f, 0.61f, 0.88f, 0.61f)
                curveToRelative(0.65f, 0f, 1.11f, -0.65f, 0.88f, -1.26f)
                lineToRelative(-3.67f, -9.8f)
                curveToRelative(-0.22f, -0.57f, -0.76f, -0.94f, -1.36f, -0.94f)
                close()
                moveTo(15.88f, 17f)
                lineToRelative(1.62f, -4.33f)
                lineTo(19.12f, 17f)
                horizontalLineToRelative(-3.24f)
                close()
            }
        }
    }

    val RecordVoiceOver: ImageVector by lazy {
        icon("RecordVoiceOver", autoMirror = false) {
            materialPath {
                moveTo(9f, 9f)
                moveToRelative(-4f, 0f)
                arcToRelative(4f, 4f, 0f, true, true, 8f, 0f)
                arcToRelative(4f, 4f, 0f, true, true, -8f, 0f)
                }
                materialPath {
                moveTo(9f, 15f)
                curveToRelative(-2.67f, 0f, -8f, 1.34f, -8f, 4f)
                verticalLineToRelative(1f)
                curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
                horizontalLineToRelative(14f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
                verticalLineToRelative(-1f)
                curveToRelative(0f, -2.66f, -5.33f, -4f, -8f, -4f)
                close()
                moveTo(15.47f, 7.77f)
                curveToRelative(0.32f, 0.79f, 0.32f, 1.67f, 0f, 2.46f)
                curveToRelative(-0.19f, 0.47f, -0.11f, 1f, 0.25f, 1.36f)
                lineToRelative(0.03f, 0.03f)
                curveToRelative(0.58f, 0.58f, 1.57f, 0.46f, 1.95f, -0.27f)
                curveToRelative(0.76f, -1.45f, 0.76f, -3.15f, -0.02f, -4.66f)
                curveToRelative(-0.38f, -0.74f, -1.38f, -0.88f, -1.97f, -0.29f)
                lineToRelative(-0.01f, 0.01f)
                curveToRelative(-0.34f, 0.35f, -0.42f, 0.89f, -0.23f, 1.36f)
                close()
                moveTo(19.18f, 2.89f)
                curveToRelative(-0.4f, 0.4f, -0.46f, 1.02f, -0.13f, 1.48f)
                curveToRelative(1.97f, 2.74f, 1.96f, 6.41f, -0.03f, 9.25f)
                curveToRelative(-0.32f, 0.45f, -0.25f, 1.07f, 0.14f, 1.46f)
                lineToRelative(0.03f, 0.03f)
                curveToRelative(0.49f, 0.49f, 1.32f, 0.45f, 1.74f, -0.1f)
                curveToRelative(2.75f, -3.54f, 2.76f, -8.37f, 0f, -12.02f)
                curveToRelative(-0.42f, -0.55f, -1.26f, -0.59f, -1.75f, -0.1f)
                close()
            }
        }
    }

    val GraphicEq: ImageVector by lazy {
        icon("GraphicEq", autoMirror = false) {
            materialPath {
                moveTo(8f, 18f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
                lineTo(9f, 7f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
                reflectiveCurveToRelative(-1f, 0.45f, -1f, 1f)
                verticalLineToRelative(10f)
                curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
                close()
                moveTo(12f, 22f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
                lineTo(13f, 3f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
                reflectiveCurveToRelative(-1f, 0.45f, -1f, 1f)
                verticalLineToRelative(18f)
                curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
                close()
                moveTo(4f, 14f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
                verticalLineToRelative(-2f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
                reflectiveCurveToRelative(-1f, 0.45f, -1f, 1f)
                verticalLineToRelative(2f)
                curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
                close()
                moveTo(16f, 18f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
                lineTo(17f, 7f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
                reflectiveCurveToRelative(-1f, 0.45f, -1f, 1f)
                verticalLineToRelative(10f)
                curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
                close()
                moveTo(19f, 11f)
                verticalLineToRelative(2f)
                curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
                reflectiveCurveToRelative(1f, -0.45f, 1f, -1f)
                verticalLineToRelative(-2f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
                reflectiveCurveToRelative(-1f, 0.45f, -1f, 1f)
                close()
            }
        }
    }

    val Hearing: ImageVector by lazy {
        icon("Hearing", autoMirror = false) {
            materialPath {
                moveTo(17f, 20f)
                curveToRelative(-0.29f, 0f, -0.56f, -0.06f, -0.76f, -0.15f)
                curveToRelative(-0.71f, -0.37f, -1.21f, -0.88f, -1.71f, -2.38f)
                curveToRelative(-0.51f, -1.56f, -1.47f, -2.29f, -2.39f, -3f)
                curveToRelative(-0.79f, -0.61f, -1.61f, -1.24f, -2.32f, -2.53f)
                curveTo(9.29f, 10.98f, 9f, 9.93f, 9f, 9f)
                curveToRelative(0f, -2.8f, 2.2f, -5f, 5f, -5f)
                curveToRelative(2.56f, 0f, 4.63f, 1.85f, 4.95f, 4.31f)
                curveToRelative(0.06f, 0.4f, 0.41f, 0.69f, 0.82f, 0.69f)
                horizontalLineToRelative(0.34f)
                curveToRelative(0.5f, 0f, 0.89f, -0.44f, 0.83f, -0.94f)
                curveTo(20.49f, 4.59f, 17.61f, 2f, 14f, 2f)
                curveToRelative(-3.93f, 0f, -7f, 3.07f, -7f, 7f)
                curveToRelative(0f, 1.26f, 0.38f, 2.65f, 1.07f, 3.9f)
                curveToRelative(0.91f, 1.65f, 1.98f, 2.48f, 2.85f, 3.15f)
                curveToRelative(0.81f, 0.62f, 1.39f, 1.07f, 1.71f, 2.05f)
                curveToRelative(0.6f, 1.82f, 1.37f, 2.84f, 2.73f, 3.55f)
                curveToRelative(0.51f, 0.23f, 1.07f, 0.35f, 1.64f, 0.35f)
                curveToRelative(1.84f, 0f, 3.39f, -1.24f, 3.86f, -2.93f)
                curveToRelative(0.14f, -0.54f, -0.25f, -1.07f, -0.81f, -1.07f)
                horizontalLineToRelative(-0.35f)
                curveToRelative(-0.38f, 0f, -0.68f, 0.27f, -0.81f, 0.63f)
                curveToRelative(-0.26f, 0.79f, -1.01f, 1.37f, -1.89f, 1.37f)
                close()
                moveTo(6.97f, 1.97f)
                curveToRelative(-0.43f, -0.43f, -1.12f, -0.39f, -1.5f, 0.07f)
                curveTo(3.93f, 3.94f, 3f, 6.36f, 3f, 9f)
                reflectiveCurveToRelative(0.93f, 5.06f, 2.47f, 6.95f)
                curveToRelative(0.38f, 0.46f, 1.07f, 0.5f, 1.49f, 0.08f)
                curveToRelative(0.36f, -0.36f, 0.39f, -0.93f, 0.07f, -1.32f)
                curveTo(5.77f, 13.16f, 5f, 11.17f, 5f, 9f)
                reflectiveCurveToRelative(0.77f, -4.16f, 2.04f, -5.7f)
                curveToRelative(0.33f, -0.4f, 0.29f, -0.97f, -0.07f, -1.33f)
                close()
                moveTo(11.5f, 9f)
                curveToRelative(0f, 1.38f, 1.12f, 2.5f, 2.5f, 2.5f)
                reflectiveCurveToRelative(2.5f, -1.12f, 2.5f, -2.5f)
                reflectiveCurveToRelative(-1.12f, -2.5f, -2.5f, -2.5f)
                reflectiveCurveToRelative(-2.5f, 1.12f, -2.5f, 2.5f)
                close()
            }
        }
    }

    val CalendarMonth: ImageVector by lazy {
        icon("CalendarMonth", autoMirror = false) {
            materialPath {
                moveTo(17f, 2f)
                curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f)
                verticalLineToRelative(1f)
                horizontalLineTo(8f)
                verticalLineTo(3f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
                reflectiveCurveTo(6f, 2.45f, 6f, 3f)
                verticalLineToRelative(1f)
                horizontalLineTo(5f)
                curveTo(3.89f, 4f, 3.01f, 4.9f, 3.01f, 6f)
                lineTo(3f, 20f)
                curveToRelative(0f, 1.1f, 0.89f, 2f, 2f, 2f)
                horizontalLineToRelative(14f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                verticalLineTo(6f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
                horizontalLineToRelative(-1f)
                verticalLineTo(3f)
                curveTo(18f, 2.45f, 17.55f, 2f, 17f, 2f)
                close()
                moveTo(19f, 20f)
                horizontalLineTo(5f)
                verticalLineTo(10f)
                horizontalLineToRelative(14f)
                verticalLineTo(20f)
                close()
                moveTo(11f, 13f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f)
                reflectiveCurveToRelative(1f, 0.45f, 1f, 1f)
                reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f)
                reflectiveCurveTo(11f, 13.55f, 11f, 13f)
                close()
                moveTo(7f, 13f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f)
                reflectiveCurveToRelative(1f, 0.45f, 1f, 1f)
                reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f)
                reflectiveCurveTo(7f, 13.55f, 7f, 13f)
                close()
                moveTo(15f, 13f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f)
                reflectiveCurveToRelative(1f, 0.45f, 1f, 1f)
                reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f)
                reflectiveCurveTo(15f, 13.55f, 15f, 13f)
                close()
                moveTo(11f, 17f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f)
                reflectiveCurveToRelative(1f, 0.45f, 1f, 1f)
                reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f)
                reflectiveCurveTo(11f, 17.55f, 11f, 17f)
                close()
                moveTo(7f, 17f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f)
                reflectiveCurveToRelative(1f, 0.45f, 1f, 1f)
                reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f)
                reflectiveCurveTo(7f, 17.55f, 7f, 17f)
                close()
                moveTo(15f, 17f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f)
                reflectiveCurveToRelative(1f, 0.45f, 1f, 1f)
                reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f)
                reflectiveCurveTo(15f, 17.55f, 15f, 17f)
                close()
            }
        }
    }

    val Description: ImageVector by lazy {
        icon("Description", autoMirror = false) {
            materialPath {
                moveTo(14.59f, 2.59f)
                curveToRelative(-0.38f, -0.38f, -0.89f, -0.59f, -1.42f, -0.59f)
                lineTo(6f, 2f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                verticalLineToRelative(16f)
                curveToRelative(0f, 1.1f, 0.89f, 2f, 1.99f, 2f)
                lineTo(18f, 22f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                lineTo(20f, 8.83f)
                curveToRelative(0f, -0.53f, -0.21f, -1.04f, -0.59f, -1.41f)
                lineToRelative(-4.82f, -4.83f)
                close()
                moveTo(15f, 18f)
                lineTo(9f, 18f)
                curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                reflectiveCurveToRelative(0.45f, -1f, 1f, -1f)
                horizontalLineToRelative(6f)
                curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f)
                reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f)
                close()
                moveTo(15f, 14f)
                lineTo(9f, 14f)
                curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                reflectiveCurveToRelative(0.45f, -1f, 1f, -1f)
                horizontalLineToRelative(6f)
                curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f)
                reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f)
                close()
                moveTo(13f, 8f)
                lineTo(13f, 3.5f)
                lineTo(18.5f, 9f)
                lineTo(14f, 9f)
                curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                close()
            }
        }
    }

    val Code: ImageVector by lazy {
        icon("Code", autoMirror = false) {
            materialPath {
                moveTo(8.7f, 15.9f)
                lineTo(4.8f, 12f)
                lineToRelative(3.9f, -3.9f)
                curveToRelative(0.39f, -0.39f, 0.39f, -1.01f, 0f, -1.4f)
                curveToRelative(-0.39f, -0.39f, -1.01f, -0.39f, -1.4f, 0f)
                lineToRelative(-4.59f, 4.59f)
                curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
                lineToRelative(4.59f, 4.6f)
                curveToRelative(0.39f, 0.39f, 1.01f, 0.39f, 1.4f, 0f)
                curveToRelative(0.39f, -0.39f, 0.39f, -1.01f, 0f, -1.4f)
                close()
                moveTo(15.3f, 15.9f)
                lineToRelative(3.9f, -3.9f)
                lineToRelative(-3.9f, -3.9f)
                curveToRelative(-0.39f, -0.39f, -0.39f, -1.01f, 0f, -1.4f)
                curveToRelative(0.39f, -0.39f, 1.01f, -0.39f, 1.4f, 0f)
                lineToRelative(4.59f, 4.59f)
                curveToRelative(0.39f, 0.39f, 0.39f, 1.02f, 0f, 1.41f)
                lineToRelative(-4.59f, 4.6f)
                curveToRelative(-0.39f, 0.39f, -1.01f, 0.39f, -1.4f, 0f)
                curveToRelative(-0.39f, -0.39f, -0.39f, -1.01f, 0f, -1.4f)
                close()
            }
        }
    }

    val Contacts: ImageVector by lazy {
        icon("Contacts", autoMirror = false) {
            materialPath {
                moveTo(19f, 0f)
                lineTo(5f, 0f)
                curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f)
                reflectiveCurveToRelative(0.45f, 1f, 1f, 1f)
                horizontalLineToRelative(14f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
                reflectiveCurveToRelative(-0.45f, -1f, -1f, -1f)
                close()
                moveTo(5f, 24f)
                horizontalLineToRelative(14f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
                reflectiveCurveToRelative(-0.45f, -1f, -1f, -1f)
                lineTo(5f, 22f)
                curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f)
                reflectiveCurveToRelative(0.45f, 1f, 1f, 1f)
                close()
                moveTo(20f, 4f)
                lineTo(4f, 4f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                verticalLineToRelative(12f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
                horizontalLineToRelative(16f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                lineTo(22f, 6f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
                close()
                moveTo(12f, 6.75f)
                curveToRelative(1.24f, 0f, 2.25f, 1.01f, 2.25f, 2.25f)
                reflectiveCurveToRelative(-1.01f, 2.25f, -2.25f, 2.25f)
                reflectiveCurveTo(9.75f, 10.24f, 9.75f, 9f)
                reflectiveCurveTo(10.76f, 6.75f, 12f, 6.75f)
                close()
                moveTo(17f, 17f)
                lineTo(7f, 17f)
                verticalLineToRelative(-1.5f)
                curveToRelative(0f, -1.67f, 3.33f, -2.5f, 5f, -2.5f)
                reflectiveCurveToRelative(5f, 0.83f, 5f, 2.5f)
                lineTo(17f, 17f)
                close()
            }
        }
    }

    val Sms: ImageVector by lazy {
        icon("Sms", autoMirror = false) {
            materialPath {
                moveTo(20f, 2f)
                lineTo(4f, 2f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                verticalLineToRelative(18f)
                lineToRelative(4f, -4f)
                horizontalLineToRelative(14f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                lineTo(22f, 4f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
                close()
                moveTo(9f, 11f)
                lineTo(7f, 11f)
                lineTo(7f, 9f)
                horizontalLineToRelative(2f)
                verticalLineToRelative(2f)
                close()
                moveTo(13f, 11f)
                horizontalLineToRelative(-2f)
                lineTo(11f, 9f)
                horizontalLineToRelative(2f)
                verticalLineToRelative(2f)
                close()
                moveTo(17f, 11f)
                horizontalLineToRelative(-2f)
                lineTo(15f, 9f)
                horizontalLineToRelative(2f)
                verticalLineToRelative(2f)
                close()
            }
        }
    }

    val DoNotDisturbOn: ImageVector by lazy {
        icon("DoNotDisturbOn", autoMirror = false) {
            materialPath {
                moveTo(12f, 2f)
                curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
                reflectiveCurveToRelative(4.48f, 10f, 10f, 10f)
                reflectiveCurveToRelative(10f, -4.48f, 10f, -10f)
                reflectiveCurveTo(17.52f, 2f, 12f, 2f)
                close()
                moveTo(16f, 13f)
                horizontalLineTo(8f)
                curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                lineToRelative(0f, 0f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f)
                horizontalLineToRelative(8f)
                curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f)
                lineToRelative(0f, 0f)
                curveTo(17f, 12.55f, 16.55f, 13f, 16f, 13f)
                close()
            }
        }
    }

    // The outlines below come from the Material Icons font (Rounded, 4.0.0), written as path data.
    val Sunny: ImageVector by lazy { icon("Sunny", autoMirror = false, d = "M6.05 4.12 5.67 3.75C5.25 3.38 4.64 3.38 4.27 3.75C3.84 4.17 3.84 4.78 4.27 5.16L4.64 5.53C5.02 5.95 5.67 5.95 6.05 5.53C6.42 5.16 6.42 4.5 6.05 4.12ZM3 10.5H1.97C1.45 10.5 0.98 10.92 0.98 11.48C0.98 12.05 1.45 12.47 1.97 12.47H3C3.56 12.52 3.98 12.05 3.98 11.53V11.48C3.98 10.92 3.56 10.5 3 10.5ZM12 0.56C11.44 0.56 11.02 0.98 11.02 1.55V2.48C11.02 3.05 11.44 3.47 12 3.47C12.56 3.52 12.98 3.05 12.98 2.53V1.55C12.98 0.98 12.56 0.56 12 0.56ZM19.73 3.75C19.36 3.38 18.75 3.38 18.33 3.75L17.95 4.12C17.58 4.55 17.58 5.16 17.95 5.53C18.33 5.95 18.98 5.95 19.36 5.53L19.73 5.16C20.16 4.78 20.16 4.17 19.73 3.75ZM17.95 18.84 18.33 19.27C18.7 19.64 19.36 19.64 19.73 19.27C20.11 18.84 20.11 18.23 19.73 17.86L19.36 17.44C18.94 17.06 18.33 17.06 17.95 17.44C17.53 17.86 17.53 18.47 17.95 18.84ZM20.02 11.48C20.02 12.05 20.44 12.47 21 12.47H21.98C22.55 12.47 22.97 12.05 22.97 11.48C22.97 10.92 22.55 10.5 21.98 10.5H21C20.44 10.5 20.02 10.92 20.02 11.48ZM12 5.48C8.67 5.48 6 8.2 6 11.48C6 14.81 8.67 17.48 12 17.48C15.33 17.48 18 14.81 18 11.48C18 8.2 15.33 5.48 12 5.48ZM12 22.45C12.56 22.45 12.98 22.03 12.98 21.47V20.48C12.98 19.97 12.56 19.5 12 19.5C11.44 19.5 11.02 19.97 11.02 20.48V21.47C11.02 22.03 11.44 22.45 12 22.45ZM4.27 19.22C4.64 19.64 5.25 19.64 5.67 19.22L6.05 18.84C6.42 18.47 6.42 17.81 6.05 17.44C5.67 17.06 5.02 17.06 4.64 17.44L4.22 17.81C3.84 18.23 3.84 18.84 4.27 19.22Z") }
    val Cloud: ImageVector by lazy { icon("Cloud", autoMirror = false, d = "M19.36 10.03C18.66 6.61 15.66 3.98 12 3.98C9.09 3.98 6.61 5.62 5.34 8.06C2.34 8.34 0 10.92 0 14.02C0 17.3 2.67 20.02 6 20.02H18.98C21.75 20.02 24 17.77 24 15C24 12.38 21.94 10.22 19.36 10.03Z") }
    val CloudQueue: ImageVector by lazy { icon("CloudQueue", autoMirror = false, d = "M19.36 10.03C18.66 6.61 15.66 3.98 12 3.98C9.09 3.98 6.61 5.62 5.34 8.06C2.34 8.34 0 10.92 0 14.02C0 17.3 2.67 20.02 6 20.02H18.98C21.75 20.02 24 17.77 24 15C24 12.38 21.94 10.22 19.36 10.03ZM18.98 18H6C3.8 18 2.02 16.22 2.02 14.02C2.02 11.81 3.8 9.98 6 9.98H6.7C7.36 7.69 9.47 6 12 6C15.05 6 17.48 8.44 17.48 11.48V12H18.98C20.67 12 21.98 13.36 21.98 15C21.98 16.64 20.67 18 18.98 18Z") }
    val Snow: ImageVector by lazy { icon("Snow", autoMirror = false, d = "M21 11.02H17.81L20.39 8.44C20.77 8.06 20.77 7.45 20.39 7.03C19.97 6.66 19.36 6.66 18.94 7.03L15 11.02H12.98V9L16.97 5.06C17.34 4.64 17.34 4.03 16.97 3.61C16.55 3.23 15.94 3.23 15.56 3.61L12.98 6.19V3C12.98 2.44 12.56 2.02 12 2.02C11.44 2.02 11.02 2.44 11.02 3V6.19L8.44 3.61C8.06 3.23 7.45 3.23 7.03 3.61C6.66 4.03 6.66 4.64 7.03 5.06L11.02 9V11.02H9L5.06 7.03C4.64 6.66 4.03 6.66 3.61 7.03C3.23 7.45 3.23 8.06 3.61 8.44L6.19 11.02H3C2.44 11.02 2.02 11.44 2.02 12C2.02 12.56 2.44 12.98 3 12.98H6.19L3.61 15.56C3.23 15.94 3.23 16.55 3.61 16.97C4.03 17.34 4.64 17.34 5.06 16.97L9 12.98H11.02V15L7.03 18.94C6.66 19.36 6.66 19.97 7.03 20.39C7.45 20.77 8.06 20.77 8.44 20.39L11.02 17.81V21C11.02 21.56 11.44 21.98 12 21.98C12.56 21.98 12.98 21.56 12.98 21V17.81L15.56 20.39C15.94 20.77 16.55 20.77 16.97 20.39C17.34 19.97 17.34 19.36 16.97 18.94L12.98 15V12.98H15L18.94 16.97C19.36 17.34 19.97 17.34 20.39 16.97C20.77 16.55 20.77 15.94 20.39 15.56L17.81 12.98H21C21.56 12.98 21.98 12.56 21.98 12C21.98 11.44 21.56 11.02 21 11.02Z") }
    val Drizzle: ImageVector by lazy { icon("Drizzle", autoMirror = false, d = "M9.98 12C8.91 12 8.02 12.89 8.02 14.02C8.02 15.09 8.91 15.98 9.98 15.98C11.11 15.98 12 15.09 12 14.02C12 12.89 11.11 12 9.98 12ZM6 8.02C4.92 8.02 3.98 8.91 3.98 9.98C3.98 11.11 4.92 12 6 12C7.08 12 8.02 11.11 8.02 9.98C8.02 8.91 7.08 8.02 6 8.02ZM6 15.98C4.92 15.98 3.98 16.92 3.98 18C3.98 19.08 4.92 20.02 6 20.02C7.08 20.02 8.02 19.08 8.02 18C8.02 16.92 7.08 15.98 6 15.98ZM18 8.02C19.08 8.02 20.02 7.08 20.02 6C20.02 4.92 19.08 3.98 18 3.98C16.92 3.98 15.98 4.92 15.98 6C15.98 7.08 16.92 8.02 18 8.02ZM14.02 15.98C12.89 15.98 12 16.92 12 18C12 19.08 12.89 20.02 14.02 20.02C15.09 20.02 15.98 19.08 15.98 18C15.98 16.92 15.09 15.98 14.02 15.98ZM18 12C16.92 12 15.98 12.89 15.98 14.02C15.98 15.09 16.92 15.98 18 15.98C19.08 15.98 20.02 15.09 20.02 14.02C20.02 12.89 19.08 12 18 12ZM14.02 8.02C12.89 8.02 12 8.91 12 9.98C12 11.11 12.89 12 14.02 12C15.09 12 15.98 11.11 15.98 9.98C15.98 8.91 15.09 8.02 14.02 8.02ZM9.98 3.98C8.91 3.98 8.02 4.92 8.02 6C8.02 7.08 8.91 8.02 9.98 8.02C11.11 8.02 12 7.08 12 6C12 4.92 11.11 3.98 9.98 3.98Z") }
    val Rain: ImageVector by lazy { icon("Rain", autoMirror = false, d = "M17.11 6.28 14.48 6.94 12.98 5.77V3.42C12.98 3.14 13.22 2.91 13.5 2.91C13.73 2.91 13.92 3.09 13.97 3.28C14.11 3.7 14.48 3.98 14.95 3.98C15.47 3.98 15.94 3.56 15.94 3C15.94 2.91 15.94 2.81 15.89 2.72C15.61 1.73 14.62 0.98 13.5 0.98C12.14 0.98 11.02 2.06 11.02 3.42V5.77L9.52 6.94L6.89 6.28C6.52 6.19 6.14 6.56 6.28 6.94L11.06 21.33C11.2 21.75 11.58 21.98 12 21.98C12.42 21.98 12.8 21.75 12.94 21.33L17.72 6.94C17.86 6.56 17.48 6.19 17.11 6.28ZM11.02 14.81 9.05 8.86 9.94 9.09 10.69 8.53 11.02 8.3V14.81ZM12.98 14.81V8.3L13.27 8.53L14.06 9.09L14.95 8.86L12.98 14.81Z") }
    val Thunder: ImageVector by lazy { icon("Thunder", autoMirror = false, d = "M6.98 3V12C6.98 12.56 7.45 12.98 8.02 12.98H9.98V20.16C9.98 20.67 10.69 20.86 10.92 20.39L16.12 11.48C16.5 10.83 16.03 9.98 15.28 9.98H12.98L15.47 3.33C15.75 2.72 15.28 2.02 14.58 2.02H8.02C7.45 2.02 6.98 2.44 6.98 3Z") }
    val Fog: ImageVector by lazy { icon("Fog", autoMirror = false, d = "M17.02 16.97C15.66 16.97 14.81 17.39 14.06 17.81C13.41 18.14 12.89 18.38 12 18.38C11.11 18.38 10.59 18.14 9.94 17.81C9.19 17.39 8.39 16.97 6.98 16.97C5.62 16.97 4.78 17.39 4.03 17.81C3.61 18 3.23 18.19 2.77 18.33C2.34 18.42 2.02 18.75 2.02 19.22V19.31C2.02 19.92 2.58 20.34 3.14 20.25C3.89 20.06 4.45 19.78 4.97 19.55C5.58 19.22 6.14 18.94 6.98 18.94C7.88 18.94 8.39 19.17 9.05 19.55C9.8 19.92 10.64 20.34 12 20.34C13.36 20.34 14.2 19.92 14.95 19.55C15.61 19.22 16.12 18.94 17.02 18.94C17.91 18.94 18.42 19.17 19.03 19.55C19.55 19.78 20.11 20.11 20.86 20.25C21.47 20.34 21.98 19.92 21.98 19.31V19.22C21.98 18.8 21.66 18.42 21.19 18.33C20.77 18.23 20.39 18.05 19.97 17.81C19.22 17.39 18.33 16.97 17.02 16.97ZM17.02 12.56C15.66 12.56 14.81 12.98 14.06 13.36C13.41 13.64 12.89 13.92 12 13.92C11.11 13.92 10.59 13.69 9.94 13.36C9.19 12.94 8.39 12.56 6.98 12.56C5.62 12.56 4.78 12.98 4.03 13.36C3.61 13.55 3.23 13.73 2.77 13.88C2.34 13.97 2.02 14.3 2.02 14.77V14.86C2.02 15.47 2.53 15.89 3.14 15.8C3.89 15.61 4.45 15.33 4.97 15.09C5.58 14.72 6.09 14.48 6.98 14.48C7.92 14.48 8.39 14.72 9.05 15.09C9.8 15.47 10.64 15.89 12 15.89C13.36 15.89 14.2 15.47 14.95 15.09C15.61 14.72 16.08 14.48 17.02 14.48C17.91 14.48 18.42 14.72 19.03 15.09C19.55 15.33 20.11 15.66 20.86 15.8C21.47 15.89 21.98 15.47 21.98 14.86V14.77C21.98 14.3 21.66 13.97 21.19 13.88C20.77 13.78 20.39 13.55 19.97 13.36C19.22 12.94 18.33 12.56 17.02 12.56ZM19.97 4.45C19.22 4.08 18.38 3.66 17.02 3.66C15.61 3.66 14.81 4.08 14.06 4.45C13.41 4.78 12.89 5.06 12 5.06C11.11 5.06 10.59 4.83 9.94 4.45C9.19 4.08 8.39 3.66 6.98 3.66C5.62 3.66 4.78 4.08 4.03 4.45C3.61 4.69 3.23 4.88 2.77 4.97C2.34 5.06 2.02 5.44 2.02 5.91V5.95C2.02 6.56 2.53 6.98 3.14 6.89C3.89 6.75 4.45 6.42 4.97 6.19C5.58 5.86 6.14 5.58 6.98 5.58C7.88 5.58 8.39 5.86 9.05 6.19C9.8 6.56 10.64 6.98 12 6.98C13.36 6.98 14.2 6.56 14.95 6.19C15.61 5.86 16.12 5.58 17.02 5.58C17.91 5.58 18.42 5.86 19.03 6.19C19.55 6.47 20.11 6.75 20.86 6.89C21.47 6.98 21.98 6.56 21.98 5.95V5.86C21.98 5.44 21.66 5.06 21.19 4.97C20.77 4.88 20.39 4.69 19.97 4.45ZM17.02 8.11C15.66 8.11 14.81 8.53 14.06 8.91C13.41 9.23 12.89 9.47 12 9.47C11.11 9.47 10.59 9.23 9.94 8.91C9.19 8.53 8.39 8.11 6.98 8.11C5.62 8.11 4.78 8.53 4.03 8.91C3.61 9.14 3.23 9.33 2.81 9.42C2.34 9.52 2.02 9.89 2.02 10.31V10.41C2.02 11.02 2.53 11.44 3.14 11.34C3.89 11.2 4.45 10.88 4.97 10.64C5.58 10.31 6.14 10.03 6.98 10.03C7.88 10.03 8.39 10.31 9.05 10.64C9.8 11.02 10.64 11.44 12 11.44C13.36 11.44 14.2 11.02 14.95 10.64C15.61 10.31 16.12 10.03 17.02 10.03C17.91 10.03 18.42 10.31 19.03 10.64C19.55 10.92 20.11 11.2 20.86 11.34C21.47 11.44 21.98 11.02 21.98 10.45V10.36C21.98 9.89 21.66 9.52 21.19 9.42C20.77 9.33 20.39 9.14 19.97 8.91C19.22 8.53 18.33 8.11 17.02 8.11Z") }
    val Thermostat: ImageVector by lazy { icon("Thermostat", autoMirror = false, d = "M15 12.98V5.02C15 3.33 13.64 2.02 12 2.02C10.36 2.02 9 3.33 9 5.02V12.98C7.78 13.92 6.98 15.38 6.98 17.02C6.98 19.78 9.23 21.98 12 21.98C14.77 21.98 17.02 19.78 17.02 17.02C17.02 15.38 16.22 13.92 15 12.98ZM12.98 11.02H11.02V5.02C11.02 4.45 11.44 3.98 12 3.98C12.56 3.98 12.98 4.45 12.98 5.02H12.52C12.23 5.02 12 5.2 12 5.48C12 5.77 12.23 6 12.52 6H12.98V8.02H12.52C12.23 8.02 12 8.2 12 8.48C12 8.77 12.23 9 12.52 9H12.98V11.02Z") }
    val Pause: ImageVector by lazy { icon("Pause", autoMirror = false, d = "M8.02 18.98C9.09 18.98 9.98 18.09 9.98 17.02V6.98C9.98 5.91 9.09 5.02 8.02 5.02C6.89 5.02 6 5.91 6 6.98V17.02C6 18.09 6.89 18.98 8.02 18.98ZM14.02 6.98V17.02C14.02 18.09 14.91 18.98 15.98 18.98C17.11 18.98 18 18.09 18 17.02V6.98C18 5.91 17.11 5.02 15.98 5.02C14.91 5.02 14.02 5.91 14.02 6.98Z") }
    val PlayArrow: ImageVector by lazy { icon("PlayArrow", autoMirror = true, d = "M8.02 6.8V17.2C8.02 17.95 8.86 18.47 9.56 18L17.67 12.84C18.28 12.47 18.28 11.53 17.67 11.16L9.56 6C8.86 5.53 8.02 6.05 8.02 6.8Z") }
    val Stop: ImageVector by lazy { icon("Stop", autoMirror = false, d = "M8.02 6H15.98C17.11 6 18 6.89 18 8.02V15.98C18 17.11 17.11 18 15.98 18H8.02C6.89 18 6 17.11 6 15.98V8.02C6 6.89 6.89 6 8.02 6Z") }
    val Snooze: ImageVector by lazy { icon("Snooze", autoMirror = false, d = "M9.98 11.02H12.61L8.91 15.33C8.34 15.98 8.81 17.02 9.66 17.02H14.02C14.53 17.02 15 16.55 15 15.98C15 15.47 14.53 15 14.02 15H11.39L15.09 10.64C15.66 9.98 15.19 9 14.34 9H9.98C9.47 9 9 9.47 9 9.98C9 10.55 9.47 11.02 9.98 11.02ZM21.28 6.42C20.95 6.84 20.3 6.89 19.88 6.56L16.83 3.98C16.41 3.61 16.36 3 16.69 2.58C17.06 2.16 17.67 2.11 18.09 2.44L21.19 5.02C21.61 5.39 21.66 6 21.28 6.42ZM2.72 6.42C3.05 6.84 3.7 6.89 4.08 6.56L7.17 3.98C7.59 3.61 7.64 3 7.31 2.58C6.94 2.16 6.33 2.11 5.91 2.44L2.81 5.02C2.39 5.39 2.34 6 2.72 6.42ZM12 6C15.84 6 18.98 9.14 18.98 12.98C18.98 16.88 15.84 20.02 12 20.02C8.16 20.02 5.02 16.88 5.02 12.98C5.02 9.14 8.16 6 12 6ZM12 3.98C7.03 3.98 3 8.02 3 12.98C3 17.95 7.03 21.98 12 21.98C16.97 21.98 21 17.95 21 12.98C21 8.02 16.97 3.98 12 3.98Z") }
    val Edit: ImageVector by lazy { icon("Edit", autoMirror = false, d = "M3 17.44V20.48C3 20.77 3.23 21 3.52 21H6.56C6.66 21 6.8 20.95 6.89 20.86L17.81 9.94L14.06 6.19L3.14 17.11C3.05 17.2 3 17.3 3 17.44ZM20.72 7.03C21.09 6.66 21.09 6 20.72 5.62L18.38 3.28C18 2.91 17.34 2.91 16.97 3.28L15.14 5.11L18.89 8.86L20.72 7.03Z") }
    val AlarmOff: ImageVector by lazy { icon("AlarmOff", autoMirror = false, d = "M10.03 6.28C10.64 6.09 11.3 6 12 6C15.84 6 18.98 9.14 18.98 12.98C18.98 13.69 18.89 14.34 18.7 14.95L20.25 16.5C20.72 15.42 21 14.25 21 12.98C21 8.02 16.97 3.98 12 3.98C10.73 3.98 9.56 4.27 8.48 4.73L10.03 6.28ZM3.7 2.81C3.33 2.39 2.72 2.39 2.3 2.81C1.92 3.19 1.92 3.84 2.3 4.22L3 4.88L2.81 5.02C2.39 5.39 2.34 6 2.67 6.42H2.72C3.05 6.84 3.66 6.89 4.08 6.56L4.41 6.33L5.2 7.12C3.84 8.67 3 10.73 3 12.98C3 17.95 7.03 21.98 12 21.98C14.25 21.98 16.31 21.19 17.91 19.78L19.31 21.19C19.69 21.61 20.3 21.61 20.67 21.19H20.72C21.09 20.81 21.09 20.2 20.72 19.78L3.7 2.81ZM12 20.02C8.16 20.02 5.02 16.88 5.02 12.98C5.02 11.3 5.62 9.75 6.61 8.53L16.45 18.38C15.28 19.41 13.69 20.02 12 20.02ZM19.92 6.56C20.34 6.89 20.95 6.84 21.28 6.42H21.33C21.66 6 21.61 5.39 21.19 5.02L18.09 2.44C17.67 2.11 17.06 2.16 16.73 2.58H16.69C16.36 3 16.41 3.61 16.83 3.98L19.92 6.56ZM7.45 3.7C7.59 3.33 7.59 2.91 7.31 2.58C6.98 2.2 6.47 2.11 6.09 2.34L7.45 3.7Z") }
    val AlarmAdd: ImageVector by lazy { icon("AlarmAdd", autoMirror = false, d = "M21.19 5.02 18.09 2.44C17.67 2.11 17.06 2.16 16.69 2.58C16.36 3 16.41 3.61 16.83 3.98L19.88 6.56C20.3 6.89 20.95 6.84 21.28 6.42C21.66 6 21.61 5.39 21.19 5.02ZM4.08 6.56 7.17 3.98C7.59 3.61 7.64 3 7.31 2.58C6.94 2.16 6.33 2.11 5.91 2.44L2.81 5.02C2.39 5.39 2.34 6 2.72 6.42C3.05 6.84 3.7 6.89 4.08 6.56ZM12 3.98C7.03 3.98 3 8.02 3 12.98C3 17.95 7.03 21.98 12 21.98C16.97 21.98 21 17.95 21 12.98C21 8.02 16.97 3.98 12 3.98ZM12 20.02C8.16 20.02 5.02 16.88 5.02 12.98C5.02 9.14 8.16 6 12 6C15.84 6 18.98 9.14 18.98 12.98C18.98 16.88 15.84 20.02 12 20.02ZM15 12H12.98V9.98C12.98 9.47 12.56 9 12 9C11.44 9 11.02 9.47 11.02 9.98V12H9C8.44 12 8.02 12.47 8.02 12.98C8.02 13.55 8.44 14.02 9 14.02H11.02V15.98C11.02 16.55 11.44 17.02 12 17.02C12.56 17.02 12.98 16.55 12.98 15.98V14.02H15C15.56 14.02 15.98 13.55 15.98 12.98C15.98 12.47 15.56 12 15 12Z") }
    val TimerOff: ImageVector by lazy { icon("TimerOff", autoMirror = false, d = "M9.98 3H14.02C14.53 3 15 2.53 15 2.02C15 1.45 14.53 0.98 14.02 0.98H9.98C9.47 0.98 9 1.45 9 2.02C9 2.53 9.47 3 9.98 3ZM12 8.02C11.48 8.02 11.06 8.39 11.02 8.91L12.98 10.88V9C12.98 8.44 12.56 8.02 12 8.02ZM12 6C15.89 6 18.98 9.14 18.98 12.98C18.98 14.11 18.75 15.19 18.28 16.12L19.73 17.58C20.53 16.27 21 14.67 21 12.98C21 10.88 20.25 8.95 19.03 7.41L19.78 6.66C20.16 6.28 20.16 5.62 19.78 5.25C19.36 4.83 18.75 4.83 18.38 5.25L17.62 6C16.08 4.73 14.11 3.98 12 3.98C10.36 3.98 8.77 4.5 7.45 5.3L8.86 6.75C9.8 6.28 10.88 6 12 6ZM20.2 20.86 3.89 4.55C3.47 4.17 2.86 4.17 2.44 4.55C2.06 4.97 2.06 5.58 2.44 5.95L4.55 8.06C3.61 9.42 3.05 11.02 3 12.75C2.86 17.86 6.94 21.98 12 21.98C13.83 21.98 15.56 21.47 16.97 20.48L18.75 22.31C19.17 22.69 19.78 22.69 20.2 22.31C20.58 21.89 20.58 21.28 20.2 20.86ZM12 20.02C8.11 20.02 5.02 16.88 5.02 12.98C5.02 11.72 5.34 10.5 5.95 9.47L15.52 19.03C14.48 19.64 13.31 20.02 12 20.02Z") }
    val Language: ImageVector by lazy { icon("Language", autoMirror = false, d = "M12 2.02C6.47 2.02 2.02 6.47 2.02 12C2.02 17.53 6.47 21.98 12 21.98C17.53 21.98 21.98 17.53 21.98 12C21.98 6.47 17.53 2.02 12 2.02ZM18.94 8.02H15.98C15.66 6.75 15.19 5.53 14.58 4.45C16.45 5.06 17.95 6.33 18.94 8.02ZM12 4.03C12.84 5.25 13.5 6.56 13.92 8.02H10.08C10.5 6.56 11.16 5.25 12 4.03ZM4.27 14.02C4.08 13.36 3.98 12.7 3.98 12C3.98 11.3 4.08 10.64 4.27 9.98H7.64C7.55 10.64 7.5 11.3 7.5 12C7.5 12.7 7.55 13.36 7.64 14.02H4.27ZM5.06 15.98H8.02C8.34 17.25 8.81 18.47 9.42 19.55C7.55 18.94 6.05 17.67 5.06 15.98ZM8.02 8.02H5.06C6.05 6.33 7.55 5.06 9.42 4.45C8.81 5.53 8.34 6.75 8.02 8.02ZM12 19.97C11.16 18.75 10.5 17.44 10.08 15.98H13.92C13.5 17.44 12.84 18.75 12 19.97ZM14.34 14.02H9.66C9.56 13.36 9.52 12.7 9.52 12C9.52 11.3 9.56 10.64 9.66 9.98H14.34C14.44 10.64 14.48 11.3 14.48 12C14.48 12.7 14.44 13.36 14.34 14.02ZM14.58 19.55C15.19 18.47 15.66 17.25 15.98 15.98H18.94C17.95 17.67 16.45 18.94 14.58 19.55ZM16.36 14.02C16.45 13.36 16.5 12.7 16.5 12C16.5 11.3 16.45 10.64 16.36 9.98H19.73C19.92 10.64 20.02 11.3 20.02 12C20.02 12.7 19.92 13.36 19.73 14.02H16.36Z") }
    val Public: ImageVector by lazy { icon("Public", autoMirror = false, d = "M12 2.02C6.47 2.02 2.02 6.47 2.02 12C2.02 17.53 6.47 21.98 12 21.98C17.53 21.98 21.98 17.53 21.98 12C21.98 6.47 17.53 2.02 12 2.02ZM11.02 19.92C7.03 19.45 3.98 16.08 3.98 12C3.98 11.39 4.08 10.78 4.22 10.22L9 15V15.98C9 17.11 9.89 18 11.02 18V19.92ZM17.91 17.39C17.62 16.59 16.92 15.98 15.98 15.98H15V12.98C15 12.47 14.53 12 14.02 12H8.02V9.98H9.98C10.55 9.98 11.02 9.56 11.02 9V6.98H12.98C14.11 6.98 15 6.09 15 5.02V4.59C17.95 5.77 20.02 8.67 20.02 12C20.02 14.06 19.22 15.98 17.91 17.39Z") }
    val CloudOff: ImageVector by lazy { icon("CloudOff", autoMirror = false, d = "M24 15C24 12.38 21.94 10.22 19.36 10.03C18.66 6.61 15.66 3.98 12 3.98C10.69 3.98 9.42 4.36 8.34 4.97L9.84 6.47C10.5 6.19 11.25 6 12 6C15.05 6 17.48 8.44 17.48 11.48V12H18.98C20.67 12 21.98 13.36 21.98 15C21.98 15.98 21.52 16.83 20.81 17.39L22.22 18.8C23.3 17.91 24 16.55 24 15ZM3.7 4.55C3.33 4.97 3.33 5.58 3.7 5.95L5.77 8.02H5.34C2.06 8.39 -0.42 11.39 0.05 14.81C0.47 17.86 3.19 20.02 6.23 20.02H17.72L19.03 21.28C19.41 21.7 20.06 21.7 20.44 21.28C20.81 20.91 20.81 20.25 20.44 19.88L5.11 4.55C4.73 4.17 4.08 4.17 3.7 4.55ZM6 18C3.8 18 2.02 16.22 2.02 14.02C2.02 11.81 3.8 9.98 6 9.98H7.73L15.75 18H6Z") }
    val Psychology: ImageVector by lazy { icon("Psychology", autoMirror = false, d = "M12.98 8.58C12.19 8.58 11.58 9.19 11.58 9.98C11.58 10.78 12.19 11.44 12.98 11.44C13.78 11.44 14.44 10.78 14.44 9.98C14.44 9.19 13.78 8.58 12.98 8.58ZM13.22 3C9.38 2.91 6.19 5.86 6 9.66L4.08 12.19C3.84 12.52 4.08 12.98 4.5 12.98H6V15.98C6 17.11 6.89 18 8.02 18H9V20.02C9 20.53 9.47 21 9.98 21H15C15.56 21 15.98 20.53 15.98 20.02V16.31C18.42 15.14 20.11 12.66 20.02 9.75C19.88 6.14 16.83 3.09 13.22 3ZM15.98 9.98C15.98 10.12 15.98 10.27 15.98 10.41L16.83 11.06C16.88 11.11 16.92 11.2 16.88 11.3L16.08 12.7C16.03 12.8 15.89 12.8 15.8 12.8L14.81 12.38C14.62 12.56 14.39 12.66 14.16 12.75L14.02 13.83C13.97 13.92 13.92 14.02 13.78 14.02H12.19C12.09 14.02 12 13.92 12 13.83L11.86 12.75C11.58 12.66 11.39 12.56 11.16 12.38L10.17 12.8C10.08 12.8 9.98 12.8 9.94 12.7L9.14 11.3C9.09 11.2 9.09 11.11 9.19 11.06L10.03 10.41C10.03 10.27 9.98 10.12 9.98 9.98C9.98 9.89 10.03 9.75 10.03 9.61L9.19 8.95C9.09 8.91 9.09 8.81 9.14 8.67L9.94 7.31C9.98 7.22 10.08 7.17 10.17 7.22L11.2 7.64C11.39 7.45 11.62 7.31 11.86 7.22L12 6.19C12 6.05 12.09 6 12.19 6H13.78C13.92 6 13.97 6.05 14.02 6.19L14.16 7.22C14.39 7.31 14.62 7.45 14.81 7.64L15.8 7.22C15.89 7.17 16.03 7.22 16.08 7.31L16.88 8.67C16.92 8.77 16.88 8.91 16.83 8.95L15.94 9.61C15.98 9.75 15.98 9.84 15.98 9.98Z") }
    val Home: ImageVector by lazy { icon("Home", autoMirror = false, d = "M9.98 18.98V14.02H14.02V18.98C14.02 19.55 14.44 20.02 15 20.02H18C18.56 20.02 18.98 19.55 18.98 18.98V12H20.72C21.14 12 21.38 11.44 21.05 11.11L12.66 3.61C12.28 3.28 11.72 3.28 11.34 3.61L2.95 11.11C2.62 11.44 2.86 12 3.28 12H5.02V18.98C5.02 19.55 5.44 20.02 6 20.02H9C9.56 20.02 9.98 19.55 9.98 18.98Z") }
    val Work: ImageVector by lazy { icon("Work", autoMirror = false, d = "M20.02 6H15.98V3.98C15.98 2.91 15.09 2.02 14.02 2.02H9.98C8.91 2.02 8.02 2.91 8.02 3.98V6H3.98C2.91 6 2.02 6.89 2.02 8.02V18.98C2.02 20.11 2.91 21 3.98 21H20.02C21.09 21 21.98 20.11 21.98 18.98V8.02C21.98 6.89 21.09 6 20.02 6ZM14.02 6H9.98V3.98H14.02V6Z") }
    val MusicNote: ImageVector by lazy { icon("MusicNote", autoMirror = false, d = "M12 5.02V13.55C11.06 13.03 9.89 12.8 8.67 13.22C7.31 13.69 6.28 14.91 6.05 16.31C5.58 19.03 7.92 21.38 10.64 20.95C12.61 20.62 14.02 18.84 14.02 16.83V6.98H15.98C17.11 6.98 18 6.09 18 5.02C18 3.89 17.11 3 15.98 3H14.02C12.89 3 12 3.89 12 5.02Z") }
    val Security: ImageVector by lazy { icon("Security", autoMirror = false, d = "M11.2 1.36 4.17 4.45C3.47 4.78 3 5.53 3 6.28V11.02C3 16.55 6.84 21.75 12 23.02C17.16 21.75 21 16.55 21 11.02V6.28C21 5.53 20.53 4.78 19.83 4.45L12.8 1.36C12.28 1.12 11.72 1.12 11.2 1.36ZM12 12H18.98C18.47 16.12 15.7 19.78 12 20.95V12H5.02V6.28L12 3.19V12Z") }
    val DirectionsCar: ImageVector by lazy { icon("DirectionsCar", autoMirror = false, d = "M18.94 6C18.7 5.44 18.14 5.02 17.48 5.02H6.52C5.86 5.02 5.3 5.44 5.06 6L3.09 11.67C3.05 11.91 3 12.09 3 12.33V19.5C3 20.34 3.66 21 4.5 21C5.34 21 6 20.34 6 19.5V18.98H18V19.5C18 20.3 18.66 21 19.5 21C20.3 21 21 20.34 21 19.5V12.33C21 12.14 20.95 11.91 20.91 11.67L18.94 6ZM6.52 15.98C5.67 15.98 5.02 15.33 5.02 14.48C5.02 13.69 5.67 12.98 6.52 12.98C7.31 12.98 8.02 13.69 8.02 14.48C8.02 15.33 7.31 15.98 6.52 15.98ZM17.48 15.98C16.69 15.98 15.98 15.33 15.98 14.48C15.98 13.69 16.69 12.98 17.48 12.98C18.33 12.98 18.98 13.69 18.98 14.48C18.98 15.33 18.33 15.98 17.48 15.98ZM5.02 11.02 6.28 7.17C6.42 6.8 6.8 6.52 7.22 6.52H16.78C17.2 6.52 17.58 6.8 17.72 7.17L18.98 11.02H5.02Z") }
    val NotificationsActive: ImageVector by lazy { icon("NotificationsActive", autoMirror = false, d = "M18 15.98V11.02C18 7.92 16.36 5.34 13.5 4.69V3.98C13.5 3.19 12.8 2.48 12 2.48C11.16 2.48 10.5 3.19 10.5 3.98V4.69C7.64 5.34 6 7.92 6 11.02V15.98L4.69 17.3C4.08 17.91 4.5 18.98 5.39 18.98H18.56C19.45 18.98 19.92 17.91 19.27 17.3L18 15.98ZM12 21.98C13.08 21.98 13.97 21.09 13.97 20.02H9.98C9.98 21.09 10.88 21.98 12 21.98ZM6.75 4.73C7.17 4.36 7.22 3.7 6.8 3.28C6.42 2.91 5.81 2.91 5.39 3.28C3.7 4.83 2.53 6.94 2.16 9.33C2.06 9.94 2.53 10.5 3.14 10.5C3.61 10.5 4.03 10.17 4.12 9.66C4.41 7.73 5.39 6 6.75 4.73ZM18.61 3.28C18.19 2.91 17.58 2.91 17.2 3.28C16.78 3.7 16.83 4.36 17.25 4.73C18.61 6 19.59 7.73 19.88 9.66C19.97 10.12 20.39 10.5 20.86 10.5C21.47 10.5 21.94 9.94 21.84 9.33C21.47 6.94 20.3 4.83 18.61 3.28Z") }
    val ErrorOutline: ImageVector by lazy { icon("ErrorOutline", autoMirror = false, d = "M12 6.98C12.56 6.98 12.98 7.45 12.98 8.02V12C12.98 12.56 12.56 12.98 12 12.98C11.44 12.98 11.02 12.56 11.02 12V8.02C11.02 7.45 11.44 6.98 12 6.98ZM12 2.02C6.47 2.02 2.02 6.47 2.02 12C2.02 17.53 6.47 21.98 12 21.98C17.53 21.98 21.98 17.53 21.98 12C21.98 6.47 17.53 2.02 12 2.02ZM12 20.02C7.59 20.02 3.98 16.41 3.98 12C3.98 7.59 7.59 3.98 12 3.98C16.41 3.98 20.02 7.59 20.02 12C20.02 16.41 16.41 20.02 12 20.02ZM12.98 17.02H11.02V15H12.98V17.02Z") }
    val Refresh: ImageVector by lazy { icon("Refresh", autoMirror = false, d = "M17.67 6.33C16.03 4.73 13.69 3.8 11.16 4.03C7.5 4.41 4.5 7.41 4.08 11.06C3.52 15.89 7.27 20.02 12 20.02C15.19 20.02 17.95 18.14 19.22 15.42C19.55 14.77 19.03 14.02 18.33 14.02C17.95 14.02 17.58 14.2 17.44 14.53C16.31 16.97 13.59 18.52 10.64 17.86C8.39 17.34 6.61 15.56 6.14 13.31C5.3 9.42 8.25 6 12 6C13.64 6 15.14 6.7 16.22 7.78L14.72 9.28C14.06 9.94 14.53 11.02 15.42 11.02H18.98C19.55 11.02 20.02 10.55 20.02 9.98V6.42C20.02 5.53 18.94 5.06 18.28 5.72L17.67 6.33Z") }
    val ArrowForward: ImageVector by lazy { icon("ArrowForward", autoMirror = true, d = "M5.02 12.98H16.17L11.3 17.86C10.92 18.28 10.92 18.89 11.3 19.31C11.67 19.69 12.33 19.69 12.7 19.31L19.31 12.7C19.69 12.33 19.69 11.67 19.31 11.3L12.7 4.69C12.33 4.31 11.67 4.31 11.3 4.69C10.92 5.11 10.92 5.72 11.3 6.09L16.17 11.02H5.02C4.45 11.02 3.98 11.44 3.98 12C3.98 12.56 4.45 12.98 5.02 12.98Z") }
    val Label: ImageVector by lazy { icon("Label", autoMirror = true, d = "M17.62 5.86C17.25 5.34 16.69 5.02 15.98 5.02H5.02C3.89 5.02 3 5.91 3 6.98V17.02C3 18.09 3.89 18.98 5.02 18.98H15.98C16.69 18.98 17.25 18.66 17.62 18.14L21.61 12.56C21.84 12.23 21.84 11.77 21.61 11.44L17.62 5.86Z") }
    val Speed: ImageVector by lazy { icon("Speed", autoMirror = false, d = "M19.45 9.98C19.27 10.31 19.22 10.69 19.41 11.02C19.64 11.58 19.83 12.19 19.92 12.8C20.16 14.44 19.92 16.08 19.22 17.53C19.03 17.86 18.7 18.09 18.33 18.05H5.67C5.3 18.09 4.97 17.86 4.78 17.53C3.47 14.91 3.75 11.72 5.44 9.33C7.17 6.94 10.08 5.67 12.98 6.05C13.73 6.14 14.44 6.33 15.09 6.61C15.42 6.8 15.8 6.75 16.12 6.56C16.41 6.33 16.59 6 16.55 5.62C16.5 5.25 16.27 4.92 15.94 4.78C12 3.09 7.36 4.12 4.5 7.36C1.64 10.59 1.17 15.28 3.33 18.98C3.7 19.59 4.36 20.02 5.06 20.02H18.94C19.64 20.02 20.3 19.64 20.67 18.98C22.22 16.27 22.41 12.98 21.19 10.12C21.05 9.8 20.72 9.56 20.39 9.52C20.02 9.52 19.64 9.7 19.45 9.98ZM10.59 12.61C9.8 13.36 9.8 14.62 10.59 15.42C11.39 16.22 12.66 16.22 13.41 15.42L19.08 6.94L10.59 12.61Z") }
    val Fingerprint: ImageVector by lazy { icon("Fingerprint", autoMirror = false, d = "M17.81 4.45C17.72 4.45 17.67 4.45 17.58 4.41C15.66 3.42 14.02 3 12 3C10.03 3 8.16 3.47 6.42 4.41C6.19 4.55 5.91 4.45 5.77 4.22C5.62 3.98 5.72 3.66 5.95 3.52C7.83 2.53 9.84 2.02 12 2.02C14.16 2.02 15.98 2.48 18.05 3.52C18.28 3.66 18.38 3.94 18.23 4.17C18.14 4.36 18 4.45 17.81 4.45ZM3.52 9.7C3.42 9.7 3.28 9.7 3.19 9.61C3 9.47 2.95 9.14 3.09 8.95C4.08 7.55 5.34 6.42 6.84 5.67C9.98 4.03 14.02 4.03 17.16 5.67C18.66 6.42 19.92 7.5 20.91 8.91C21.05 9.14 21 9.42 20.77 9.61C20.53 9.75 20.25 9.7 20.06 9.47C19.17 8.2 18.05 7.22 16.69 6.56C13.83 5.06 10.17 5.06 7.31 6.56C5.95 7.27 4.78 8.25 3.89 9.52C3.8 9.66 3.66 9.7 3.52 9.7ZM9.75 21.8C9.61 21.8 9.47 21.75 9.42 21.66C8.53 20.77 8.06 20.2 7.41 18.98C6.7 17.77 6.33 16.27 6.33 14.67C6.33 11.67 8.86 9.28 12 9.28C15.14 9.28 17.67 11.67 17.67 14.67C17.67 14.95 17.44 15.14 17.16 15.14C16.88 15.14 16.64 14.95 16.64 14.67C16.64 12.23 14.58 10.27 12 10.27C9.42 10.27 7.36 12.23 7.36 14.67C7.36 16.08 7.64 17.44 8.25 18.52C8.91 19.64 9.33 20.16 10.12 20.95C10.31 21.14 10.31 21.42 10.12 21.66C10.03 21.75 9.89 21.8 9.75 21.8ZM16.92 19.92C15.75 19.92 14.67 19.64 13.83 19.03C12.33 18.05 11.44 16.41 11.44 14.67C11.44 14.39 11.67 14.16 11.95 14.16C12.23 14.16 12.42 14.39 12.42 14.67C12.42 16.08 13.17 17.39 14.39 18.23C15.09 18.7 15.94 18.94 16.92 18.94C17.16 18.94 17.58 18.89 17.95 18.84C18.23 18.8 18.47 18.94 18.56 19.22C18.61 19.5 18.42 19.78 18.14 19.83C17.58 19.92 17.06 19.92 16.92 19.92ZM14.91 21.98C14.86 21.98 14.81 21.98 14.77 21.98C13.17 21.56 12.14 20.95 11.06 19.88C9.66 18.47 8.91 16.64 8.91 14.67C8.91 13.03 10.27 11.72 11.95 11.72C13.69 11.72 15.05 13.03 15.05 14.67C15.05 15.75 15.98 16.59 17.11 16.59C18.28 16.59 19.22 15.75 19.22 14.67C19.22 10.88 15.94 7.83 11.95 7.83C9.14 7.83 6.52 9.42 5.34 11.86C4.97 12.66 4.78 13.64 4.78 14.67C4.78 15.42 4.83 16.69 5.44 18.28C5.53 18.52 5.39 18.8 5.16 18.89C4.88 19.03 4.59 18.89 4.5 18.61C4.03 17.3 3.75 16.03 3.75 14.67C3.75 13.45 3.98 12.38 4.45 11.44C5.77 8.62 8.72 6.8 11.95 6.8C16.5 6.8 20.2 10.31 20.2 14.67C20.2 16.27 18.84 17.58 17.11 17.58C15.42 17.58 14.06 16.27 14.06 14.67C14.06 13.59 13.12 12.7 11.95 12.7C10.83 12.7 9.89 13.59 9.89 14.67C9.89 16.36 10.55 17.95 11.77 19.17C12.7 20.11 13.64 20.62 15.05 21C15.28 21.09 15.47 21.38 15.38 21.61C15.33 21.84 15.14 21.98 14.91 21.98Z") }
    val Smartphone: ImageVector by lazy { icon("Smartphone", autoMirror = false, d = "M17.02 1.03 6.98 0.98C5.91 0.98 5.02 1.92 5.02 3V21C5.02 22.08 5.91 23.02 6.98 23.02H17.02C18.09 23.02 18.98 22.08 18.98 21V3C18.98 1.92 18.09 1.03 17.02 1.03ZM17.02 18.98H6.98V5.02H17.02V18.98Z") }
    val Place: ImageVector by lazy { icon("Place", autoMirror = false, d = "M12 12C13.08 12 14.02 11.11 14.02 9.98C14.02 8.91 13.08 8.02 12 8.02C10.92 8.02 9.98 8.91 9.98 9.98C9.98 11.11 10.92 12 12 12ZM12 2.02C16.22 2.02 20.02 5.2 20.02 10.22C20.02 13.36 17.53 17.11 12.66 21.42C12.28 21.75 11.72 21.75 11.34 21.42C6.47 17.11 3.98 13.36 3.98 10.22C3.98 5.2 7.78 2.02 12 2.02Z") }
    val Tune: ImageVector by lazy { icon("Tune", autoMirror = false, d = "M3 18C3 18.56 3.47 18.98 3.98 18.98H9V17.02H3.98C3.47 17.02 3 17.44 3 18ZM3 6C3 6.56 3.47 6.98 3.98 6.98H12.98V5.02H3.98C3.47 5.02 3 5.44 3 6ZM12.98 20.02V18.98H20.02C20.53 18.98 21 18.56 21 18C21 17.44 20.53 17.02 20.02 17.02H12.98V15.98C12.98 15.47 12.56 15 12 15C11.44 15 11.02 15.47 11.02 15.98V20.02C11.02 20.53 11.44 21 12 21C12.56 21 12.98 20.53 12.98 20.02ZM6.98 9.98V11.02H3.98C3.47 11.02 3 11.44 3 12C3 12.56 3.47 12.98 3.98 12.98H6.98V14.02C6.98 14.53 7.45 15 8.02 15C8.53 15 9 14.53 9 14.02V9.98C9 9.47 8.53 9 8.02 9C7.45 9 6.98 9.47 6.98 9.98ZM21 12C21 11.44 20.53 11.02 20.02 11.02H11.02V12.98H20.02C20.53 12.98 21 12.56 21 12ZM15.98 9C16.55 9 17.02 8.53 17.02 8.02V6.98H20.02C20.53 6.98 21 6.56 21 6C21 5.44 20.53 5.02 20.02 5.02H17.02V3.98C17.02 3.47 16.55 3 15.98 3C15.47 3 15 3.47 15 3.98V8.02C15 8.53 15.47 9 15.98 9Z") }
    val Undo: ImageVector by lazy { icon("Undo", autoMirror = true, d = "M12.52 8.02C9.84 8.02 7.45 9 5.58 10.59L3.7 8.72C3.09 8.06 2.02 8.53 2.02 9.42V15C2.02 15.56 2.44 15.98 3 15.98H8.58C9.47 15.98 9.94 14.91 9.28 14.3L7.41 12.38C8.77 11.2 10.55 10.5 12.52 10.5C15.66 10.5 18.42 12.33 19.69 15C19.97 15.56 20.62 15.84 21.19 15.66C21.89 15.42 22.27 14.58 21.94 13.92C20.25 10.41 16.64 8.02 12.52 8.02Z") }
    val Link: ImageVector by lazy { icon("Link", autoMirror = false, d = "M17.02 6.98H14.02C13.45 6.98 12.98 7.45 12.98 8.02C12.98 8.53 13.45 9 14.02 9H17.02C18.66 9 20.02 10.36 20.02 12C20.02 13.64 18.66 15 17.02 15H14.02C13.45 15 12.98 15.47 12.98 15.98C12.98 16.55 13.45 17.02 14.02 17.02H17.02C19.78 17.02 21.98 14.77 21.98 12C21.98 9.23 19.78 6.98 17.02 6.98ZM8.02 12C8.02 12.56 8.44 12.98 9 12.98H15C15.56 12.98 15.98 12.56 15.98 12C15.98 11.44 15.56 11.02 15 11.02H9C8.44 11.02 8.02 11.44 8.02 12ZM9.98 15H6.98C5.34 15 3.98 13.64 3.98 12C3.98 10.36 5.34 9 6.98 9H9.98C10.55 9 11.02 8.53 11.02 8.02C11.02 7.45 10.55 6.98 9.98 6.98H6.98C4.22 6.98 2.02 9.23 2.02 12C2.02 14.77 4.22 17.02 6.98 17.02H9.98C10.55 17.02 11.02 16.55 11.02 15.98C11.02 15.47 10.55 15 9.98 15Z") }
    val TouchApp: ImageVector by lazy { icon("TouchApp", autoMirror = false, d = "M8.81 9.23V5.48C8.81 4.12 9.89 3 11.3 3C12.66 3 13.78 4.12 13.78 5.48V9.23C15 8.44 15.8 7.08 15.8 5.48C15.8 3 13.78 0.98 11.3 0.98C8.81 0.98 6.8 3 6.8 5.48C6.8 7.08 7.59 8.44 8.81 9.23ZM14.3 11.72C14.02 11.58 13.69 11.48 13.41 11.48H12.8V5.48C12.8 4.69 12.14 3.98 11.3 3.98C10.45 3.98 9.8 4.69 9.8 5.48V16.22L6.33 15.52C6 15.42 5.58 15.56 5.3 15.84C4.88 16.27 4.88 16.97 5.3 17.39L9.33 21.42C9.7 21.8 10.22 21.98 10.73 21.98H16.83C17.86 21.98 18.7 21.28 18.84 20.3L19.45 15.8C19.59 14.95 19.12 14.11 18.38 13.73L14.3 11.72Z") }
    val FormatQuote: ImageVector by lazy { icon("FormatQuote", autoMirror = false, d = "M7.17 17.02C7.69 17.02 8.16 16.69 8.39 16.27L9.8 13.41C9.94 13.12 9.98 12.84 9.98 12.52V8.02C9.98 7.45 9.56 6.98 9 6.98H5.02C4.45 6.98 3.98 7.45 3.98 8.02V12C3.98 12.56 4.45 12.98 5.02 12.98H6.98L5.95 15.05C5.53 15.94 6.19 17.02 7.17 17.02ZM17.16 17.02C17.67 17.02 18.14 16.69 18.38 16.27L19.78 13.41C19.92 13.12 20.02 12.84 20.02 12.52V8.02C20.02 7.45 19.55 6.98 18.98 6.98H15C14.44 6.98 14.02 7.45 14.02 8.02V12C14.02 12.56 14.44 12.98 15 12.98H17.02L15.98 15.05C15.52 15.94 16.17 17.02 17.16 17.02Z") }
    val Vibration: ImageVector by lazy { icon("Vibration", autoMirror = false, d = "M0.98 15C1.55 15 2.02 14.53 2.02 14.02V9.98C2.02 9.47 1.55 9 0.98 9C0.47 9 0 9.47 0 9.98V14.02C0 14.53 0.47 15 0.98 15ZM3.98 17.02C4.55 17.02 5.02 16.55 5.02 15.98V8.02C5.02 7.45 4.55 6.98 3.98 6.98C3.47 6.98 3 7.45 3 8.02V15.98C3 16.55 3.47 17.02 3.98 17.02ZM21.98 9.98V14.02C21.98 14.53 22.45 15 23.02 15C23.53 15 24 14.53 24 14.02V9.98C24 9.47 23.53 9 23.02 9C22.45 9 21.98 9.47 21.98 9.98ZM20.02 17.02C20.53 17.02 21 16.55 21 15.98V8.02C21 7.45 20.53 6.98 20.02 6.98C19.45 6.98 18.98 7.45 18.98 8.02V15.98C18.98 16.55 19.45 17.02 20.02 17.02ZM16.5 3H7.5C6.66 3 6 3.66 6 4.5V19.5C6 20.34 6.66 21 7.5 21H16.5C17.34 21 18 20.34 18 19.5V4.5C18 3.66 17.34 3 16.5 3ZM15.98 18.98H8.02V5.02H15.98V18.98Z") }
    val VolumeUp: ImageVector by lazy { icon("VolumeUp", autoMirror = true, d = "M3 9.98V14.02C3 14.53 3.47 15 3.98 15H6.98L10.31 18.28C10.92 18.94 12 18.47 12 17.58V6.42C12 5.53 10.92 5.06 10.31 5.72L6.98 9H3.98C3.47 9 3 9.47 3 9.98ZM16.5 12C16.5 10.22 15.47 8.72 14.02 7.97V16.03C15.47 15.28 16.5 13.78 16.5 12ZM14.02 4.45V4.64C14.02 5.02 14.25 5.34 14.58 5.48C17.2 6.52 18.98 9.05 18.98 12C18.98 14.95 17.2 17.48 14.58 18.52C14.25 18.66 14.02 18.98 14.02 19.36V19.55C14.02 20.2 14.62 20.62 15.19 20.39C18.61 19.12 21 15.84 21 12C21 8.16 18.61 4.88 15.19 3.61C14.62 3.38 14.02 3.8 14.02 4.45Z") }
    val Creations: ImageVector by lazy { icon("Creations", autoMirror = false, "M13 14v6c0 .55.45 1 1 1h6c.55 0 1-.45 1-1v-6c0-.55-.45-1-1-1h-6c-.55 0-1 .45-1 1zm-9 7h6c.55 0 1-.45 1-1v-6c0-.55-.45-1-1-1H4c-.55 0-1 .45-1 1v6c0 .55.45 1 1 1zM3 4v6c0 .55.45 1 1 1h6c.55 0 1-.45 1-1V4c0-.55-.45-1-1-1H4c-.55 0-1 .45-1 1zm12.95-1.6L11.7 6.64c-.39.39-.39 1.02 0 1.41l4.25 4.25c.39.39 1.02.39 1.41 0l4.25-4.25c.39-.39.39-1.02 0-1.41L17.37 2.4c-.39-.39-1.03-.39-1.42 0z") }
    val HelpOutline: ImageVector by lazy { icon("HelpOutline", autoMirror = true, d = "M12 2.02C6.47 2.02 2.02 6.47 2.02 12C2.02 17.53 6.47 21.98 12 21.98C17.53 21.98 21.98 17.53 21.98 12C21.98 6.47 17.53 2.02 12 2.02ZM12 20.02C7.59 20.02 3.98 16.41 3.98 12C3.98 7.59 7.59 3.98 12 3.98C16.41 3.98 20.02 7.59 20.02 12C20.02 16.41 16.41 20.02 12 20.02ZM11.02 15.98H12.98V18H11.02V15.98ZM12.61 6.05C10.55 5.72 8.72 7.03 8.2 8.81C8.02 9.42 8.44 9.98 9.05 9.98H9.23C9.66 9.98 9.98 9.7 10.12 9.33C10.45 8.44 11.39 7.83 12.42 8.06C13.36 8.25 14.06 9.19 14.02 10.17C13.92 11.48 12.38 11.77 11.53 13.03C11.53 13.08 11.53 13.08 11.53 13.08C11.44 13.27 11.34 13.41 11.25 13.59C11.25 13.64 11.25 13.64 11.2 13.69V13.73C11.06 14.11 11.02 14.48 11.02 15H12.98C12.98 14.58 13.12 14.25 13.27 13.92C13.31 13.92 13.31 13.88 13.31 13.83C13.41 13.69 13.5 13.55 13.59 13.45C13.64 13.45 13.64 13.41 13.64 13.41C13.73 13.31 13.83 13.17 13.97 13.08C14.95 12.14 16.22 11.44 15.94 9.52C15.7 7.78 14.34 6.28 12.61 6.05Z") }
    val PhoneInTalk: ImageVector by lazy { icon("PhoneInTalk", autoMirror = false, d = "M12.89 5.06C16.08 5.44 18.56 7.92 18.94 11.11C19.03 11.62 19.45 12 19.92 12C19.97 12 20.02 12 20.06 12C20.62 11.91 21 11.44 20.95 10.88C20.44 6.8 17.2 3.56 13.12 3.05C12.56 3 12.05 3.38 12 3.94C11.95 4.5 12.33 4.97 12.89 5.06ZM13.27 7.17C12.75 7.03 12.19 7.36 12.05 7.88C11.91 8.44 12.23 8.95 12.75 9.09C13.83 9.38 14.62 10.17 14.91 11.25C15.05 11.72 15.42 12 15.89 12C15.94 12 16.03 12 16.12 11.95C16.64 11.81 16.97 11.3 16.83 10.73C16.36 9 15 7.59 13.27 7.17ZM19.22 15.28 16.69 14.95C16.08 14.91 15.47 15.09 15.05 15.56L13.22 17.39C10.36 15.94 8.06 13.64 6.61 10.78L8.48 8.95C8.91 8.53 9.09 7.92 9.05 7.31L8.77 4.78C8.62 3.75 7.78 3 6.75 3H5.02C3.89 3 2.95 3.94 3.05 5.06C3.56 13.64 10.41 20.44 18.94 20.95C20.06 21.05 21 20.11 21 18.98V17.25C21 16.22 20.25 15.38 19.22 15.28Z") }
    val Bedtime: ImageVector by lazy { icon("Bedtime", autoMirror = false, d = "M11.95 2.72C12.14 2.39 11.86 2.02 11.48 2.02C5.48 2.34 0.98 7.88 2.2 13.97C2.95 18 6.28 21.19 10.31 21.84C14.39 22.5 18.09 20.72 20.2 17.72C20.39 17.39 20.25 16.97 19.88 16.92C13.12 16.17 9 8.95 11.95 2.72Z") }
}

internal fun icon(name: String, autoMirror: Boolean, d: String): ImageVector =
    icon(name, autoMirror) { addPath(pathData = addPathNodes(d), fill = SolidColor(Color.Black)) }

private inline fun icon(name: String, autoMirror: Boolean, block: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = "Rounded.$name",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = autoMirror,
    ).apply(block).build().centred()

/** Some glyphs are drawn up to a dot away from the middle of their square. Moved there, except [CardoIcons.PlayArrow]: the weight of a triangle is not halfway. */
private fun ImageVector.centred(): ImageVector {
    val off = ink().center
    if (name.endsWith("PlayArrow") || (off - Offset(0.5f, 0.5f)).getDistance() < 0.02f) return this
    return ImageVector.Builder(name, defaultWidth, defaultHeight, viewportWidth, viewportHeight, autoMirror = autoMirror).apply {
        addGroup(translationX = (0.5f - off.x) * viewportWidth, translationY = (0.5f - off.y) * viewportHeight)
        root.forEach { path -> if (path is VectorPath) addPath(path.pathData, path.pathFillType, fill = path.fill) }
        clearGroup()
    }.build()
}

/** What the drawing covers of its square, as fractions of it. */
internal fun ImageVector.ink(): Rect {
    val parts = root.flatMap { node ->
        if (node is VectorGroup) node.filterIsInstance<VectorPath>().map { it.pathData.toPath().getBounds().translate(node.translationX, node.translationY) }
        else listOf((node as VectorPath).pathData.toPath().getBounds())
    }
    return Rect(parts.minOf { it.left } / viewportWidth, parts.minOf { it.top } / viewportHeight, parts.maxOf { it.right } / viewportWidth, parts.maxOf { it.bottom } / viewportHeight)
}

private inline fun ImageVector.Builder.materialPath(pathBuilder: PathBuilder.() -> Unit) {
    path(fill = SolidColor(Color.Black), pathBuilder = pathBuilder)
}
