# Cell Counter 3D planning

This design record includes the implemented workflows, examples and proposed checks. See the [user guide](../README.md) for current controls and the [validation record](validation.md) for measurements and release checks.

## Confirmed direction

- Use one control panel to annotate several open ImageJ images or Z-stacks without ending the session when switching files.
- Treat each image as independent. Users assemble corresponding images in ImageJ before annotation. The plugin does not register or link separate images, synchronize their views or propagate markers between them. Editing or deleting a marker in one image leaves every other image unchanged.
- Keep multidimensional markers. Allow plain marks, integer counts, ordinal ratings and categorical choices on the same object.
- Mark a nucleus once and store its puncta count on that marker. Recording seven puncta should require only one marker.

## Workspace decisions

1. **Manual initialization.** Activate an ImageJ window and press **Initialize** to include that image. Opening a file alone does not enable annotation.
2. **Bidirectional selection.** Focusing a participating image selects it in the shared panel. Selecting it in the panel brings its ImageJ window to the front.
3. **Independent category copies.** The first initialized image starts with an empty category list. For subsequent images, copy the categories from the most recently focused initialized image. The new image starts with no markers. Subsequent category edits affect only the image being edited.
4. **Global selection with a local fallback.** Keep the active tool and category when switching images. If the destination lacks that category, use the last category used on that image. This fallback becomes the active category globally.
5. **Original image.** Annotate without duplicating the image or changing its pixels. Try ImageJ overlays first. Keep direct drawing on the image canvas as a fallback.

### Switching example

Initialize A and add Neuron. Initialize B from A and add Microglia to B alone. Use Neuron on A, switch to B and select Microglia. Returning to A changes the selection to Neuron because A lacks Microglia. Switching back to B keeps Neuron selected.

### Proposed rendering test

Keep marker data independent of drawing code. Test overlays with dense markers, zoom, pan, Z navigation and existing user overlays. Check that circles stay aligned, edits redraw promptly and removing plugin annotations preserves other overlays. If overlays prove cumbersome, repeat these checks with canvas drawing.

## Marker and category decisions

A marker represents one item at a location in an image. Categories form a flat set of optional tags. A marker can carry any combination of them. No category requires a parent or rules out another category.

| Category type | What the user records | Examples |
| --- | --- | --- |
| Plain | Membership in a category | Nucleus, GFP+ and RFP+ can all apply together |
| Integer | One whole number for that category | Puncta = 7 |
| Ordinal | One level from an ordered list | Intensity = Low, Medium or High |
| Categorical | One choice from a set of mutually exclusive labels | Stage = Pachytene, Diplotene or Diakinesis |

Users can introduce a category at any time. Existing markers remain unchanged until the user assigns it. Users can add, change or remove individual assignments without losing other observations. An omitted category may be irrelevant to that item. An explicit puncta count of zero is distinct from an absent count.

### Incremental annotation

1. Place a marker on each nucleus. Users can start directly with the Puncta category and record the count during placement.
2. Switch to editing and step through the existing markers. Add GFP+ where observed.
3. Review the same markers for RFP+. A double-positive nucleus keeps both tags and its original puncta count.
4. Correct a count or remove a tag without changing the number of markers. Leave unrelated objects, such as vessels, without a puncta assignment.

Support direct integer entry, keyboard increments and decrements, and scroll-wheel counting.

## Control panel

Use one narrow, resizable floating window. Preserve space for the image by stacking the controls vertically.

1. Menus for files, categories, export and preferences.
2. **Initialize** and **Save** above the image selector. Initialize acts on ImageJ's active image even when the selector is empty or shows another image. The user never needs to select a new image in the plugin before initializing it.
3. Selector for initialized images, then the Add / Remove and Edit mode controls.
4. Category list with an add button and total marker count. Each row has an eye toggle, color, type icon, name, live assignment count, properties button and context menu. Click the row to select a category and drag to reorder.
5. Individually collapsible navigation, filtering and display sections, then a short status line.

Support configurable always-on-top and compact counting modes. Remember window size, position and collapsed sections across sessions. Let users remap all shortcuts and save their bindings in ImageJ preferences.

### Numerical placement

Click the image once to anchor the marker. Show typed digits temporarily beside it. Enter or a second click confirms the value at the original location. The confirming click must not create another marker. Keep the input tied to its original image.

### Edit workflow

Keep the same category rows in both modes. Selecting a category chooses what to edit. Selecting a marker chooses which object receives the edit. Neither selection alone changes data. Keep the active category selected across markers.

Show the selected marker's assignment beside the category name and keep image-wide counts right-aligned. A read-only check mark indicates plain membership, a number or level shows an assigned value, and a dash means unassigned. Use a row highlight for the active category. Avoid a separate enable checkbox.

- **Plain:** Space toggles the active tag and stays on the marker. Enter assigns the tag and advances. If already assigned, Enter keeps the tag and advances. Right skips without changing assignments.
- **Integer:** Type directly to assign or replace a value. Enter saves and advances in Edit mode. Zero is a valid assignment.
- **Ordinal:** Show the numbered levels while the category is active. Type a level number or cycle with + and −. Enter confirms and advances.
- **Categorical** uses a persistent choice for repeated placement. In Edit, show the current assignment and let the user apply the selected choice or type its number. Each choice has its own color and count.
- **Clear:** A dedicated command removes only the active assignment. The marker and other assignments survive.

Proposed layout for the ordinal reference directly below the active row. Highlight the pending choice and keep the reference visible in compact mode. The example level names are user-defined.

```text
Intensity                 High    110
1 Absent   2 Low   3 Medium   [4 High]
```

Test a full review pass with the pointer over the image. Verify that the user can classify consecutive markers without returning to the panel, that typing in text fields leaves markers alone and that changing focus never applies a value to another image.

## Interaction modes

| Mode | Actions |
| --- | --- |
| Add / Remove | Place markers with exactly one active category or deliberately remove markers. |
| Edit | Select an existing marker, step forward or backward and change its categories and values. Disable marker creation and deletion for both mouse and keyboard input. |

In Edit mode, clicking empty space must never place a marker. Removing even the final tag must preserve the marker. Test a complete review pass and verify that the set of marker IDs stays unchanged.

### Edit mode decisions

- Click a marker to select it without changing any assignment. Modifier-click applies the active category to the clicked marker. Next and Previous step through markers in creation order.
- On selection, go to the marker's Z slice, center and highlight it, and preserve the user's zoom and displayed fluorescence channel.
- Filter by whether a chosen category is assigned or absent. For plain categories, test membership. For integer and ordinal categories, test whether a value exists. Zero counts as assigned.
- Leave interpretation to the user. An absent tag carries no implied result or review status.
- Keep the selection on the current marker during ordinary edits. Support keyboard navigation and editing. For integer categories, typing a number and pressing Enter explicitly saves the value and advances to the next matching marker.
- In Edit, Shift shows a pointing hand over a movable marker. Shift-drag previews the marker and brackets with a move cursor, preserving the grab offset. Release to commit one undoable move on the same Z plane. A right-button press, Escape or release outside the image cancels the move. Preserve marker ID, creation order and assignments.
- At the final matching marker, commit any confirmed edit and stay on that marker. Show a subtle end-of-list message in the status line. Never wrap to the first marker.

### Undo and redo

Each initialized image has its own undo and redo history. Cover marker creation, deletion and movement, tag assignment and removal, integer and ordinal edits, and category configuration changes. Restore affected assignments and counts when undoing a category change.

Check independence by editing A, editing B and undoing in B. Switch to A and undo its edit. Return to B and verify that redo still restores only B's edit.

### Proposed keyboard shortcuts

Use Left and Right for Previous and Next, Space to toggle a plain tag, and + and − to adjust an integer. Reserve ordinary wheel movement for ImageJ and test a modifier for count adjustment. The number followed by Enter shortcut is confirmed.

### Implementation proposals

[MarkerStore](../src/main/java/cc3d/model/MarkerStore.java) tracks assignments by stable category ID. Keep marker identity and X/Y/Z coordinates separate from assignments so that reclassification preserves location and category renaming preserves observations.

Keep pending edits tied to their original image and marker even when focus changes or two images share a title.

## Marker visualization

### Global display settings

Use one set of rendering settings across images for the first version. Dimensions stay fixed in screen pixels as zoom changes.

| Setting | Default |
| --- | --- |
| Center diameter | 5 px |
| Ring thickness | 1 px |
| Transparent gap between circles | 2 px |
| Thick-slice radius | 2 slices above and below |

Highlight the selected marker with four corner brackets outside the circles. Let users change the bracket color globally for contrast on fluorescence, DIC and color brightfield images.

### Thick slices

A marker has one stored Z position. To help prevent recounting objects that span several slices, show it with a filled center on its own slice and within a configurable number of slices above and below it. Include both boundaries. Showing the same marker on multiple slices never increases the count.

| Current slice relative to the marker | Default | Show on all slices checked |
| --- | --- | --- |
| Within the thick slice, including the placement slice | Filled center | Filled center |
| Outside the thick slice | Hidden | Hollow center |

For example, with a radius of 2 and a marker on slice 10, slices 8 through 12 show a filled center. On slices 7 and 13 the marker is hidden unless **Show on all slices** is checked. This is the default radius.

### Category rings

- Users can reorder categories in the panel. Read the visible categories in panel order from the center out. The first occupies the center and each additional category contributes one ring. Keep these positions consistent across markers, including when a marker lacks an assignment.
- Use a small button on each category row. An open eye means visible and a crossed-out eye means hidden. Hiding a category closes the gap between the remaining rings. Restoring it returns it to its place in the order. Visibility and reordering leave stored assignments and counts unchanged.
- Draw unassigned categories in black. Use editable choice colors for categorical assignments. Integer and ordinal categories use a single color by default. Optional two-color gradients use fixed display limits for integers and equally spaced steps in level order for ordinals. Clamp only the displayed color and preserve every recorded value, including zero.
- Changing Z affects the center fill. Keep the category rings consistent across visible slices. Other rendering strategies can be considered later.

### Display check

With Nucleus, GFP+ and RFP+ visible in that order, a marker has a 5 px center and two rings, 17 px across. Hide GFP+ and RFP+ moves inward, giving an 11 px marker. Restore GFP+ and move it to the top of the list. GFP+ now occupies the center on every marker. Verify that the tooltip still shows the original assignments.

### Inspection and visibility

- Leave text labels off by default. Right-click a marker in either mode to inspect its ID, original Z slice and assigned categories, including hidden ones. Show each assignment with the marker color and its exact integer, level, choice or plain membership. Preserve the selection and let Escape or an outside click dismiss the tooltip.
- Let users hide filtered-out markers, dim them or leave them visible while restricting navigation to matches.
- Hold a shortcut to hide all plugin annotations temporarily. Release it to restore the current view, respecting filters and Z visibility. Preserve other ImageJ overlays.

## Proposed walkthrough

1. Initialize A, load a template containing Nucleus, Puncta and GFP+, and place three markers using Nucleus. Switch to Edit and assign Puncta values of 7 and 0 to the first two. Leave the third without Puncta.
2. Filter for markers with Puncta. Next visits the first two in creation order. The opposite filter includes only the third.
3. Clear the filter. Click the first marker, add GFP+ and confirm that selection stays on it. Select Puncta, type 12 and press Enter. Verify that the first marker retains GFP+ and the second becomes selected with its original value of 0.
4. Shift + drag the second marker. Check that its count, identity and place in the sequence remain unchanged.
5. Initialize B from A and place a marker at the same coordinates. Verify that B inherited the category definitions and has only its own marker. Return to A and confirm all three markers are intact.

## Category templates and editing

The first image starts empty even when saved templates exist. From the empty panel, users can create categories, load a named template from ImageJ settings, import an INI template or load just the categories from an annotation file.

| Action | Result |
| --- | --- |
| Save template | Store a named category configuration in ImageJ settings for later sessions. |
| Load template | Apply a saved configuration to the current image. |
| Export / Import template | Exchange category configurations through standalone INI files. |
| Load categories only | Read definitions from a `.cc3dini` annotation file without importing markers or source image metadata. |
| Load annotations | Read categories, markers and their assignments for the image. |

Templates preserve names, types, ordinal levels, categorical choices, colors, gradients, order, visibility, named combination rules and per-category value grouping. They contain no markers. Applying a template gives the image an independent copy.

### Applying a configuration to an annotated image

- **Add categories** appends incoming definitions alongside existing categories. Offer to rename or skip a conflicting name. Keep individual categories and their assignments separate.
- **Replace categories** substitutes the incoming list. Preserve assignments for matching stable IDs with compatible types and levels. Warn about assignments that could be lost before proceeding.
- Users can add, rename, recolor, hide, show, reorder, duplicate or delete categories, edit ordinal levels and change types even when markers have assignments. The plugin does not offer operations to merge or split individual categories.

### Proposed checks

Save a named template, restart ImageJ and initialize an image. Verify the category list starts empty and the saved template is available. Load it and change a color. Check that the saved template remains unchanged. Export and reimport the configuration and verify that all definitions survive without transferring any markers.

## Saving and loading decisions

- Save one native annotation file per image. Export counts separately as CSV.
- Load only on request through **Load annotations** or by dropping an annotation file onto the plugin. Initialization does not search for or open annotation files.
- Write periodic recovery copies separately from the primary file. Only an explicit save updates the primary file. Let users choose whether to restore a recovery copy.
- When closing an image with unsaved annotations, offer **Save**, **Discard** and **Cancel**. A failed or cancelled save must leave the work available.
- Preserve the image filename and dimensions (X, Y, Z, C, T), plugin and format versions, category definitions including ordinal levels, categorical choices and colors, order and visibility, integer XYZ coordinates, marker creation order and assignments.
- Omit image pixels, spatial calibration, timestamps, selection, navigation filters and additional metadata.

Gradient-enabled categories save the endpoint RGB values in `gradientLow` and `gradientHigh`. Integer categories also save the fixed display limits in `gradientMin` and `gradientMax`.

### Legacy Cell Counter X import

Only the legacy XML preview allows several source types to map to one new destination category. Keep separate plain categories by default. A user can explicitly map a group to categorical choices, integer values inferred from names and reviewed by the user, or ordered levels. Preserve each XML marker separately, including coincident observations. Allow importing just the resulting definitions alongside existing categories. The mapping ends when the import finishes. Normal category management has no join or split command.

### Native annotation format

Use INI with the extension `.cc3dini`, for example `sample.cc3dini`. The following UTF-8 layout with compact marker rows is proposed. Version numbers and coordinates below are illustrative.

```ini
[file]
format=1
plugin=0.0.1

[image]
name=sample.tif
x=1024
y=1024
z=20
c=3
t=1

[categories]
order=nucleus,gfp,puncta,intensity

[nucleus]
name=Nucleus
type=plain
color=3366FF
visible=true

[gfp]
name=GFP+
type=plain
color=00CC55
visible=true

[puncta]
name=Puncta
type=integer
color=FFCC00
visible=true

[intensity]
name=Intensity
type=ordinal
color=DD55AA
visible=false
level1=Low
level2=Medium
level3=High

[markers]
1=120,85,4,nucleus,gfp,puncta:7,intensity:2
2=230,90,4,nucleus,puncta:0
3=310,92,5,nucleus
```

Marker keys run consecutively from 1 in creation order. Values start with X, Y and Z, followed by assigned categories only. Plain tags stand alone. Integer values, ordinal level IDs and categorical choice IDs follow a colon. A categorical definition pairs each `levelN` label with a `colorN` RGB value. Marker 2 has an explicit zero and marker 3 has no Puncta assignment. Read keys in numeric order so that 10 follows 9 even if the INI reader reorders keys.

Use stable, unique category IDs with a restricted alphabet and reserve section names used by the format. Display names can change independently. Marker rows need a small parser because INI treats them as strings. Define escaping and coordinate conventions before implementation.

### Proposed save and load checks

- Reorder and rename categories, save and reopen. Check that all marker assignments, including zero and absent values, survive unchanged.
- Validate a dropped file before replacing any annotations. Report invalid rows and duplicate marker keys without partially loading a file.
- After a simulated interruption, verify that recovery preserves the last manually saved file.

## Counting and export

### Live counts and combinations

Counting markers that satisfy a combination of categories is a primary feature. A marker contributes to only one exact combination, regardless of how many slices display it. A condition on an absent tag tests assignment only. It carries no biological interpretation.

**Counts → Combinations** shows the active image's observed groups, including single assignments and markers with no assignments. Named rules filter markers before grouping. The table includes hidden categories and ignores review filters. Integer, ordinal and categorical values can each be separated independently. Categorical rules support equality by choice. **Export** offers image counts, folder counts and annotated TIFF copies.

Show the active image's total marker count and update each category's assigned marker count as annotations change. For example, three markers with Puncta values of 7, 0 and unassigned give a Puncta count of **2**. Changing 7 to 12 leaves that count unchanged. Clearing the zero assignment reduces it to **1**.

### Export scope

- Support CSV export for the active image, a separate CSV for each initialized image, or a combined CSV with an image identifier.
- Export an annotated copy of the current slice or the entire Z-stack. Preserve the source pixels.
- Defer one-row-per-marker CSV and ImageJ Results Table integration. Scripts can read individual observations from the native `.cc3dini` file. Leave sums, averages and other statistics to downstream tools.

### Export Count Folder

Choose a folder of saved `.cc3dini` files and generate a combined count CSV directly from them. Users can finish counting, close their images and run the export later without reopening the source images. Use the saved annotations on disk and leave open image sessions unchanged.

1. Offer **Include subfolders** and preview detected count files. Let users select or deselect individual files.
2. Report malformed files by path and reason. Continue with valid files.
3. Compare the selected valid files by exact category name, including case and spaces. Treat GFP+, gfp+ and GFP + as distinct. Warn if category sets differ or if the same name has different types. Identify the affected files and categories so users can revise their selection. Category order alone does not trigger a warning.
4. Recompute warnings and CSV columns from the final selection.

### Combination controls during export

Scan the entire export selection first. If any marker has two or more assigned categories, show the combination controls in the export dialog. Keep these controls separate from live visualization and review filters.

- Generate exhaustive **exclusive** combinations from observed assignments. A marker with A, B and C contributes to A+B+C only. Its individual category counts still increment for A, B and C. Inclusive intersections are left to external scripts reading `.cc3dini` files.
- For each integer or ordinal category independently, let users group by assignment alone or separate by recorded value. For example, Nucleus with Puncta values 0 and 7 yields one group of two or two groups of one. Zero remains distinct from an absent assignment.
- Save named combinations with templates. Use assigned, unassigned and ignore conditions to select which exact groups to export. Ignoring C can select both A+B and A+B+C, which remain separate columns.
- Support integer equality, thresholds and ranges, plus ordinal equality and comparisons by level order. Missing values fail value comparisons.

### Combined CSV

Write one row per image with its identifier, total markers, individual category counts and combination counts. Determine the columns across the complete export selection before writing any rows.

- Include a combination column only if at least one marker matches somewhere in the dataset. Apply this rule to automatic and named combinations.
- Write zero when the relevant categories exist but no marker matches in that image.
- Leave the cell blank when the image lacks a required category definition. An undefined category cannot satisfy an explicit unassigned condition.
- Preserve individual category columns even if no marker uses them.

| Image | Total | GFP+ | RFP+ | GFP+ & RFP+ |
| --- | ---: | ---: | ---: | ---: |
| A.tif | 3 | 2 | 1 | 0 |
| B.tif | 2 | 2 | 1 | 1 |
| C.tif | 2 | 1 | | |

In this example B supplies the only double assignment. A defines both categories. C lacks the RFP+ definition. Exporting A and C alone removes the combination column. A marker visible on multiple slices still contributes once.

### Proposed export checks

- Export two markers with A+B and A+B+C. Expect one in each exact group and two each in the A and B category totals.
- Deselect the only file containing A+B+C and verify that its combination column disappears.
- Include a malformed file, a file missing C and a file defining B with a different type. Verify that the preview reports each issue and that the malformed file contributes no row.

## Technical target

Build a fresh Java 21 implementation for Fiji. The existing skeleton is historical context. Deliver one JAR for the ImageJ plugins directory, using the ImageJ APIs supplied by Fiji and minimizing additional dependencies. Verify installation on a Fiji instance running Java 21. Prototype directly in Swing and ImageJ.

### Workload and coordinates

Expect hundreds of markers and 5–10 categories per image in typical use. Test larger cases with thousands of markers and 15–20 categories. These are workload estimates, not limits. Use integer X, Y and Z. A marker is visible at the same XYZ location across channels and timepoints. The initial version has no time-specific annotations.

### Marker identity

Keep IDs stable within each image session, including across saves. Deleting a marker leaves a gap. Undo restores its ID. New markers receive fresh IDs.

**File numbering.** When writing a snapshot, enumerate live markers in creation order with consecutive INI keys starting at 1. Leave in-memory IDs, selection and undo history untouched. Loading the file starts a new session with fresh IDs. Scripts can use a row number within a particular file, but cannot rely on that number to match objects across revisions.

Test by deleting marker 2 from 1, 2, 3 and saving. File rows 1 and 2 represent session markers 1 and 3. Verify marker 3 remains selected if it was selected before saving, then undo the deletion and verify the original sequence 1, 2, 3.

## Hybrid data architecture

### One independent store per image

Keep the annotation model in plain Java. A Fiji adapter associates each initialized ImagePlus with a session by instance identity. Keep selection, pending input, filters and undo history in that session. The control panel can share the active category and global display preferences.

- Store individual `Marker` objects in an append-only `ArrayList<Marker>`. Each object holds a stable session ID and integer X, Y and Z coordinates. Its zero-based row is the session ID minus one. On load, append markers in numeric file order.
- Track live rows with a `BitSet`. Deleting a marker clears the live bit without shifting other rows. Undo restores the same object at the same row. Save by iterating live rows in creation order, independent of the current view or filter.
- Maintain one list of marker references per Z slice. Each live marker appears in exactly one slice list. Deleting, restoring or moving a marker between slices updates the index. Review order comes from the main list.
- Keep category definitions in a registry by stable ID. Store display order separately. Each category has a BitSet for assignment, a running assignment count and, for integer or ordinal categories, a growable int array indexed by row. Ordinal values reference stable level IDs. Resolve labels and order from the definition.
- Plain tags need only the assignment bit. Read a value only when assigned. Clearing a value clears membership. Zero remains available as data. Cache the ordered list of visible category references when display settings change.

### Operations and tradeoffs

For a thick slice, visit only the relevant Z lists, clipped to the stack bounds. Use Fiji's logical Z coordinate independently of channel and time. Cull offscreen markers before reading ring assignments, allowing for the marker radius at the current zoom. With S slices, K candidate markers, V onscreen markers and C visible categories, work scales as O(S + K + V × C). Show-all mode can visit every live marker. If dense planes or click selection prove slow, measure an XY grid for viewport and hit queries.

Given a row and category reference, reading assignment or value takes constant time. Reading every category for one marker scales with the number of categories. Category columns favor fast filtering and adding categories without rewriting existing marker records. They cost memory for unused numerical entries. Reconsider sparse storage for many rarely assigned numeric categories.

For review, intersect live rows with assignment bits or subtract assignment bits for the unassigned filter. Use nextSetBit and previousSetBit to skip irrelevant rows. Cache the active filter and update affected bits after edits. BitSet traversal can scan multiple words across long gaps.

### Consistency and performance checks

Route edits, undo and redo through the same mutation methods. Update slice membership, assignments, counters and filter results together. Keep painting read-only. Run file operations off the Swing event thread using consistent snapshots for saves. Process folder exports one file at a time and retain counts for final column selection.

Verify that saving with a filter active still writes every live marker, including hidden markers, and preserves zero values and unassigned categories after reload. Compare index results with a full scan after randomized add, move, delete, reclassify, undo and redo sequences. Benchmark evenly distributed stacks, dense single planes and show-all mode in Fiji. Measure candidate lookup, painting, click selection, allocation and memory separately. Record median and 95th percentile timings before deciding on further indexes.

## Implemented milestones

1. Set up Java 21, Maven, Fiji dependencies and plugin registration.
2. Build and unit-test the marker model, categories, Z indexing and filtering.
3. Prototype rendering in Fiji to check overlays, concentric rings, zoom behavior and Z-stack performance.
4. Integrate the Swing control panel with the tested model and renderer.
5. Support native loading, recovery, category templates and reversible category management.
6. Count exclusive combinations, save named rules and support value grouping.
7. Export active, separate and combined counts, including saved count folders.
8. Export annotated RGB copies of the current slice or Z-stack.
9. Remember preferences, remap shortcuts, refine review controls and restore pending input per image.
10. Verify indexed navigation, benchmark large stacks, check legacy coordinates and launch the packaged JAR in Fiji.

## Interaction decisions

### 1. Multi-image workspace

- Fall back to the first category when no previous category is available. An empty list requires the user to add or load a definition.
- A counting click on a participating image activates it. An unfinished draft belongs to its original session and restores its original category and mode.

### 2. Reusable category configuration decisions

- For each recorded value, review the proposed assignment when changing a populated category’s type or levels. Require explicit entries for missing mappings. Conversion to plain membership requires confirmation.
- Duplicate only the definition by default. Let the user opt in to copying assignments. Category edits share the marker undo history.

### 3. Editing and counting controls

- A marker that leaves the filter retains selection and follows the chosen Show, Dim or Hide setting.
- Alt-click applies the active category in Edit. Shift-drag moves a marker.
- Define ordinal levels in category properties and review existing assignments when changing their format.
- Alt-wheel adjusts a value. Unmodified wheel events go to ImageJ. The gear menu configures keyboard commands.
