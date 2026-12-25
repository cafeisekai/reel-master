package com.kerneldroid.karchiver.presentation.browser

import androidx.compose.runtime.staticCompositionLocalOf
import java.io.File

/** Mengirim file ke Remoter Reel Master. Null = menunya disembunyikan. */
val LocalKirimRemoter = staticCompositionLocalOf<((List<File>) -> Unit)?> { null }
