package com.openpiano.importer

/** A file could not be read or understood; [message] is suitable for showing to the user. */
class ImportException(override val message: String, cause: Throwable? = null) : Exception(message, cause)
