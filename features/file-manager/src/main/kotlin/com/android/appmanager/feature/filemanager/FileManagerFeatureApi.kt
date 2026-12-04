package com.android.appmanager.feature.filemanager

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import java.io.File

/**
 * Consumes system Back below the root or while items are selected. Administrator rules further restrict the
 * actions enabled for each entry point.
 */
interface FileManagerFeatureApi {
    @Composable
    fun FileManagerScreen(
        modifier: Modifier,
        onBackClick: () -> Unit,
        onFileOpen: (File) -> Unit
    ) = FileManagerScreen(modifier, onBackClick, FileManagerOptions(), onFileOpen)

    @Composable
    fun FileManagerScreen(
        storage: FileStorage,
        modifier: Modifier,
        onBackClick: () -> Unit,
        onFileOpen: (File) -> Unit
    ) = FileManagerScreen(modifier, onBackClick, FileManagerOptions(storage = storage), onFileOpen)

    /** Opens the screen with a fixed set of [options] for this entry point. */
    @Composable
    fun FileManagerScreen(
        modifier: Modifier,
        onBackClick: () -> Unit,
        options: FileManagerOptions,
        onFileOpen: (File) -> Unit
    )
}
