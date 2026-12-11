# Cell Counter 3D planning

Discussion draft. This describes proposed behavior, not features available in the current build.

## Confirmed direction

- Use one control panel to annotate several open ImageJ images or Z-stacks without ending the session when switching files.
- Treat each image as independent. Users assemble corresponding images in ImageJ before annotation. The plugin does not register or link separate images, synchronize their views or propagate markers between them. Editing or deleting a marker in one image leaves every other image unchanged.
- Keep multidimensional markers. Allow plain marks, integer counts and ordinal ratings on the same object.
- Mark a nucleus once and store its puncta count on that marker. Recording seven puncta should require only one marker.

## Workspace decisions

1. **Manual initialization.** Activate an ImageJ window and press **Initialize** to include that image. Opening a file alone does not enable annotation.
2. **Bidirectional selection.** Focusing a participating image selects it in the shared panel. Selecting it in the panel brings its ImageJ window to the front.
3. **Independent category copies.** On initialization, copy the categories from the most recently focused initialized image. The new image starts with no markers. Subsequent category edits affect only the image being edited.
4. **Global selection with a local fallback.** Keep the active tool and category when switching images. If the destination lacks that category, use the last category used on that image. This fallback becomes the active category globally.
5. **Original image.** Annotate without duplicating the image or changing its pixels. Try ImageJ overlays first. Keep direct drawing on the image canvas as a fallback.

### Switching example

Initialize A with Neuron. Initialize B from A and add Microglia to B alone. Use Neuron on A, switch to B and select Microglia. Returning to A changes the selection to Neuron because A lacks Microglia. Switching back to B keeps Neuron selected.

### Proposed rendering test

Keep marker data independent of drawing code. Test overlays with dense markers, zoom, pan, Z navigation and existing user overlays. Check that circles stay aligned, edits redraw promptly and removing plugin annotations preserves other overlays. If overlays prove cumbersome, repeat these checks with canvas drawing.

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

Support direct integer entry, keyboard increments and decrements, and scroll-wheel counting.

## Interaction modes

| Mode | Actions |
| --- | --- |
| Add / Remove | Place markers with exactly one active category or deliberately remove markers. |
| Edit | Select an existing marker, step forward or backward and change its categories and values. Disable marker creation and deletion for both mouse and keyboard input. |

In Edit mode, clicking empty space must never place a marker. Removing even the final tag must preserve the marker. Test a complete review pass and verify that the set of marker IDs stays unchanged.

### Edit mode decisions

- Click a marker to select it directly. Next and Previous step through markers in creation order.
- On selection, go to the marker's Z slice, center and highlight it, and preserve the user's zoom and displayed fluorescence channel.
- Filter by whether a chosen category is assigned or absent. For plain categories, test membership. For integer and ordinal categories, test whether a value exists. Zero counts as assigned.
- Leave interpretation to the user. An absent tag carries no implied result or review status.
- Keep the selection on the current marker during ordinary edits. Support keyboard navigation and editing. For integer categories, typing a number and pressing Enter explicitly saves the value and advances to the next matching marker.
- Shift + drag repositions a marker while preserving its ID, creation order and assignments.

### Proposed keyboard shortcuts

Use Left and Right for Previous and Next, Space to toggle a plain tag, and + and − to adjust an integer. Reserve ordinary wheel movement for ImageJ and test a modifier for count adjustment. The number followed by Enter shortcut is confirmed.

### Implementation proposals

Replace the ten fixed slots in [CellCounter3DMarker](../src/main/java/cc3d/CellCounter3DMarker.java) with assignments keyed by stable category IDs. Keep marker identity and X/Y/Z coordinates separate from assignments so that reclassification preserves location and category renaming preserves observations.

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
- Draw unassigned categories in black. Use the category color for every assigned value, including integer zero. A future option could use gradients for integer and ordinal values.
- Changing Z affects the center fill. Keep the category rings consistent across visible slices. Other rendering strategies can be considered later.

### Display check

With Nucleus, GFP+ and RFP+ visible in that order, a marker has a 5 px center and two rings, 17 px across. Hide GFP+ and RFP+ moves inward, giving an 11 px marker. Restore GFP+ and move it to the top of the list. GFP+ now occupies the center on every marker. Verify that the tooltip still shows the original assignments.

### Inspection and visibility

- Leave text labels off by default. Right-click a marker for a tooltip with its ID, original Z slice, category names, integer values and ordinal levels.
- Let users hide filtered-out markers, dim them or leave them visible while restricting navigation to matches.
- Hold a shortcut to hide all plugin annotations temporarily. Release it to restore the current view, respecting filters and Z visibility. Preserve other ImageJ overlays.

## Proposed walkthrough

1. Initialize A and place three markers using Nucleus. Switch to Edit and assign Puncta values of 7 and 0 to the first two. Leave the third without Puncta.
2. Filter for markers with Puncta. Next visits the first two in creation order. The opposite filter includes only the third.
3. Clear the filter. Click the first marker, add GFP+ and confirm that selection stays on it. Select Puncta, type 12 and press Enter. Verify that the first marker retains GFP+ and the second becomes selected with its original value of 0.
4. Shift + drag the second marker. Check that its count, identity and place in the sequence remain unchanged.
5. Initialize B from A and place a marker at the same coordinates. Verify that B inherited the category definitions and has only its own marker. Return to A and confirm all three markers are intact.

## Open design questions

### 1. Multi-image workspace

- What categories should the first initialized image receive?
- What if there is no valid previous category?
- Should the first click on an inactive image also place a marker?
### 2. Saving and reopening annotations

- Should users save each image independently, save a whole workspace or have both options?
- Should the plugin look for annotations beside an image when the user initializes it?
- How should unsaved work be handled on close or after an interruption?
- Should category definitions, colors and order be reusable across sessions without loading any markers?

### 3. Editing and counting controls

- If an ordinary edit makes the current marker fail the filter, how should it appear until the user moves on?
- What should happen at the end of a sequence?
- How should users define and revise ordinal levels?
- Which keyboard and wheel bindings work alongside ImageJ zoom and stack navigation?
