package dev.popcat19.thorutil.ram_mode

internal const val DROIDDECK = "com.droiddeck.launcher"
internal val thorRamBlocks = 360..383
private val ramPackagePattern = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
private val ramBootIdPattern = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")

internal fun validRamPackage(name: String) = name.length <= 255 && ramPackagePattern.matches(name)
internal fun validRamBootId(id: String) = ramBootIdPattern.matches(id)

internal enum class RamZone { OFFLINE, MOVABLE, NORMAL }

internal data class RamBlock(val zone: RamZone?, val removable: Boolean)

internal fun ramBlock(state: String, zones: String, removable: String): RamBlock {
    val valid = zones.trim().split(Regex("\\s+")).toSet()
    val zone = when (state) {
        "offline" -> RamZone.OFFLINE.takeIf { "Movable" in valid && "Normal" in valid }
        "online" -> when (valid) {
            setOf("Movable") -> RamZone.MOVABLE
            setOf("Normal") -> RamZone.NORMAL
            else -> null
        }
        else -> null
    }
    return RamBlock(zone, removable == "1")
}

internal fun mayMoveToNormal(block: RamBlock) = when (block.zone) {
    RamZone.OFFLINE -> true
    RamZone.MOVABLE -> block.removable
    else -> false
}

internal data class RamJournal(val boot: String, val app: String, val original: Map<Int, RamZone>) {
    fun encode(): String = (listOf(boot, "app=$app") + original.toSortedMap().map { (id, zone) -> "$id=$zone" }).joinToString("\n")

    companion object {
        fun decode(text: String): RamJournal? {
            val lines = text.lines()
            val boot = lines.first()
            if (!validRamBootId(boot)) return null
            val appLine = lines.getOrNull(1)?.takeIf { it.startsWith("app=") }
            val app = appLine?.removePrefix("app=") ?: DROIDDECK
            if (!validRamPackage(app)) return null
            val blocks = mutableMapOf<Int, RamZone>()
            for (line in lines.drop(if (appLine == null) 1 else 2)) {
                val id = line.substringBefore('=').toIntOrNull()?.takeIf { it in thorRamBlocks } ?: return null
                val zone = when (line.substringAfter('=', "")) {
                    "MOVABLE" -> RamZone.MOVABLE
                    "OFFLINE" -> RamZone.OFFLINE
                    else -> return null
                }
                if (blocks.put(id, zone) != null) return null
            }
            return RamJournal(boot, app, blocks)
        }
    }
}

internal fun alreadyRestored(original: RamZone, observed: RamZone?) =
    observed == original || original == RamZone.OFFLINE && observed == RamZone.MOVABLE
