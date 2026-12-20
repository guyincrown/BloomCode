package com.bloomcode.ide.forge.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * BotForge's own icon set: one 24x24 grid, 1.75 stroke, round caps and joins, no fills.
 * Drawn by hand (not the stock Material glyphs) so every icon in the app shares the same weight and shapes.
 * The tint comes from the Icon() that draws them.
 */
object ForgeIcons {
    private fun icon(name: String, d: String, width: Float = 1.75f): ImageVector =
        ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(
                pathData = addPathNodes(d), stroke = SolidColor(Color.Black), strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            ).build()

    val Add: ImageVector by lazy { icon("Add", "M 12 5.5 v 13 M 5.5 12 h 13", 1.75f) }
    val Close: ImageVector by lazy { icon("Close", "M 6.5 6.5 l 11 11 M 17.5 6.5 l -11 11", 1.75f) }
    val Back: ImageVector by lazy { icon("Back", "M 19 12 H 5 M 11 6 l -6 6 l 6 6", 1.75f) }
    val Up: ImageVector by lazy { icon("Up", "M 6 15 l 6 -6 l 6 6", 1.75f) }
    val Down: ImageVector by lazy { icon("Down", "M 6 9 l 6 6 l 6 -6", 1.75f) }
    val Right: ImageVector by lazy { icon("Right", "M 9 6 l 6 6 l -6 6", 1.75f) }
    val ArrowRight: ImageVector by lazy { icon("ArrowRight", "M 4.5 12 h 15 M 14 6.5 l 5.5 5.5 l -5.5 5.5", 1.75f) }
    val Trash: ImageVector by lazy { icon("Trash", "M 4.5 7 h 15 M 9 7 V 4.5 h 6 V 7 M 6.5 7 l 1 12.5 h 9 l 1 -12.5 M 10 11 v 5 M 14 11 v 5", 1.75f) }
    val Copy: ImageVector by lazy { icon("Copy", "M 9 9 h 9.5 a 1.5 1.5 0 0 1 1.5 1.5 V 19 a 1.5 1.5 0 0 1 -1.5 1.5 H 9 A 1.5 1.5 0 0 1 7.5 19 V 10.5 A 1.5 1.5 0 0 1 9 9 Z M 15.5 9 V 5.5 A 1.5 1.5 0 0 0 14 4 H 5.5 A 1.5 1.5 0 0 0 4 5.5 V 14 a 1.5 1.5 0 0 0 1.5 1.5 H 7.5", 1.75f) }
    val Edit: ImageVector by lazy { icon("Edit", "M 15.5 5.5 l 3 3 L 8 19 l -3.5 0.5 l 0.5 -3.5 Z M 13.5 7.5 l 3 3", 1.75f) }
    val Send: ImageVector by lazy { icon("Send", "M 20.5 3.5 L 3.5 10.5 l 6.5 2.5 l 2.5 6.5 Z M 20.5 3.5 L 10 13", 1.75f) }
    val Play: ImageVector by lazy { icon("Play", "M 8 5.5 v 13 l 11 -6.5 Z", 1.75f) }
    val Share: ImageVector by lazy { icon("Share", "M 20.5 5.5 a 2.5 2.5 0 1 1 -5 0 a 2.5 2.5 0 1 1 5 0 Z M 8.5 12 a 2.5 2.5 0 1 1 -5 0 a 2.5 2.5 0 1 1 5 0 Z M 20.5 18.5 a 2.5 2.5 0 1 1 -5 0 a 2.5 2.5 0 1 1 5 0 Z M 8.2 10.8 l 7.6 -4.1 M 8.2 13.2 l 7.6 4.1", 1.75f) }
    val Bolt: ImageVector by lazy { icon("Bolt", "M 13 3.5 l -7.5 10 H 12 l -1 7 l 7.5 -10 H 12 Z", 1.75f) }
    val Code: ImageVector by lazy { icon("Code", "M 8.5 7.5 L 4 12 l 4.5 4.5 M 15.5 7.5 L 20 12 l -4.5 4.5 M 13.5 5.5 l -3 13", 1.75f) }
    val Hash: ImageVector by lazy { icon("Hash", "M 9.5 4.5 l -1.5 15 M 16 4.5 l -1.5 15 M 5 9 h 15 M 4 15 h 15", 1.75f) }
    val Folder: ImageVector by lazy { icon("Folder", "M 3.5 7.5 A 1.5 1.5 0 0 1 5 6 h 4 l 2 2.5 h 8 a 1.5 1.5 0 0 1 1.5 1.5 v 8 a 1.5 1.5 0 0 1 -1.5 1.5 H 5 A 1.5 1.5 0 0 1 3.5 18 Z", 1.75f) }
    val FolderPlus: ImageVector by lazy { icon("FolderPlus", "M 3.5 7.5 A 1.5 1.5 0 0 1 5 6 h 4 l 2 2.5 h 8 a 1.5 1.5 0 0 1 1.5 1.5 v 8 a 1.5 1.5 0 0 1 -1.5 1.5 H 5 A 1.5 1.5 0 0 1 3.5 18 Z M 12 11.5 v 5 M 9.5 14 h 5", 1.75f) }
    val File: ImageVector by lazy { icon("File", "M 6.5 3.5 h 7 l 5 5 V 19 a 1.5 1.5 0 0 1 -1.5 1.5 H 6.5 A 1.5 1.5 0 0 1 5 19 V 5 a 1.5 1.5 0 0 1 1.5 -1.5 Z M 13.5 3.5 v 4 a 1 1 0 0 0 1 1 h 4", 1.75f) }
    val FileCode: ImageVector by lazy { icon("FileCode", "M 6.5 3.5 h 7 l 5 5 V 19 a 1.5 1.5 0 0 1 -1.5 1.5 H 6.5 A 1.5 1.5 0 0 1 5 19 V 5 a 1.5 1.5 0 0 1 1.5 -1.5 Z M 13.5 3.5 v 4 a 1 1 0 0 0 1 1 h 4 M 10 12.5 L 8.5 14 l 1.5 1.5 M 14 12.5 l 1.5 1.5 l -1.5 1.5", 1.75f) }
    val FilePlus: ImageVector by lazy { icon("FilePlus", "M 6.5 3.5 h 7 l 5 5 V 19 a 1.5 1.5 0 0 1 -1.5 1.5 H 6.5 A 1.5 1.5 0 0 1 5 19 V 5 a 1.5 1.5 0 0 1 1.5 -1.5 Z M 13.5 3.5 v 4 a 1 1 0 0 0 1 1 h 4 M 12 12 v 5 M 9.5 14.5 h 5", 1.75f) }
    val FileJson: ImageVector by lazy { icon("FileJson", "M 6.5 3.5 h 7 l 5 5 V 19 a 1.5 1.5 0 0 1 -1.5 1.5 H 6.5 A 1.5 1.5 0 0 1 5 19 V 5 a 1.5 1.5 0 0 1 1.5 -1.5 Z M 13.5 3.5 v 4 a 1 1 0 0 0 1 1 h 4 M 10.5 12 c -1 0 -1.2 0.5 -1.2 1.2 v 0.6 c 0 0.5 -0.3 0.7 -0.8 0.7 c 0.5 0 0.8 0.2 0.8 0.7 v 0.6 c 0 0.7 0.2 1.2 1.2 1.2 M 13.5 12 c 1 0 1.2 0.5 1.2 1.2 v 0.6 c 0 0.5 0.3 0.7 0.8 0.7 c -0.5 0 -0.8 0.2 -0.8 0.7 v 0.6 c 0 0.7 -0.2 1.2 -1.2 1.2", 1.5f) }
    val Upload: ImageVector by lazy { icon("Upload", "M 4.5 15 v 3.5 A 1.5 1.5 0 0 0 6 20 h 12 a 1.5 1.5 0 0 0 1.5 -1.5 V 15 M 12 15.5 V 4.5 M 7.5 9 L 12 4.5 L 16.5 9", 1.75f) }
    val Import: ImageVector by lazy { icon("Import", "M 4.5 15 v 3.5 A 1.5 1.5 0 0 0 6 20 h 12 a 1.5 1.5 0 0 0 1.5 -1.5 V 15 M 12 4.5 v 11 M 7.5 11 L 12 15.5 L 16.5 11", 1.75f) }
    val Zip: ImageVector by lazy { icon("Zip", "M 6 4.5 h 12 a 1.5 1.5 0 0 1 1.5 1.5 v 1.5 a 1.5 1.5 0 0 1 -1.5 1.5 h -12 a 1.5 1.5 0 0 1 -1.5 -1.5 v -1.5 a 1.5 1.5 0 0 1 1.5 -1.5 Z M 5.5 9 v 9.5 A 1.5 1.5 0 0 0 7 20 h 10 a 1.5 1.5 0 0 0 1.5 -1.5 V 9 M 10 13 h 4", 1.75f) }
    val Extract: ImageVector by lazy { icon("Extract", "M 6 4.5 h 12 a 1.5 1.5 0 0 1 1.5 1.5 v 1.5 a 1.5 1.5 0 0 1 -1.5 1.5 h -12 a 1.5 1.5 0 0 1 -1.5 -1.5 v -1.5 a 1.5 1.5 0 0 1 1.5 -1.5 Z M 5.5 9 v 9.5 A 1.5 1.5 0 0 0 7 20 h 10 a 1.5 1.5 0 0 0 1.5 -1.5 V 9 M 12 17.5 v -5 M 9.5 15 l 2.5 -2.5 l 2.5 2.5", 1.75f) }
    val Image: ImageVector by lazy { icon("Image", "M 5.5 4.5 h 13 a 1.5 1.5 0 0 1 1.5 1.5 v 12 a 1.5 1.5 0 0 1 -1.5 1.5 h -13 a 1.5 1.5 0 0 1 -1.5 -1.5 v -12 a 1.5 1.5 0 0 1 1.5 -1.5 Z M 10.5 9.5 a 1.5 1.5 0 1 1 -3 0 a 1.5 1.5 0 1 1 3 0 Z M 4 16.5 l 4.5 -4.5 l 4 4 l 3 -3 l 4.5 4.5", 1.75f) }
    val Terminal: ImageVector by lazy { icon("Terminal", "M 5.5 4.5 h 13 a 2 2 0 0 1 2 2 v 11 a 2 2 0 0 1 -2 2 h -13 a 2 2 0 0 1 -2 -2 v -11 a 2 2 0 0 1 2 -2 Z M 7.5 9.5 l 3 2.5 l -3 2.5 M 13 15 h 3.5", 1.75f) }
    val Save: ImageVector by lazy { icon("Save", "M 6 4 h 9.5 L 20 8.5 V 18 a 2 2 0 0 1 -2 2 H 6 a 2 2 0 0 1 -2 -2 V 6 a 2 2 0 0 1 2 -2 Z M 8 4 v 5 h 6.5 V 4 M 8 20 v -6 h 8 v 6", 1.75f) }
    val Check: ImageVector by lazy { icon("Check", "M 5 12.5 l 4.5 4.5 L 19 7.5", 1.75f) }
    val CheckCircle: ImageVector by lazy { icon("CheckCircle", "M 20.5 12 a 8.5 8.5 0 1 1 -17 0 a 8.5 8.5 0 1 1 17 0 Z M 8.2 12.3 l 2.6 2.6 l 5 -5.3", 1.75f) }
    val Circle: ImageVector by lazy { icon("Circle", "M 20.5 12 a 8.5 8.5 0 1 1 -17 0 a 8.5 8.5 0 1 1 17 0 Z", 1.75f) }
    val Search: ImageVector by lazy { icon("Search", "M 16 10.5 a 5.5 5.5 0 1 1 -11 0 a 5.5 5.5 0 1 1 11 0 Z M 14.5 14.5 l 5 5", 1.75f) }
    val Sliders: ImageVector by lazy { icon("Sliders", "M 4.5 8 h 8.5 M 17 8 h 2.5 M 4.5 16 h 2.5 M 11 16 h 8.5 M 17 8 a 2 2 0 1 1 -4 0 a 2 2 0 1 1 4 0 Z M 11 16 a 2 2 0 1 1 -4 0 a 2 2 0 1 1 4 0 Z", 1.75f) }
    val Person: ImageVector by lazy { icon("Person", "M 15.5 8 a 3.5 3.5 0 1 1 -7 0 a 3.5 3.5 0 1 1 7 0 Z M 5 20 c 0.5 -3.8 3.5 -6 7 -6 s 6.5 2.2 7 6", 1.75f) }
    val PersonAdd: ImageVector by lazy { icon("PersonAdd", "M 13.5 8 a 3.5 3.5 0 1 1 -7 0 a 3.5 3.5 0 1 1 7 0 Z M 3.5 20 c 0.5 -3.8 3 -6 6.5 -6 c 1.2 0 2.3 0.3 3.2 0.8 M 18 14 v 6 M 15 17 h 6", 1.75f) }
    val PersonRemove: ImageVector by lazy { icon("PersonRemove", "M 13.5 8 a 3.5 3.5 0 1 1 -7 0 a 3.5 3.5 0 1 1 7 0 Z M 3.5 20 c 0.5 -3.8 3 -6 6.5 -6 c 1.2 0 2.3 0.3 3.2 0.8 M 15 17 h 6", 1.75f) }
    val Mail: ImageVector by lazy { icon("Mail", "M 5.5 5.5 h 13 a 1.5 1.5 0 0 1 1.5 1.5 v 10 a 1.5 1.5 0 0 1 -1.5 1.5 h -13 a 1.5 1.5 0 0 1 -1.5 -1.5 v -10 a 1.5 1.5 0 0 1 1.5 -1.5 Z M 4.5 7.5 L 12 13 l 7.5 -5.5", 1.75f) }
    val Lock: ImageVector by lazy { icon("Lock", "M 7 11 h 10 a 1.5 1.5 0 0 1 1.5 1.5 v 6 a 1.5 1.5 0 0 1 -1.5 1.5 h -10 a 1.5 1.5 0 0 1 -1.5 -1.5 v -6 a 1.5 1.5 0 0 1 1.5 -1.5 Z M 8.5 11 V 8 a 3.5 3.5 0 0 1 7 0 v 3 M 12 15 v 1.5", 1.75f) }
    val Shield: ImageVector by lazy { icon("Shield", "M 12 3.5 l 7 2.5 v 5.5 c 0 4.2 -2.9 7.2 -7 9 c -4.1 -1.8 -7 -4.8 -7 -9 V 6 Z M 9 12 l 2.2 2.2 L 15.2 10", 1.75f) }
    val Timer: ImageVector by lazy { icon("Timer", "M 19.5 13 a 7.5 7.5 0 1 1 -15 0 a 7.5 7.5 0 1 1 15 0 Z M 12 9.5 V 13 l 2.5 1.5 M 9.5 3.5 h 5", 1.75f) }
    val Split: ImageVector by lazy { icon("Split", "M 12 20 v -7.5 M 12 12.5 L 6 6.5 M 12 12.5 L 18 6.5 M 6 11 V 6.5 h 4.5 M 18 11 V 6.5 h -4.5", 1.75f) }
    val Chat: ImageVector by lazy { icon("Chat", "M 5.5 5 h 13 A 1.5 1.5 0 0 1 20 6.5 v 8 a 1.5 1.5 0 0 1 -1.5 1.5 H 11 l -4.5 3.5 V 16 h -1 A 1.5 1.5 0 0 1 4 14.5 v -8 A 1.5 1.5 0 0 1 5.5 5 Z", 1.75f) }
    val Embed: ImageVector by lazy { icon("Embed", "M 6 5 h 12 a 2 2 0 0 1 2 2 v 10 a 2 2 0 0 1 -2 2 h -12 a 2 2 0 0 1 -2 -2 v -10 a 2 2 0 0 1 2 -2 Z M 8.5 8.5 v 7 M 12 9.5 h 4.5 M 12 14.5 h 3", 1.75f) }
    val Layout: ImageVector by lazy { icon("Layout", "M 6 4.5 h 3 a 1.5 1.5 0 0 1 1.5 1.5 v 3 a 1.5 1.5 0 0 1 -1.5 1.5 h -3 a 1.5 1.5 0 0 1 -1.5 -1.5 v -3 a 1.5 1.5 0 0 1 1.5 -1.5 Z M 15 4.5 h 3 a 1.5 1.5 0 0 1 1.5 1.5 v 3 a 1.5 1.5 0 0 1 -1.5 1.5 h -3 a 1.5 1.5 0 0 1 -1.5 -1.5 v -3 a 1.5 1.5 0 0 1 1.5 -1.5 Z M 6 13.5 h 3 a 1.5 1.5 0 0 1 1.5 1.5 v 3 a 1.5 1.5 0 0 1 -1.5 1.5 h -3 a 1.5 1.5 0 0 1 -1.5 -1.5 v -3 a 1.5 1.5 0 0 1 1.5 -1.5 Z M 15 13.5 h 3 a 1.5 1.5 0 0 1 1.5 1.5 v 3 a 1.5 1.5 0 0 1 -1.5 1.5 h -3 a 1.5 1.5 0 0 1 -1.5 -1.5 v -3 a 1.5 1.5 0 0 1 1.5 -1.5 Z", 1.75f) }
    val Globe: ImageVector by lazy { icon("Globe", "M 20.5 12 a 8.5 8.5 0 1 1 -17 0 a 8.5 8.5 0 1 1 17 0 Z M 3.5 12 h 17 M 12 3.5 c 2.5 2.3 3.7 5.2 3.7 8.5 s -1.2 6.2 -3.7 8.5 c -2.5 -2.3 -3.7 -5.2 -3.7 -8.5 S 9.5 5.8 12 3.5 Z", 1.75f) }
    val Hourglass: ImageVector by lazy { icon("Hourglass", "M 7 4 h 10 M 7 20 h 10 M 8 4 c 0 4 4 5 4 8 s -4 4 -4 8 M 16 4 c 0 4 -4 5 -4 8 s 4 4 4 8", 1.75f) }
    val Exit: ImageVector by lazy { icon("Exit", "M 10 4.5 H 6.5 A 1.5 1.5 0 0 0 5 6 v 12 a 1.5 1.5 0 0 0 1.5 1.5 H 10 M 14.5 8 l 4 4 l -4 4 M 18.5 12 H 9.5", 1.75f) }
    val Ban: ImageVector by lazy { icon("Ban", "M 20.5 12 a 8.5 8.5 0 1 1 -17 0 a 8.5 8.5 0 1 1 17 0 Z M 6 6 l 12 12", 1.75f) }
    val Braces: ImageVector by lazy { icon("Braces", "M 9 4.5 C 7 4.5 6.5 5.5 6.5 7 v 2.5 c 0 1.5 -0.8 2.5 -2.5 2.5 c 1.7 0 2.5 1 2.5 2.5 V 17 c 0 1.5 0.5 2.5 2.5 2.5 M 15 4.5 c 2 0 2.5 1 2.5 2.5 v 2.5 c 0 1.5 0.8 2.5 2.5 2.5 c -1.7 0 -2.5 1 -2.5 2.5 V 17 c 0 1.5 -0.5 2.5 -2.5 2.5", 1.75f) }
    val Required: ImageVector by lazy { icon("Required", "M 12 5 v 9 M 12 19 h 0.01", 2.2f) }
    val OpenNew: ImageVector by lazy { icon("OpenNew", "M 14 4.5 h 5.5 V 10 M 19.5 4.5 L 11 13 M 17.5 14 v 3.5 A 1.5 1.5 0 0 1 16 19 H 6.5 A 1.5 1.5 0 0 1 5 17.5 V 8 A 1.5 1.5 0 0 1 6.5 6.5 H 10", 1.75f) }
    val Link: ImageVector by lazy { icon("Link", "M 10 14 a 3.5 3.5 0 0 0 5 0 l 3 -3 a 3.5 3.5 0 0 0 -5 -5 l -1 1 M 14 10 a 3.5 3.5 0 0 0 -5 0 l -3 3 a 3.5 3.5 0 0 0 5 5 l 1 -1", 1.75f) }
    val Refresh: ImageVector by lazy { icon("Refresh", "M 19.5 12 a 7.5 7.5 0 1 1 -2.2 -5.3 M 19.5 4.5 v 4 h -4", 1.75f) }
    val More: ImageVector by lazy { icon("More", "M 12 5.5 h 0.01 M 12 12 h 0.01 M 12 18.5 h 0.01", 3.0f) }
    val EyeOff: ImageVector by lazy { icon("EyeOff", "M 3 12 c 2 -4 5.2 -6 9 -6 s 7 2 9 6 c -2 4 -5.2 6 -9 6 s -7 -2 -9 -6 Z M 15 12 a 3 3 0 1 1 -6 0 a 3 3 0 1 1 6 0 Z M 5 19 L 19 5", 1.75f) }
    val Moon: ImageVector by lazy { icon("Moon", "M 19.5 14.5 A 8 8 0 0 1 9.5 4.5 a 8 8 0 1 0 10 10 Z", 1.75f) }
    val Wave: ImageVector by lazy { icon("Wave", "M 3.5 12 c 2 -5 4 -5 6 0 s 4 5 6 0 s 3 -3 5 -1.5", 1.75f) }
    val Bubble: ImageVector by lazy { icon("Bubble", "M 13.5 14 a 4.5 4.5 0 1 1 -9 0 a 4.5 4.5 0 1 1 9 0 Z M 20 8 a 3 3 0 1 1 -6 0 a 3 3 0 1 1 6 0 Z M 19 16.5 a 1.5 1.5 0 1 1 -3 0 a 1.5 1.5 0 1 1 3 0 Z", 1.75f) }
    val CloudOff: ImageVector by lazy { icon("CloudOff", "M 7.5 18.5 h 9.5 a 4 4 0 0 0 0.6 -7.95 A 5.5 5.5 0 0 0 7 9.2 A 4.7 4.7 0 0 0 7.5 18.5 Z M 4 4 l 16 16", 1.75f) }
    val Project: ImageVector by lazy { icon("Project", "M 5.5 4 h 4 a 1.5 1.5 0 0 1 1.5 1.5 v 4 a 1.5 1.5 0 0 1 -1.5 1.5 h -4 a 1.5 1.5 0 0 1 -1.5 -1.5 v -4 a 1.5 1.5 0 0 1 1.5 -1.5 Z M 14.5 4 h 4 a 1.5 1.5 0 0 1 1.5 1.5 v 4 a 1.5 1.5 0 0 1 -1.5 1.5 h -4 a 1.5 1.5 0 0 1 -1.5 -1.5 v -4 a 1.5 1.5 0 0 1 1.5 -1.5 Z M 5.5 13 h 4 a 1.5 1.5 0 0 1 1.5 1.5 v 4 a 1.5 1.5 0 0 1 -1.5 1.5 h -4 a 1.5 1.5 0 0 1 -1.5 -1.5 v -4 a 1.5 1.5 0 0 1 1.5 -1.5 Z M 13 16.5 h 7 M 16.5 13 v 7", 1.75f) }
    val Select: ImageVector by lazy { icon("Select", "M 7 4 h 10 a 3 3 0 0 1 3 3 v 10 a 3 3 0 0 1 -3 3 h -10 a 3 3 0 0 1 -3 -3 v -10 a 3 3 0 0 1 3 -3 Z M 8.5 12.2 l 2.5 2.5 l 4.5 -5", 1.75f) }
    val Info: ImageVector by lazy { icon("Info", "M 20.5 12 a 8.5 8.5 0 1 1 -17 0 a 8.5 8.5 0 1 1 17 0 Z M 12 11 v 5 M 12 8 h 0.01", 1.9f) }
    val Rename: ImageVector by lazy { icon("Rename", "M 4.5 19.5 h 15 M 7 15.5 l 8.8 -8.8 a 1.6 1.6 0 0 1 2.3 0 l 0.1 0.1 a 1.6 1.6 0 0 1 0 2.3 L 9.4 17.9 L 6.5 18.5 Z", 1.75f) }
}
