package com.cataiyst.web

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Commit
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.List
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Output
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size

/**
 * The shell's icons, named by their meaning and resolved to the same Material vectors the
 * Android shell uses (`Icons.Outlined.Terminal`, `Icons.Default.Menu` …). Nothing here is
 * hand-drawn: one glyph set for both shells keeps the two UIs the same UI.
 */
enum class WebIcon {
    Menu, Undo, Redo, Lock, Play, Panel, Sun, Moon, Close, Back,
    Search, ChevronDown, ArrowUp, ArrowDown, Check, DoneAll, Replace, Edit, Settings, Extension,
    Terminal, Commit, Task, Output, Heart, Build, Robot, List, Document,
}

private fun WebIcon.vector(): ImageVector = when (this) {
    WebIcon.Menu -> Icons.Default.Menu
    WebIcon.Undo -> Icons.Default.Undo
    WebIcon.Redo -> Icons.Default.Redo
    WebIcon.Lock -> Icons.Default.Lock
    WebIcon.Play -> Icons.Default.PlayArrow
    WebIcon.Panel -> Icons.Default.List
    WebIcon.Sun -> Icons.Default.LightMode
    WebIcon.Moon -> Icons.Default.DarkMode
    WebIcon.Close -> Icons.Default.Close
    WebIcon.Back -> Icons.Default.ArrowBack
    WebIcon.Search -> Icons.Default.Search
    WebIcon.ChevronDown -> Icons.Default.KeyboardArrowDown
    WebIcon.ArrowUp -> Icons.Default.KeyboardArrowUp
    WebIcon.ArrowDown -> Icons.Default.KeyboardArrowDown
    WebIcon.Check -> Icons.Default.Check
    WebIcon.DoneAll -> Icons.Default.DoneAll
    WebIcon.Replace -> Icons.Outlined.FindReplace
    WebIcon.Edit -> Icons.Default.Edit
    WebIcon.Settings -> Icons.Default.Settings
    WebIcon.Extension -> Icons.Outlined.Extension
    // Panel strip: the same mapping as Android's panelIcon().
    WebIcon.Terminal -> Icons.Outlined.Terminal
    WebIcon.Commit -> Icons.Outlined.Commit
    WebIcon.Task -> Icons.Outlined.PlayArrow
    WebIcon.Output -> Icons.Outlined.Output
    WebIcon.Heart -> Icons.Outlined.MonitorHeart
    WebIcon.Build -> Icons.Outlined.Build
    WebIcon.Robot -> Icons.Outlined.SmartToy
    WebIcon.List -> Icons.Outlined.List
    WebIcon.Document -> Icons.Default.InsertDriveFile
}

@Composable
fun WebIconGlyph(
    icon: WebIcon,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    glyphSize: Dp = 18.dp,
) {
    Icon(
        imageVector = icon.vector(),
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(glyphSize),
    )
}
