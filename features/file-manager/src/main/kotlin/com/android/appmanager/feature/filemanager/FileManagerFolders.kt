package com.android.appmanager.feature.filemanager

/** A feature-owned folder directly inside the standalone manager's storage. */
data class FileManagerFolder(val name: String) {
    init {
        require(name.isNotBlank() && name == name.trim() && name != "." && name != "..")
        require(name.none { it in "/\\:" || it.isISOControl() })
        require(name.toByteArray(Charsets.UTF_8).size <= 255)
    }

    /** Opens the folder as the root of an embedded file manager. */
    val storage: FileStorage get() = FileStorage.Default.child(this)
}

/** The full catalog reserves names; only [allowed] folders appear in the standalone manager. */
class FileManagerFolders(
    known: Set<FileManagerFolder> = emptySet(),
    allowed: Set<FileManagerFolder> = emptySet()
) {
    internal val reservedNames = known.map { it.name }.toSet()
    private val allowedNames = allowed.map { it.name }.toSet()

    init {
        require(reservedNames.containsAll(allowedNames)) { "Allowed folders must belong to the catalog" }
    }

    internal fun hides(name: String): Boolean = name in reservedNames && name !in allowedNames
}
