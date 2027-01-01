package com.comicjunction.app.backup

import androidx.compose.runtime.Immutable

@Immutable
data class BackupManifest(
    val version: Int = CURRENT_VERSION,
    val exportedAt: Long = 0L,
    val appVersion: String = "",
    val publicCount: Int = 0,
    val hasPrivate: Boolean = false
) {
    companion object {
        const val CURRENT_VERSION = 1
    }
}

@Immutable
data class ExportResultSummary(
    val mainCount: Int,
    val includedPrivate: Boolean
)

@Immutable
data class ImportResultSummary(
    val mainCount: Int,
    val privateCount: Int,
    val includedPrivate: Boolean,
    val replaced: Boolean
)

class WrongPasswordException : Exception("Wrong password for the private backup.")

class InvalidBackupException(message: String) : Exception(message)
