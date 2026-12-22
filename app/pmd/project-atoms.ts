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
const { componentContract } = await load("pmd/component-contract");
const { numericTokenSet } = await load("pmd/penpot-tokens");
const { atomCss } = await load("playground/atom-css");
if (atomCss() !== await Bun.file(resolve(upstream, "dist/atom-tokens.css")).text()) {
	throw new Error("Generated playground atom CSS differs from the pinned distribution");
}
const tokenFile = await Bun.file(resolve(upstream, "dist/pmd-tokens.json")).json();
if (JSON.stringify(numericTokenSet()) !== JSON.stringify(tokenFile["pmd/numeric"])) {
	throw new Error("Generated numeric tokens differ from the pinned distribution");
}
const spec = await Bun.file(resolve(upstream, "dist/pmd-components.json")).json();
if (spec.schemaVersion !== 1 || JSON.stringify(componentContract()) !== JSON.stringify(spec)) {
	throw new Error("Expected the generated PMD component contract at schema 1");
}

if (spec.stratified?.version !== 1) throw new Error("Expected PMD Stratified version 1");
const { minHeight, radius, hover, focus } = spec.choiceRow;
const { height, minWidth, block, shell, label } = spec.field.geometry;
const { bar, gap, knob, outer } = spec.rail.geometry;
for (const level of ["row", "rail", "number"]) {
	for (const input of ["activate", "back", "up", "down", "left", "right"]) {
		if (!spec.rail.navigation?.[level]?.[input]) throw new Error(`Missing rail navigation: ${level}.${input}`);
	}
}
const toggles = Object.entries(spec.checkbox.states).filter(([name, state]) =>
	!name.endsWith("-pressed") && (state as { mark: string | null }).mark === null);
const pressed = (name: string) => {
	const { fill, ring } = spec.checkbox.states[name];
	return { fill, ring };
};
// PMD doc/spacing.md defines the asymmetric pattern, not a portable width policy.
// ThorUtil maps medium to landscape on handhelds and reserves no extra compact peek.
const { classifyElectron } = await load("pmd/electron-ruler");
const spacing = tokenFile["pmd/numeric"]["spacing-px"];
const px = (key: string) => {
	const raw = spacing[key].$value;
	if (!/^\d+px$/.test(raw)) throw new Error(`Expected whole PMD pixels: ${key}`);
	return Number(raw.slice(0, -2));
};
const measurements = {
	inset: px("0md"),
	columnGap: px("0lg"),
	minColumn: 280, narrow: 296, landscape: 360, medium: 344, wide: 408,
	handheld: 600, desktop: 960, compactDock: 768,
	glyphSize: 18, glyphInset: 6, glyphLabel: 10,
};
const settings = Object.fromEntries(Object.entries(measurements).map(([name, value]) => {
	const { rank, exception, onGrid } = classifyElectron(value, { domain: "linear", origin: 0, quantum: 1 });
	if (!onGrid || exception || rank == null) throw new Error(`Review PMD measurement: ${name} = ${value}`);
	return [name, { value, rank }];
}));
const snapshot = {
	schemaVersion: 2,
	source: { repo: "https://dawn.wine/popcat19/project-minimalist-design.git", revision },
	stratified: spec.stratified,
	interactionRow: spec.interactionRow,
	glyphPress: spec.glyphPress,
	settings,
	stroke: spec.stroke,
	spacing: spec.spacing,
	stencil: { height: minHeight, radius, hover, focus },
	action: spec.action,
	checkbox: {
		geometry: spec.checkbox.geometry,
		states: { ...Object.fromEntries(toggles),
			"selected-pressed": pressed("selected-pressed"),
			"unselected-pressed": pressed("unselected-pressed") },
	},
	dropdownOption: spec.dropdownOption,
	field: { ...spec.field, geometry: { height, minWidth, block, shell, label, radius: spec.field.geometry.radius } },
	rail: { ...spec.rail, geometry: { bar, height: spec.rail.geometry.height, gap, knob, outer } },
};
const json = `${JSON.stringify(snapshot, null, "\t")}\n`;
const digest = `${createHash("sha256").update(json).digest("hex")}\n`;
const files = [["pmd-components.json", json], ["pmd-components.sha256", digest]];
for (const fixture of ["stratified-navigation.json", "stratified-scroll.json"]) {
	files.push([`../src/test/resources/${fixture}`, await Bun.file(resolve(upstream, "test", fixture)).text()]);
}
for (const [name, content] of files) {
	const path = resolve(dirname(Bun.main), name);
	if (mode === "--check") {
		if (await Bun.file(path).text() !== content) throw new Error(`Projection drift: ${name}`);
	} else {
		await Bun.write(path, content);
	}
}
