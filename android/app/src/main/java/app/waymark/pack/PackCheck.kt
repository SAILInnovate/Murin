package app.waymark.pack

/**
 * Compares the files in a pack folder with the sizes its manifest promises, to catch interrupted copies.
 * Pure function so it can be tested without a phone.
 */
object PackCheck {
    /** @param expected file name to byte size from the manifest; @param actual size on disk, or null if the file is absent. */
    fun problems(expected: Map<String, Long>, actual: (String) -> Long?): List<String> =
        expected.mapNotNull { (name, want) ->
            val have = actual(name)
            when {
                have == null -> "$name is missing"
                have < want -> "$name is incomplete (${have / 1_000_000} MB of ${want / 1_000_000} MB) — copy it again"
                have > want -> "$name is larger than expected — it may be from a different build"
                else -> null
            }
        }
}
