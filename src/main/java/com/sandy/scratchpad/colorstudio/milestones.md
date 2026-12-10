# Color Studio — milestones

The plan for building Color Studio, a Swing desktop app for analysing and
optimising a painter's palette. It builds on the `colorwheel` work.

**References**
- Feature write-up and mock-up: https://claude.ai/artifact/J3Lwo3KmE8UJqCUmQHe57z and
  `~/temp/Palette Studio — Swing UI layout - Main window.html`.
  Treat both as general guidance, not as a specification.
- Package layout and dependency rules: the sections at the end of this file.

**How to use this file:** tick tasks as they land. Each milestone ends with
something you can run, described under **Done when**. Update the status table
when a milestone starts or finishes.

## Status

| #   | Milestone                              | Status      |
|-----|----------------------------------------|-------------|
| M0  | Restructure and build setup            | Done        |
| M1  | Application shell and core plumbing    | Done        |
| M2  | Colour space panel and inspector       | Done        |
| M3  | Custom palette and gamut               | Done        |
| M4  | Mixing pane                            | Not started |
| M5  | Target and optimal-mix search          | Not started |
| M6  | Sessions                               | Not started |
| M7  | Image I: load, view, sample            | Not started |
| M8  | Image II: operations pipeline          | Not started |
| M9  | Image III: clusters and optimisation   | Not started |
| M10 | Polish and acceptance                  | Not started |

---

## M0 — Restructure and build setup

- [x] Set `pom.xml` to Java 17 (`<release>17</release>`)
- [x] Add FlatLaf dependency (Jackson already present)
- [x] Move `com.sandy.scratchpad.colorwheel` → `com.sandy.scratchpad.colorstudio.colorwheel` (all subpackages)
- [x] Move `resources/colorwheel/*` → `resources/colorstudio/colorwheel/*`; update `PaletteConfigReader.DEFAULT_RESOURCE`
- [x] Let `WheelGeometry` work for a resizable, non-square component (centre and radius taken from the component's bounds); keep the existing constructor working for PNG export
- [x] Create empty package skeleton: `core`, `model`, `io`, `image`, `ui`

**Done when:** the project builds on Java 17, and `ColorWheelMain` still
writes the same `colorwheel.png`.

Notes: rolled back from Java 21 to **Java 17** (`release 17`, compiler plugin 3.13.0, Lombok
1.18.28 unchanged). Built and tested on JDK 17. Output checked byte for byte: the moved
`ColorWheelMain` writes the same PNG as before.

## M1 — Application shell and core plumbing

- [x] `ColorStudioMain`, `StudioFrame` with nested `JSplitPane`s (roughly 40% / 35% / 320 px)
- [x] `StudioActions` registry: one `Action` instance shared by menu and toolbar (actions that don't work yet are disabled)
- [x] `StudioMenuBar` (File, Edit, View, Palette, Mix, Image, Window, Help), `StudioToolBar`, `StatusBar`
- [x] `ui.theme.ThemeManager`: Light/Dark toggle, `FlatLaf.updateUI()`, choice saved with `java.util.prefs`
- [x] Theme `.properties` with custom keys (`Wheel.background`, `Wheel.grid`, `Wheel.axis.<family>`, `Mix.warnBackground`, `Target.color`, …)
- [x] `model.StudioModel`, sealed `ModelEvent` and `ModelListener`
- [x] `model.command.StudioCommand` + an `UndoManager` connected to the Undo/Redo actions
- [x] Placeholder panels in each region

**Done when:** the window opens with its full layout, the theme switches
without a restart and survives a relaunch, and Undo/Redo are connected (still
disabled).

Notes: run `com.sandy.scratchpad.colorstudio.ColorStudioMain`. Actions for later milestones
are disabled, with a tooltip naming their milestone. Tests: `CommandStackTest`, `WheelGeometryTest`.

## M2 — Colour space panel and inspector

- [x] `colorwheel.WheelMapper`: hex/RGB → (r, θ, L), the reverse of `paletteAppearance`; unit test that converting each supply paint there and back gives the same values
- [x] `colorwheel.HueFamily`: the nearest of the six axes
- [x] `ColourWheelComponent` drawn as layers: background, frame (reuse `L0_WheelFrameLayer`), colours, selection ring + label
- [x] `WheelHitTester`: click to select, hover tooltip (name · r · θ), labels placed so they stay inside the wheel
- [x] `FilterBar`: name search, family chips, r ≥ slider, θ from/to (range wraps through ±180°), Labels checkbox, Reset
- [x] Filtered-out colours are dimmed, not hidden; header shows "N of M shown"
- [x] Wheel fill: Off | Hue anchors | From supply paints, with a Strength slider; built as a cached image on a background thread
- [x] `InspectorPanel` for paints: swatch, name, hex, family, r, θ, L
- [x] Status bar shows the supply count and the selected colour

**Done when:** all 45 supply paints appear on the wheel, and filtering,
selecting, the inspector and wheel fill all work in both themes.

Notes:
- **Reuse.** `L0_WheelFrameLayer` gained a `Style` (colours and font scale). The PNG export
  uses `Style.PRINT` and the studio passes theme colours. L1's label placement moved to the
  shared `colorwheel.layers.LabelPlacer`. The export PNG is still byte-for-byte identical.
- **Round trip.** `WheelMapper` sends every supply paint to RGB and back: r within 0.01, L
  within 0.001. θ comes back within 0.9° wherever chroma ≥ 0.04. Dark, low-chroma earths
  (Burnt Umber, Van Dyke Brown, Payne's Grey) come back 2–5° off, because 8-bit rounding
  moves the hue of a near-grey colour.
- **Name filter.** It uses `PaletteManager`'s fuzzy match, which covers plain substring
  matches and also tolerates typos.
- **Selection.** Selection, filter and view settings are view state: set directly on the
  model, not undoable. Colours are identified by id; a paint's id is its name.
- **Swatch colours.** Wheel dots use the export's display colour, which lifts dark,
  low-saturation paints so they stay distinguishable. The inspector swatch and hex show
  the paint's true colour.
- **Labels.** Label placement is greedy (from L1): with every label on, a few crowded spots
  still overlap (e.g. Scarlet Lake / Cadmium Red).
- **Tests.** `WheelMapperTest`, `HueFamilyTest`, `WheelFillTest`, `WheelFilterTest`.

## M3 — Custom palette and gamut

- [x] `core.palette`: `ColorRef` (sealed: `PaintRef` | `MixRef`), `CustomPalette`
- [x] `PaletteListPanel` + `PaletteCellRenderer`: header counts, sort by θ | r | added, × to remove
- [x] Commands: add to palette, remove from palette, reorder (when sorted by "added")
- [x] Inspector "Add to palette" button (reads "In palette" and is disabled once added)
- [x] Selection kept in sync across wheel, palette list and inspector
- [x] `core.gamut.ConvexHull` + `Gamut.contains`; unit tests
- [x] Gamut layer (dotted outline, faint fill) + "Achievable gamut" checkbox
- [x] `io.PaletteFile` (with `version`) + New / Open / Save palette; "unsaved" marker; Save / Discard / Cancel prompt on close

**Done when:** you can build a palette, see its gamut, undo and redo the
changes, save it, and reload it to the same state.

Notes:
- **Undo.** `CustomPalette` is an immutable value. Every edit is one `PaletteEditCommand`
  that swaps before and after.
- **Name.** The palette's name is not part of the palette value: it comes from the file, so
  undo never renames.
- **Unsaved changes.** "Unsaved" means the current palette differs from the last
  opened/saved one, so undoing back to the saved state clears the marker. Opening or
  starting a palette clears the undo history.
- **Colour ids.** A paint's id is its name; mix ids start with `mix:` (M4).
- **Opening files.** Members not in the supply are left out with a warning. Files from a
  newer format version are refused.
- **Saving.** Saves write a temp file and move it into place, so a failed save never leaves
  a half-written file behind.
- **Gamut.** The gamut is the convex hull of the members' wheel vectors. Its straight edges
  stay straight on screen, because the wheel's screen mapping is linear in the vector.
- **Shared actions.** "Add selected to palette" (⇧⌘A) and "Remove selected from palette" are
  shared actions in the Palette menu. The inspector button uses the same action and reads
  "In palette" once added.
- **Palette list.** Click × or press Delete / Backspace to remove a row. Drag to reorder
  only works with Sort: added.
- **Tests.** `ConvexHullTest`, `GamutTest`, `CustomPaletteTest`, `PaletteFileTest`,
  `PaletteEditingTest` (43 tests in all).
- **Wheel gestures (added after M3).**
  - Click selects a paint.
  - Ctrl-click adds it to the palette.
  - Ctrl-Shift-click adds it to the mix. Until M4 there is no mixing pane, so it only beeps.
  - Right-click opens a menu: add or remove from the palette, add to mix, show only that hue
    family, copy hex, copy name.
  - Every gesture also selects the paint.
  - The gestures go by the mouse button, not `isPopupTrigger()`, because on macOS
    Ctrl-click is also the right-click signal. On a Mac trackpad, two-finger click opens the
    menu.
- **Gamut fill (added after M3).** A new wheel-fill mode that paints the hue-anchor colours
  only inside the achievable gamut. It is the default. Showing the gamut selects it,
  choosing it shows the gamut, and hiding the gamut turns it off. Another fill mode can
  still be chosen while the gamut outline is showing.
- **Not yet automated.** The file dialogs and the Save / Discard / Cancel prompt are modal,
  so the automated checks call the model and `PaletteFile` directly. Try them by hand once.

## M4 — Mixing pane

- [ ] `core.palette`: `Mix`, `Ingredient`, `RecipeResolver` (direct recipe → supply percentages), cycle check, `MissingSources` (followed through nested mixes)
- [ ] `core.mixing`: `MixingModel`, `WheelVectorModel` (default), `LinearRgbModel`, `MixResult`
- [ ] `model.MixingState`: ingredients, name, selected model; the live mix exists only here
- [ ] `MixingPanel`: model selector, Clear, `IngredientRow`s (− / slider / + / "N pt · P%" / ×), `ProportionBar`, empty drop zone
- [ ] Ingredients not in the palette: amber dashed row, ringed swatch, "Not in palette · + add"
- [ ] `ResultBlock`: swatch, name field, hex · r · θ · family, two-level explanation, "Add to palette (+N sources)", Locate on wheel
- [ ] Live-mix layer on the wheel; mix squares on the wheel; inspector Recipe box for mixes
- [ ] Enable the `ADD_TO_MIX` action. It drives the Inspector "Add to mix" button, the wheel's Ctrl-Shift-click and its right-click menu item
- [ ] Inspector "Add to mix"; drag and drop from the wheel or palette list into the mixing pane and the palette list
- [ ] Mixes saved inside the palette file; r, θ and hex recomputed on load

**Done when:** you can mix paints and existing mixes, see the live result on
the wheel, and add the mix (and any missing sources) to the palette as one
undoable step. Recipes survive a save and reload.

## M5 — Target and optimal-mix search

- [ ] `model.Target` (r, θ, L, hex, source: wheel | image)
- [ ] Pick-target mode: crosshair cursor, dashed magenta ring, one click, then the mode switches off
- [ ] Target layer on the wheel; `TargetStrip` with mix error Δ (OKLab ΔE), Max paints, Prefer palette paints, Find optimal mix, × to clear
- [ ] `core.mixing.OptimalMixSearch`: singles, pairs with parts 1–8, triples with parts 1–5, ratios reduced; costs for extra paints (λₙ) and non-palette paints (λₚ); checks a cancel flag
- [ ] Runs on a background thread; the result replaces the ingredients as one undoable command

**Done when:** Pick target, then one click, shows the target and fills the
mixing pane with the search result.

## M6 — Sessions

- [ ] `io.SessionFile`: `{version, paletteFile, mixingState, target, image{path, ops}, view}`; holds no mixes
- [ ] Open / Save session; session name and "unsaved" marker in the title bar and toolbar
- [ ] View settings saved and restored: filters, fill mode and strength, gamut/labels/clusters toggles, selection
- [ ] `io.Migrations` hook

**Done when:** saving and reloading a session gives back the same UI state.

## M7 — Image I: load, view, sample

- [ ] `image.ImageDocument` (source path + cached render)
- [ ] `ImagePanel` header (file name, pixel size, Open image…), `ImageCanvas` in a scroll pane
- [ ] `ToolRail` + `CanvasTool` interface; Pan, Zoom (click / Alt-click, 25–800%), zoom −/+ buttons
- [ ] `image.sampling.Sampler` (5×5 average in linear light) + Eyedropper + `SampleReadout` (swatch, hex, nearest supply paint and Δ)
- [ ] Value (greyscale) view, which doesn't change sampled colours
- [ ] Match sample (set as target) → image-sourced target + search
- [ ] Image path saved in the session; missing image → prompt to relink

**Done when:** you can load a photo, zoom, pan and sample it, then click
Match sample to get a mix.

## M8 — Image II: operations pipeline

- [ ] `image.pipeline`: sealed `ImageOp` (Crop, RegionBlur, RegionPixelate, GlobalBlur, GlobalPixelate), immutable `Pipeline`, `PipelineRenderer` with a cache per zoom level
- [ ] `image.filter`: `GaussianBlur`, `Pixelate`, `ValueView` (pure raster functions, unit tested)
- [ ] `image.region`: `Region` (rect | lasso polygon, in original-image coords), `RegionMask`
- [ ] Tools: Crop (Enter applies, Esc cancels), Blur region, Pixelate region, Select region (lasso)
- [ ] Operations strip: Blur σ 0–20, Pixelate 1–64 (apply to the selected region if one exists), Reset ops
- [ ] Each op is an undoable command; ops saved in the session and replayed on load
- [ ] Rendering on a background thread, can be cancelled

**Done when:** crop, blur, pixelate and lasso work, can be undone, and come
back after a session reload. The UI never freezes.

## M9 — Image III: clusters and optimisation

- [ ] `image.analysis.KMeansOklab` (k = 8) on the visible, cropped pixels inside the selected region → `ImageCluster` (via `WheelMapper`)
- [ ] Extract clusters; clusters layer on the wheel (hollow diamonds, red ring when outside the gamut); Image clusters checkbox
- [ ] Coverage line: "N / k image clusters inside the palette gamut", updates live
- [ ] `image.analysis.PaletteOptimiser` (greedy set cover, weighted by cluster size) + `OptimisePaletteDialog`

**Done when:** extracting clusters from a photo puts them on the wheel, the
coverage figure follows palette edits, and Optimise palette suggests paints.

## M10 — Polish and acceptance

- [ ] Go through the acceptance checklist in the write-up (layout, both themes)
- [ ] Responsiveness: no UI freeze over 100 ms during search, fill rendering or image ops
- [ ] Keyboard shortcuts for menu actions; tooltips
- [ ] Confirmation when removing a paint that a palette mix uses

**Done when:** the acceptance checklist passes.

---

## Decisions

| Date       | Decision |
|------------|----------|
| 2026-12-10 | Mock-up and write-up are guidance, not specification. |
| 2026-12-10 | Supply = existing `palette.json` (`name, r, theta, L`); paint id = name; hex is always computed. |
| 2026-12-10 | Reuse the colorwheel code; move it to `colorstudio.colorwheel`. |
| 2026-12-10 | Kubelka–Munk dropped. Models: wheel-vector (default) and linear-RGB. Distances in OKLab ΔE. |
| 2026-12-10 | Mixes live only in the custom palette. The live mix is mixing-zone state. Sessions hold no mixes. |
| 2026-12-10 | Java 17 (first set to 21, then rolled back). Use language features up to 17 only: records, sealed types, `instanceof` patterns; no pattern-matching `switch` or record patterns. |
| 2026-12-10 | Wheel-vector model: a mix's lightness L is the parts-weighted average of its ingredients' L. |
| 2026-12-10 | Layout: the Inspector sits under the colour space (column 1, a wide strip about 150 px tall). The custom palette takes all of column 3. The app opens maximized. |

## Open questions

- None at the moment.

## Package layout

```
colorstudio
├── colorwheel   wheel maths + existing PNG export (WheelGeometry, WheelColorModel, WheelMapper, HueFamily, layers, palette = supply)
├── core         domain + maths, no Swing: color, palette, mixing, gamut
├── model        StudioModel, MixingState, Target, Selection, ViewSettings; event; command
├── io           Jackson DTOs: PaletteFile, SessionFile, Migrations
├── image        no model/ui imports: ImageDocument, pipeline, region, filter, sampling, analysis
└── ui           StudioFrame, actions, theme, common, wheel(+layers), image(+tools), mixing, inspector, palette
```

Dependency rules: `colorwheel ← core ← model ← ui`; `io → core`; `image → colorwheel, core.color` only.
Other packages use `image` only through `ImageDocument` and its value types. Panels never
talk to each other: they listen to `StudioModel` and change it only through commands.
