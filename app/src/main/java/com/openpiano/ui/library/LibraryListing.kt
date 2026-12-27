package com.openpiano.ui.library

import com.openpiano.data.PieceEntity

enum class LibrarySort { Newest, TitleAZ }

/** Title search is case-insensitive; a blank query keeps every piece. */
internal fun List<PieceEntity>.filterAndSort(query: String, sort: LibrarySort): List<PieceEntity> {
    val needle = query.trim()
    val matching = if (needle.isEmpty()) this else filter { it.title.contains(needle, ignoreCase = true) }
    return when (sort) {
        LibrarySort.Newest -> matching.sortedByDescending { it.createdAt }
        LibrarySort.TitleAZ -> matching.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
    }
}

/** The file name without its extension, or empty when there is nothing usable. */
internal fun suggestedImportName(fileName: String?): String =
    fileName?.substringBeforeLast('.')?.trim().orEmpty()
