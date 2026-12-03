package com.arya.music.data

import java.util.Locale

fun libraryGroupKey(value: String): String =
    value.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT).ifBlank { "unknown" }
