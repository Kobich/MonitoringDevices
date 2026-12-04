package com.android.appmanager.feature.filemanager

/** Initial settings for a file manager screen. Administrator rules are applied separately. */
data class FileManagerOptions(
    val storage: FileStorage = FileStorage.Default,
    val folders: FileManagerFolders = FileManagerFolders(),
    val enabledActions: Set<FileManagerAction> = FileManagerAction.entries.toSet()
) {
    init {
        require(storage == FileStorage.Default || folders.reservedNames.isEmpty()) {
            "The feature folder catalog only applies to the standalone root"
        }
    }
}
