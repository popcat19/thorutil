package dev.popcat19.thorutil.pmd

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.popcat19.thorutil.NumberSetting
import dev.popcat19.thorutil.SwitchRow
import dev.popcat19.thorutil.recents.PromptGlyph

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PmdThemeCard(
    inheritM3: Boolean,
    m3Hue: Int?,
    manualHue: Int,
    dark: Boolean,
    onInheritM3Change: (Boolean) -> Unit,
    onManualHueChange: (Int) -> Unit,
    onDarkChange: (Boolean) -> Unit,
) {
    val p = LocalPmdPalette.current
    val effectiveHue = if (inheritM3 && m3Hue != null) m3Hue else manualHue
    val quickActions = LocalPmdQuickActions.current
    DisposableEffect(quickActions, dark) {
        quickActions?.set(
            SettingsCardId.THEME,
            listOf(
                PmdQuickAction(PromptGlyph.X, if (dark) "Light" else "Dark") { onDarkChange(!dark) },
                PmdQuickAction(PromptGlyph.Y, "Reset") {
                    onInheritM3Change(false)
                    onManualHueChange(PmdColor.DEFAULT_HUE)
                    onDarkChange(true)
                },
            ),
        )
        onDispose { quickActions?.clear(SettingsCardId.THEME) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(PmdDimen.space0md)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0md),
        ) {
            Text(
                "PMD Theme",
                color = p.base06,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            PmdBadge("${effectiveHue}°")
            PmdBadge(if (dark) "DARK" else "LIGHT")
        }

        SwitchRow(
            title = "Inherit Material You hue",
            subtitle = if (m3Hue != null) "Wallpaper seed hue: ${m3Hue}°" else "Wallpaper seed achromatic; falls back to manual HueDeg",
            checked = inheritM3,
            onCheckedChange = onInheritM3Change,
        )

        SwitchRow(
            title = "Dark scheme",
            subtitle = "Flat OKLCH lightness tiers (4x floor, 8x card, 80×12% surface)",
            checked = dark,
            onCheckedChange = onDarkChange,
        )

        NumberSetting(
            label = "HueDeg",
            value = effectiveHue.toFloat(),
            range = 0f..359f,
            step = 5f,
            decimals = 0,
            unit = "°",
            slider = true,
            onChange = { v ->
                if (inheritM3) onInheritM3Change(false)
                onManualHueChange(v.toInt())
            },
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
            verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
        ) {
            PmdColor.presets.forEach { preset ->
                val swatchColor = Color(PmdColor.oklchToArgb(0.72, 0.14, preset.hue.toDouble()))
                PmdHueSwatch(
                    color = swatchColor,
                    selected = !inheritM3 && effectiveHue == preset.hue,
                    label = preset.name,
                    onClick = {
                        if (inheritM3) onInheritM3Change(false)
                        onManualHueChange(preset.hue)
                    },
                )
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
            verticalArrangement = Arrangement.spacedBy(PmdDimen.space0sm),
        ) {
            PmdTierPill("4x", bg = p.base00, fg = p.base05)
            PmdTierPill("8x", bg = p.base01, fg = p.base05, border = p.base02)
            PmdTierPill("80×12%", bg = p.base02, fg = p.base05)
            PmdTierPill("64x", bg = p.base02, fg = p.base04)
            PmdTierPill("80x", bg = p.base05, fg = p.base00)
            PmdTierPill("88x", bg = p.base06, fg = p.base00)
            PmdBadge("100x", critical = true)
        }
    }
}

@Composable
private fun PmdTierPill(label: String, bg: Color, fg: Color, border: Color? = null) {
    val shape = RoundedCornerShape(PmdDimen.radiusPill)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(bg, shape)
            .then(if (border != null) Modifier.border(PmdDimen.stroke0xs, border, shape) else Modifier)
            .padding(horizontal = PmdDimen.space0md, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = fg,
            style = MaterialTheme.typography.labelSmall,
        )
    }
}
