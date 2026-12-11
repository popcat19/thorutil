package dev.popcat19.thorutil.ram_mode

import android.os.Build
import dev.popcat19.thorutil.Priv
import java.io.File

internal object RamKernel {
    private const val memory = "/sys/devices/system/memory"
    private const val supportedBuild = "Thor_V1.0.0.377_20260206_165408_user"
    val supported get() = Build.MODEL == "AYN Thor" && Build.VERSION.SDK_INT == 33 && Build.DISPLAY == supportedBuild

    private const val readBoot = "IFS= read -r boot </proc/sys/kernel/random/boot_id || exit 1"
    private const val checkLayout = """
        IFS= read -r cmdline </proc/cmdline || exit 1
        case " ${'$'}cmdline " in *' mem=12587761664B '*) ;; *) exit 1 ;; esac
        IFS= read -r size <$memory/block_size_bytes || exit 1
        [ "${'$'}size" = 8000000 ] || exit 1
    """
    private fun appCheck(app: String): String {
        require(validRamPackage(app))
        return """
        watched_app_active() {
            processes=${'$'}(/system/bin/toybox ps -A -o PID,NAME) || return 2
            printf '%s\n' "${'$'}processes" | (
                uncertain=0
                while read -r pid name; do
                    case "${'$'}pid" in ''|*[!0-9]*) continue ;; esac
                    case "${'$'}name" in '$app'|'$app':*) ;; *) continue ;; esac
                    if ! IFS= read -r -d '' process_name <"/proc/${'$'}pid/cmdline"; then
                        [ ! -d "/proc/${'$'}pid" ] || uncertain=2
                        continue
                    fi
                    case "${'$'}process_name" in '$app'|'$app':*) ;; *) continue ;; esac
                    if ! IFS= read -r adj <"/proc/${'$'}pid/oom_score_adj"; then
                        [ ! -d "/proc/${'$'}pid" ] || uncertain=2
                        continue
                    fi
                    if [ "${'$'}adj" -lt 900 ]; then exit 0; fi
                    [ "${'$'}adj" -ge 900 ] || uncertain=2
                done
                [ "${'$'}uncertain" = 0 ] || exit 2
                exit 1
            )
        }
        """.trimIndent()
    }

    data class Snapshot(val boot: String, val active: Boolean, val blocks: Map<Int, RamBlock>)

    private fun lockCommand(lock: File): String {
        val quoted = "'${lock.absolutePath.replace("'", "'\\''")}'"
        return "exec 9<>$quoted && /system/bin/toybox flock -n 9 || exit 1"
    }

    fun inspect(lock: File, app: String): Snapshot? {
        val result = Priv.shRoot("""(
            ${lockCommand(lock)}
            $readBoot
            $checkLayout
            cd $memory || exit 1
            for id in 352 359 ${thorRamBlocks.joinToString(" ")}; do
                [ -d "memory${'$'}id" ] || exit 1
            done
            ${appCheck(app)}
            watched_app_active
            case ${'$'}? in 0) active=1 ;; 1) active=0 ;; *) exit 1 ;; esac
            printf '%s|%s\n' "${'$'}boot" "${'$'}active"
            for id in ${thorRamBlocks.joinToString(" ")}; do
                dir="memory${'$'}id"
                IFS= read -r state <"${'$'}dir/state" || exit 1
                IFS= read -r zones <"${'$'}dir/valid_zones" || exit 1
                IFS= read -r removable <"${'$'}dir/removable" || exit 1
                printf '%s|%s|%s|%s\n' "${'$'}id" "${'$'}state" "${'$'}zones" "${'$'}removable"
            done
        )""".trimIndent())
        if (result.code != 0) return null
        val lines = result.out.lines()
        val header = lines.first().split('|')
        if (header.size != 2 || !validRamBootId(header[0]) || header[1] !in setOf("0", "1")) return null
        val blocks = mutableMapOf<Int, RamBlock>()
        for (line in lines.drop(1)) {
            val fields = line.split('|')
            if (fields.size != 4) return null
            val id = fields[0].toIntOrNull()?.takeIf { it in thorRamBlocks } ?: return null
            if (blocks.put(id, ramBlock(fields[1], fields[2], fields[3])) != null) return null
        }
        return Snapshot(header[0], header[1] == "1", blocks).takeIf { blocks.size == thorRamBlocks.count() }
    }

    fun transition(lock: File, app: String, boot: String, id: Int, from: RamZone, to: RamZone, restoring: Boolean) {
        require(id in thorRamBlocks && validRamBootId(boot))
        val expectedState = if (from == RamZone.OFFLINE) "offline" else "online"
        val expectedZone = when (from) {
            RamZone.OFFLINE -> ""
            RamZone.MOVABLE -> "Movable"
            RamZone.NORMAL -> "Normal"
        }
        val online = when (to) {
            RamZone.OFFLINE -> ""
            RamZone.MOVABLE -> "online_movable"
            RamZone.NORMAL -> "online_kernel"
        }
        val rollback = if (from == RamZone.NORMAL) "online_kernel" else "online_movable"
        val activityCheck = if (restoring) 1 else 0
        Priv.shRoot("""(
            ${lockCommand(lock)}
            $readBoot
            [ "${'$'}boot" = "$boot" ] || exit 1
            $checkLayout
            cd $memory/memory$id || exit 1
            IFS= read -r state_now <state || exit 1
            IFS= read -r zones_now <valid_zones || exit 1
            [ "${'$'}state_now" = "$expectedState" ] || exit 1
            if [ "${'$'}state_now" = online ]; then
                [ "${'$'}zones_now" = "$expectedZone" ] || exit 1
                IFS= read -r removable <removable || exit 1
                [ "${'$'}removable" = 1 ] || exit 1
            else
                case " ${'$'}zones_now " in *' Movable '*) ;; *) exit 1 ;; esac
                case " ${'$'}zones_now " in *' Normal '*) ;; *) exit 1 ;; esac
            fi
            ${appCheck(app)}
            watched_app_active
            [ "${'$'}?" = "$activityCheck" ] || exit 1
            if [ "${'$'}state_now" = online ]; then
                printf '%s\n' offline >state || exit 1
            fi
            if [ -n "$online" ] && ! printf '%s\n' "$online" >state; then
                if [ "${'$'}state_now" = online ]; then printf '%s\n' "$rollback" >state; fi
                exit 1
            fi
        )""".trimIndent())
    }
}
