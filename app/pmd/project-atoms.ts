// Purpose: Reproduces ThorUtil's native atom contract from a clean canonical PMD checkout.

import { createHash } from "node:crypto";
import { dirname, resolve } from "node:path";
import { pathToFileURL } from "node:url";

const [checkout, mode] = Bun.argv.slice(2);
if (!checkout || (mode && mode !== "--check")) {
	throw new Error("Usage: bun app/pmd/project-atoms.ts PMD_CHECKOUT [--check]");
}
const upstream = resolve(checkout);
const git = (...args: string[]) => Bun.spawnSync(["git", "-C", upstream, ...args]);
const status = git("status", "--porcelain");
const head = git("rev-parse", "HEAD");
if (status.exitCode || head.exitCode || status.stdout.toString().trim()) {
	throw new Error("Expected a clean PMD Git checkout");
}
const revision = head.stdout.toString().trim();
const load = (path: string) => import(pathToFileURL(resolve(upstream, `src/ts/${path}.ts`)).href);
const { actionGeometry, actionIconSize, actionStates, atomPx, atomStroke, checkboxGeometry,
	checkboxStates, dropdownGeometry, fieldGeometry, fieldStates, joinedPositions, railPaint, railRadii, railTokens } = await load("pmd/atom-specs");
const { FONT_FAMILIES, FONT_WEIGHTS, LINE_HEIGHT, numericTokenSet, TYPOGRAPHY } = await load("pmd/penpot-tokens");
const { atomCss } = await load("playground/atom-css");
const css: string = atomCss();
if (css !== await Bun.file(resolve(upstream, "dist/atom-tokens.css")).text()) {
	throw new Error("Generated playground atom CSS differs from the pinned distribution");
}
const tokenFile = await Bun.file(resolve(upstream, "dist/pmd-tokens.json")).json();
if (JSON.stringify(numericTokenSet()) !== JSON.stringify(tokenFile["pmd/numeric"])) {
	throw new Error("Generated numeric tokens differ from the pinned distribution");
}
const playground = await Bun.file(resolve(upstream, "src/ts/playground/playground.css")).text();
const catalog = await Bun.file(resolve(upstream, "src/ts/playground/catalog.css")).text();

function declarations(styles: string, selector: string): Record<string, string> {
	const rule = styles.split("}").find(part => part.includes(selector));
	if (!rule?.includes("{")) throw new Error(`Missing PMD CSS rule: ${selector}`);
	return Object.fromEntries([...rule.split("{").at(-1)!.matchAll(/([\w-]+):\s*([^;]+);/g)]
		.map(([, key, value]) => [key, value.trim()]));
}

function role(value: string) {
	if (value === "transparent") return null;
	const token = /^var\(--(base0[0-9A-F])\)$/.exec(value)?.[1];
	if (!token) throw new Error(`Expected a PMD palette role, got ${value}`);
	return token;
}

const actionPress = declarations(css, ".button, .dropdown-option):active:not(:disabled)");
const dangerPress = declarations(css, ".button, .dropdown-option).danger:active");
const selectedPress = declarations(css, '.primary):active:not(:disabled)');
const cta = declarations(css, ".button.primary:not(:disabled):not(.danger)");
const uncheckedPress = declarations(css, ":not(:checked, :indeterminate):active");
const checkedPress = declarations(css, ":is(:checked, :indeterminate):active");
const fieldPress = declarations(css, ".input-shell:active:not(:has(:disabled))");
const fieldEditing = declarations(catalog, '.input-shell[data-editing="true"]');
const railPress = declarations(playground, '.slider:is(:active, [data-dragging="true"]):not([aria-disabled="true"])');
const railPressState = /^var\(--rail-paint-(\w+)\)$/.exec(railPress.background)?.[1];
if (!railPressState || !(railPressState in railPaint)) throw new Error("Unknown pressed rail paint");
const choice = declarations(catalog, "\n.choice {");
if (choice["min-height"] !== "var(--action-height)") throw new Error("Unknown choice minimum height");
const placeholder = declarations(playground, ".input-shell :is(input, textarea):enabled::placeholder");
const stencilHover = declarations(catalog, ".choice:hover");
const stencilFocus = declarations(catalog, "\n.choice:has(:is(:focus-visible, [data-gamepad-focus])):not(:active):not(:has(:active)) { outline-color");
const type = (name: string) => {
	const { family, size, weight } = TYPOGRAPHY[name];
	return { family: FONT_FAMILIES[family].value, size: atomPx(`font-px.${size}`),
		weight: Number(FONT_WEIGHTS[weight]), lineHeight: Number(LINE_HEIGHT) };
};
const styled = (states: Record<string, { fill: string; text: string; outline?: string; typography: string }>) =>
	Object.fromEntries(Object.entries(states).map(([name, { fill, text, outline, typography }]) =>
		[name, { fill, text, outline: outline ?? null, weight: type(typography).weight }]));
const lengths = (values: Record<string, string>) =>
	Object.fromEntries(Object.entries(values).map(([name, token]) => [name, atomPx(token)]));
const cornerLengths = (values: Record<string, string[]>) =>
	Object.fromEntries(Object.entries(values).map(([name, tokens]) => [name, tokens.map(atomPx)]));
const action = styled(actionStates);
const selectionHeld = { fill: role(selectedPress["--action-fill"]), text: role(selectedPress["--action-text"]),
	outline: role(selectedPress["--action-ring"]), weight: Number(selectedPress["--action-weight"]) };
const fields = styled(fieldStates);
const snapshot = {
	schemaVersion: 2,
	source: { repo: "https://dawn.wine/popcat19/project-minimalist-design.git", revision },
	stroke: atomPx(atomStroke),
	spacing: lengths({ compact: "spacing-px.0sm", pair: "spacing-px.0md" }),
	stencil: { height: atomPx(actionGeometry.height), radius: atomPx("radius-px.0md"),
		hover: role(stencilHover.outline.split(" ").at(-1)!), focus: role(stencilFocus["outline-color"]) },
	action: {
		geometry: lengths({ ...actionGeometry, icon: actionIconSize }),
		joined: cornerLengths(joinedPositions),
		type: type(actionStates.rest.typography),
		ctaWeight: Number(cta["--action-weight"]),
		states: { ...action,
			pressed: { ...action.rest, outline: role(actionPress["--action-ring"]) },
			"nested-pressed": { ...action.nested, outline: role(actionPress["--action-ring"]) },
			"selected-pressed": selectionHeld,
			"danger-pressed": { fill: role(dangerPress["--action-fill"]), text: role(dangerPress["--action-text"]),
				outline: role(dangerPress["--action-ring"]), weight: Number(dangerPress["--action-weight"]) },
		},
	},
	checkbox: {
		geometry: lengths({ width: checkboxGeometry.width, height: checkboxGeometry.height, radius: checkboxGeometry.radius }),
		states: { ...Object.fromEntries(Object.entries(checkboxStates).filter(([, state]) => (state as { mark: string | null }).mark === null)),
			"selected-pressed": { fill: role(checkedPress["--choice-fill"]), ring: role(checkedPress["--choice-ring"]) },
			"unselected-pressed": { fill: role(uncheckedPress["--choice-fill"]), ring: role(uncheckedPress["--choice-ring"]) },
		},
	},
	dropdownOption: lengths(dropdownGeometry.option),
	field: {
		geometry: lengths({ height: fieldGeometry.height, minWidth: fieldGeometry.minWidth, block: fieldGeometry.block,
			shell: fieldGeometry.shell, label: fieldGeometry.label, radius: fieldGeometry.radius }),
		type: type(fieldStates.rest.typography),
		placeholder: role(placeholder.color),
		states: { ...fields, pressed: { ...fields.rest, outline: role(fieldPress["--field-ring"]) },
			editing: { ...fields.rest, outline: role(fieldEditing["outline-color"]) } },
	},
	rail: {
		geometry: lengths({ bar: railTokens.bar, height: railTokens.height, gap: railTokens.gap,
			knob: railTokens.knob, outer: railTokens.outer }),
		paint: { ...railPaint, pressed: railPaint[railPressState] },
		radii: cornerLengths({ leading: railRadii.leading, trailing: railRadii.trailing }),
	},
};
const json = `${JSON.stringify(snapshot, null, "\t")}\n`;
const digest = `${createHash("sha256").update(json).digest("hex")}\n`;
for (const [name, content] of [["pmd-components.json", json], ["pmd-components.sha256", digest]]) {
	const path = resolve(dirname(Bun.main), name);
	if (mode === "--check") {
		if (await Bun.file(path).text() !== content) throw new Error(`Projection drift: ${name}`);
	} else {
		await Bun.write(path, content);
	}
}
