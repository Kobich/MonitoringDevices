package com.android.appmanager.feature.filemanager

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.android.appmanager.feature.filemanager.presentation.FileManagerFeatureScreen
import java.io.File
import javax.inject.Inject

internal class FileManagerFeatureImpl @Inject constructor() : FileManagerFeatureApi {
    @Composable
    override fun FileManagerScreen(
        modifier: Modifier,
        onBackClick: () -> Unit,
        options: FileManagerOptions,
        onFileOpen: (File) -> Unit
    ) {
        FileManagerFeatureScreen(
            options = options,
            onBackClick = onBackClick,
            onFileOpen = onFileOpen,
            modifier = modifier
        )
    }
}
