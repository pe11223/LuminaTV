package com.lumina.tv.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Minimal inline 24x24 Material Rounded icons used by Lumina TV.
 * Replaces the 7,000+ class `material-icons-extended` dependency so R8/LintVital
 * release builds finish dramatically faster while keeping zero extra APK bloat.
 */
object LuminaIcons {
    private val White = SolidColor(Color.White)

    private fun buildIcon(
        name: String,
        autoMirror: Boolean = false,
        block: ImageVector.Builder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = autoMirror
    ).apply(block).build()

    private fun ImageVector.Builder.fillPath(pathData: String) {
        addPath(
            pathData = PathParser().parsePathString(pathData).toNodes(),
            fill = White
        )
    }

    private fun ImageVector.Builder.strokePath(pathData: String, strokeWidth: Float = 1.45f) {
        addPath(
            pathData = PathParser().parsePathString(pathData).toNodes(),
            stroke = White,
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
    }

    private const val DIGITS_30_3 =
        "M8.85,11.2 C9.25,10.55 11.1,10.65 11.1,11.85 C11.1,12.6 10.35,13.0 9.65,13.0 " +
            "C10.45,13.0 11.2,13.45 11.2,14.25 C11.2,15.45 9.25,15.65 8.85,14.95"
    private const val DIGITS_30_0 =
        "M14.1,10.75 C15.1,10.75 15.5,11.75 15.5,13.05 C15.5,14.35 15.1,15.35 14.1,15.35 " +
            "C13.1,15.35 12.7,14.35 12.7,13.05 C12.7,11.75 13.1,10.75 14.1,10.75 Z"

    val PlayArrow: ImageVector by lazy {
        buildIcon("Lumina.PlayArrow") {
            fillPath("M8,6.82v10.36c0,0.79 0.87,1.27 1.54,0.84l8.14,-5.18c0.62,-0.39 0.62,-1.29 0,-1.69L9.54,5.98C8.87,5.55 8,6.03 8,6.82z")
        }
    }

    val Pause: ImageVector by lazy {
        buildIcon("Lumina.Pause") {
            fillPath(
                "M8,19c1.1,0 2,-0.9 2,-2V7c0,-1.1 -0.9,-2 -2,-2s-2,0.9 -2,2v10c0,1.1 0.9,2 2,2z" +
                    "M14,7v10c0,1.1 0.9,2 2,2s2,-0.9 2,-2V7c0,-1.1 -0.9,-2 -2,-2s-2,0.9 -2,2z"
            )
        }
    }

    val Replay30: ImageVector by lazy {
        buildIcon("Lumina.Replay30") {
            fillPath(
                "M12,5V2.21c0,-0.45 -0.54,-0.67 -0.85,-0.35l-3.8,3.79c-0.2,0.2 -0.2,0.51 0,0.71" +
                    "l3.79,3.79c0.32,0.31 0.86,0.09 0.86,-0.36V7c3.73,0 6.68,3.42 5.86,7.29" +
                    " -0.47,2.27 -2.31,4.1 -4.57,4.57 -3.57,0.75 -6.75,-1.7 -7.23,-5.01" +
                    " -0.07,-0.48 -0.49,-0.85 -0.98,-0.85 -0.6,0 -1.08,0.53 -1,1.13" +
                    " 0.62,4.39 4.8,7.64 9.53,6.72 3.12,-0.61 5.63,-3.12 6.24,-6.24" +
                    "C20.84,9.48 16.94,5 12,5z"
            )
            strokePath(DIGITS_30_3)
            strokePath(DIGITS_30_0)
        }
    }

    val Forward30: ImageVector by lazy {
        buildIcon("Lumina.Forward30") {
            fillPath(
                "M18,13c0,3.31 -2.69,6 -6,6s-6,-2.69 -6,-6s2.69,-6 6,-6v2.79" +
                    "c0,0.45 0.54,0.67 0.85,0.35l3.79,-3.79c0.2,-0.2 0.2,-0.51 0,-0.71" +
                    "l-3.79,-3.79C12.54,1.54 12,1.76 12,2.21V5c-4.42,0 -8,3.58 -8,8" +
                    "s3.58,8 8,8s8,-3.58 8,-8c0,-0.55 -0.45,-1 -1,-1s-1,0.45 -1,1z"
            )
            strokePath(DIGITS_30_3)
            strokePath(DIGITS_30_0)
        }
    }

    val PlaylistPlay: ImageVector by lazy {
        buildIcon("Lumina.PlaylistPlay", autoMirror = true) {
            fillPath(
                "M4,10h10c0.55,0 1,-0.45 1,-1s-0.45,-1 -1,-1H4c-0.55,0 -1,0.45 -1,1s0.45,1 1,1z" +
                    "M4,6h10c0.55,0 1,-0.45 1,-1s-0.45,-1 -1,-1H4c-0.55,0 -1,0.45 -1,1s0.45,1 1,1z" +
                    "M4,14h6c0.55,0 1,-0.45 1,-1s-0.45,-1 -1,-1H4c-0.55,0 -1,0.45 -1,1s0.45,1 1,1z" +
                    "M15.83,12.26l4.46,2.84c0.48,0.31 0.48,1.02 0,1.33l-4.46,2.84" +
                    "c-0.53,0.34 -1.23,-0.04 -1.23,-0.67v-5.68c0,-0.63 0.7,-1.01 1.23,-0.66z"
            )
        }
    }

    val SkipNext: ImageVector by lazy {
        buildIcon("Lumina.SkipNext") {
            fillPath(
                "M7.58,16.89l5.77,-4.07c0.56,-0.4 0.56,-1.24 0,-1.63L7.58,7.11" +
                    "C6.91,6.65 6,7.12 6,7.93v8.14c0,0.81 0.91,1.28 1.58,0.82z" +
                    "M16,7v10c0,0.55 0.45,1 1,1s1,-0.45 1,-1V7c0,-0.55 -0.45,-1 -1,-1s-1,0.45 -1,1z"
            )
        }
    }

    val Subtitles: ImageVector by lazy {
        buildIcon("Lumina.Subtitles") {
            fillPath(
                "M20,4H4c-1.1,0 -2,0.9 -2,2v12c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V6" +
                    "c0,-1.1 -0.9,-2 -2,-2zM4,12h4v2H4v-2zM14,18H4v-2h10v2z" +
                    "M20,18h-4v-2h4v2zM20,14H10v-2h10v2z"
            )
        }
    }

    val Audiotrack: ImageVector by lazy {
        buildIcon("Lumina.Audiotrack") {
            fillPath(
                "M12,3v10.55c-0.59,-0.34 -1.27,-0.55 -2,-0.55 -2.21,0 -4,1.79 -4,4" +
                    "s1.79,4 4,4s4,-1.79 4,-4V7h3c0.55,0 1,-0.45 1,-1V4c0,-0.55 -0.45,-1 -1,-1h-5z"
            )
        }
    }

    val Speed: ImageVector by lazy {
        buildIcon("Lumina.Speed") {
            fillPath(
                "M19.46,8.04l-1.45,1.45C18.63,10.56 19,11.79 19,13.11" +
                    "c0,1.71 -0.59,3.28 -1.58,4.52c-0.31,0.39 -0.84,0.47 -1.25,0.2" +
                    "c-0.46,-0.3 -0.56,-0.93 -0.22,-1.36C16.6,15.65 17,14.43 17,13.11" +
                    "c0,-2.76 -2.24,-5 -5,-5s-5,2.24 -5,5c0,1.32 0.4,2.54 1.05,3.36" +
                    "c0.34,0.43 0.24,1.06 -0.22,1.36c-0.41,0.27 -0.94,0.19 -1.25,-0.2" +
                    "C5.59,16.39 5,14.82 5,13.11c0,-3.86 3.14,-7 7,-7" +
                    "c1.93,0 3.68,0.79 4.95,2.05l1.1,-1.1c0.39,-0.39 1.02,-0.39 1.41,0" +
                    "s0.39,1.02 0,1.41z" +
                    "M10.59,14.59c0.78,0.78 2.05,0.78 2.83,0l2.83,-4.95c0.14,-0.25 -0.13,-0.52 -0.38,-0.38" +
                    "l-4.95,2.83c-0.78,0.78 -0.78,2.05 0,2.5z"
            )
        }
    }

    val Info: ImageVector by lazy {
        buildIcon("Lumina.Info") {
            fillPath(
                "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10s10,-4.48 10,-10S17.52,2 12,2z" +
                    "M12,17c-0.55,0 -1,-0.45 -1,-1v-4c0,-0.55 0.45,-1 1,-1s1,0.45 1,1v4" +
                    "c0,0.55 -0.45,1 -1,1z" +
                    "M13,9h-2V7h2v2z"
            )
        }
    }

    val Settings: ImageVector by lazy {
        buildIcon("Lumina.Settings") {
            fillPath(
                "M19.14,12.94c0.04,-0.3 0.06,-0.61 0.06,-0.94c0,-0.32 -0.02,-0.64 -0.07,-0.94" +
                    "l2.03,-1.58c0.18,-0.14 0.23,-0.41 0.12,-0.61l-1.92,-3.32" +
                    "c-0.12,-0.22 -0.37,-0.29 -0.59,-0.22l-2.39,0.96c-0.5,-0.38 -1.03,-0.7 -1.62,-0.94" +
                    "L14.4,2.81c-0.04,-0.24 -0.24,-0.41 -0.48,-0.41h-3.84c-0.24,0 -0.43,0.17 -0.47,0.41" +
                    "L9.25,5.35C8.66,5.59 8.12,5.92 7.63,6.29L5.24,5.33c-0.22,-0.08 -0.47,0 -0.59,0.22" +
                    "L2.74,8.87C2.62,9.08 2.66,9.34 2.86,9.48l2.03,1.58C4.84,11.36 4.8,11.69 4.8,12" +
                    "s0.02,0.64 0.07,0.94l-2.03,1.58c-0.18,0.14 -0.23,0.41 -0.12,0.61l1.92,3.32" +
                    "c0.12,0.22 0.37,0.29 0.59,0.22l2.39,-0.96c0.5,0.38 1.03,0.7 1.62,0.94l0.36,2.54" +
                    "c0.05,0.24 0.24,0.41 0.48,0.41h3.84c0.24,0 0.44,-0.17 0.47,-0.41l0.36,-2.54" +
                    "c0.59,-0.24 1.13,-0.56 1.62,-0.94l2.39,0.96c0.22,0.08 0.47,0 0.59,-0.22l1.92,-3.32" +
                    "c0.12,-0.22 0.07,-0.47 -0.12,-0.61L19.14,12.94z" +
                    "M12,15.6c-1.98,0 -3.6,-1.62 -3.6,-3.6s1.62,-3.6 3.6,-3.6" +
                    "s3.6,1.62 3.6,3.6S13.98,15.6 12,15.6z"
            )
        }
    }
}
