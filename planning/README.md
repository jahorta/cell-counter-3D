# Cell Counter 3D planning

Discussion draft. This describes proposed behavior, not features available in the current build.

## Confirmed direction

- Use one control panel to annotate several open ImageJ images or Z-stacks without ending the session when switching files.
- Treat each image as independent. Users assemble corresponding images in ImageJ before annotation. The plugin does not register or link separate images, synchronize their views or propagate markers between them. Editing or deleting a marker in one image leaves every other image unchanged.
- Keep multidimensional markers. Allow plain marks, integer counts and ordinal ratings on the same object.
- Mark a nucleus once and display its puncta count beside it. Recording seven puncta should require only one marker.

## Workspace decisions

1. **Manual initialization.** Activate an ImageJ window and press **Initialize** to include that image. Opening a file alone does not enable annotation.
2. **Bidirectional selection.** Focusing a participating image selects it in the shared panel. Selecting it in the panel brings its ImageJ window to the front.
3. **Independent category copies.** On initialization, copy the categories from the most recently focused initialized image. The new image starts with no markers. Subsequent category edits affect only the image being edited.
4. **Global selection with a local fallback.** Keep the active tool and category when switching images. If the destination lacks that category, use the last category used on that image. This fallback becomes the active category globally.
5. **Original image.** Annotate without duplicating the image or changing its pixels. Try ImageJ overlays first. Keep direct drawing on the image canvas as a fallback.

### Switching example

Initialize A with Neuron. Initialize B from A and add Microglia to B alone. Use Neuron on A, switch to B and select Microglia. Returning to A changes the selection to Neuron because A lacks Microglia. Switching back to B keeps Neuron selected.

### Proposed rendering test

Keep marker data independent of drawing code. Test overlays with dense labels, zoom, pan, Z navigation and existing user overlays. Check that labels stay aligned, edits redraw promptly and removing plugin annotations preserves other overlays. If overlays prove cumbersome, repeat these checks with canvas drawing.

## Marker and category decisions

A marker represents one item at a location in an image. Categories form a flat set of optional tags. A marker can carry any combination of them. No category requires a parent or rules out another category.

| Category type | What the user records | Examples |
| --- | --- | --- |
| Plain | Membership in a category | Nucleus, GFP+ and RFP+ can all apply together |
| Integer | One whole number for that category | Puncta = 7 |
| Ordinal | One level from an ordered list | Intensity = Low, Medium or High |

Users can introduce a category at any time. Existing markers remain unchanged until the user assigns it. Users can add, change or remove individual assignments without losing other observations. An omitted category may be irrelevant to that item. An explicit puncta count of zero is distinct from an absent count.

### Incremental annotation

1. Place a marker on each nucleus. Users can start directly with the Puncta category and record the count during placement.
2. Switch to editing and step through the existing markers. Add GFP+ where observed.
3. Review the same markers for RFP+. A double-positive nucleus keeps both tags and its original puncta count.
4. Correct a count or remove a tag without changing the number of markers. Leave unrelated objects, such as vessels, without a puncta assignment.

Support direct integer entry, keyboard increments and decrements, and scroll-wheel counting. Exact bindings remain open.

## Proposed interaction modes

| Mode | Actions |
| --- | --- |
| Add / Remove | Place markers with the active category or deliberately remove markers. |
| Edit | Select an existing marker, step forward or backward and change its categories and values. Disable marker creation and deletion for both mouse and keyboard input. |

In Edit mode, clicking empty space must never place a marker. Removing even the final tag must preserve the marker. Test a complete review pass and verify that the set of marker IDs stays unchanged.

### Implementation proposals

Replace the ten fixed slots in [CellCounter3DMarker](../src/main/java/cc3d/CellCounter3DMarker.java) with assignments keyed by stable category IDs. Keep marker identity and X/Y/Z coordinates separate from assignments so that reclassification preserves location and category renaming preserves observations.

Keep pending edits tied to their original image and marker even when focus changes or two images share a title. Display the active category's value beside the marker on its Z slice.

## Proposed walkthrough

1. Open and initialize stacks A and B using one panel. In A, mark a nucleus on slice 3, classify it as GFP positive and enter 7 puncta.
2. Switch to B. At the same coordinates and slice, mark a nucleus with 0 puncta. Add a second plain marker and leave its count blank.
3. Return to A. Change 7 to 9. Verify that the existing label updates, the classification remains and B is unchanged.

| Image | Nuclei marked | Nuclei scored | Total recorded puncta |
| --- | ---: | ---: | ---: |
| A | 1 | 1 | 9 |
| B | 2 | 1 | 0 |

Zero means the observer counted and found none. A blank means unscored. Exclude blanks from the denominator when calculating mean puncta per scored nucleus.

## Open design questions

### 1. Multi-image workspace

- What categories should the first initialized image receive?
- What if there is no valid previous category?
- Should the first click on an inactive image also place a marker?
- Should users save annotations per image, save a workspace or have both options? How should closing an image with unsaved edits work?

### 2. Categories and review

- Should absence of GFP+ be sufficient, or should users be able to record that they reviewed a marker and found no fluorescence?
- When placing a Puncta marker, should users be able to apply Nucleus in the same click?
- Which category labels or values should appear when several apply?
- How should users define and revise ordinal levels?

### 3. Editing and counting controls

- Should review include every marker or allow filtering by category? What order should Next and Previous follow?
- Should navigation change the Z slice and center the selected marker? Should assigning a tag advance automatically?
- How should keyboard and wheel counting coexist with ImageJ zoom and stack navigation?
