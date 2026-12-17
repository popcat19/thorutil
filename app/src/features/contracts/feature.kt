package dev.popcat19.thorutil.features

// Purpose: Describe portable feature factories and validate host assembly before binding.
internal class Feature<H, T>(
    val id: String,
    val requires: Set<String> = emptySet(),
    val replaces: String? = null,
    val create: (H) -> T,
) {
    init {
        require(id.matches(Regex("[A-Za-z][A-Za-z0-9_.-]*"))) { "Invalid feature ID: $id" }
    }
}

// Replacements keep the original slot so lifecycle order stays deterministic.
internal fun <H, T> composeFeatures(
    builtIns: List<Feature<H, T>>,
    extensions: List<Feature<H, T>>,
): List<Feature<H, T>> {
    val replacements = extensions.filter { it.replaces != null }
    val byTarget = replacements.associateBy { it.replaces }
    require(byTarget.size == replacements.size) { "Conflicting replacements" }
    require(builtIns.map { it.id }.containsAll(byTarget.keys)) { "Unknown replacement target" }
    return builtIns.map { byTarget[it.id] ?: it } + extensions.filter { it.replaces == null }
}

internal class FeatureCatalog<H, T>(features: List<Feature<H, T>>) {
    private val entries = features.associateBy { it.id }

    init {
        require(entries.size == features.size) { "Duplicate feature ID" }
    }

    fun bind(host: H, capabilities: Set<String>): List<T> {
        for (feature in entries.values) {
            val missing = feature.requires - capabilities
            require(missing.isEmpty()) { "${feature.id} needs $missing" }
        }
        return entries.values.map { it.create(host) }
    }
}
