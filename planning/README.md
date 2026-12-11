# Cell Counter 3D planning

Discussion draft. This describes proposed behavior, not features available in the current build.

## Confirmed direction

- Use one control panel to annotate several open ImageJ images or Z-stacks without ending the session when switching files.
- Treat each image as independent. Users assemble corresponding images in ImageJ before annotation. The plugin does not register or link separate images, synchronize their views or propagate markers between them. Editing or deleting a marker in one image leaves every other image unchanged.
- Keep multidimensional markers. Allow plain marks, categorical labels and numerical observations on the same object.
- Mark a nucleus once and display its puncta count beside it. Recording seven puncta should require only one marker.

## Workspace decisions

1. **Manual initialization.** Activate an ImageJ window and press **Initialize** to include that image. Opening a file alone does not enable annotation.
2. **Bidirectional selection.** Focusing a participating image selects it in the shared panel. Selecting it in the panel brings its ImageJ window to the front.
3. **Independent category copies.** On initialization, copy the categories from the most recently focused initialized image. The new image starts with no markers. Subsequent category edits affect only the image being edited.
4. **Global selection with a local fallback.** Keep the active tool and category when switching images. If the destination lacks that category, use the last category used on that image.
5. **Original image.** Annotate without duplicating the image or changing its pixels. Try ImageJ overlays first. Keep direct drawing on the image canvas as a fallback.

### Switching example

Initialize A with Neuron and Astrocyte. After working on A, initialize B. It inherits both categories. Add Microglia to B alone. Select Astrocyte on A and switch to B. Astrocyte stays active. Now select Microglia on B and return to A. A falls back to Astrocyte. Whether returning to B restores Microglia remains open.

### Proposed rendering test

Keep marker data independent of drawing code. Test overlays with dense labels, zoom, pan, Z navigation and existing user overlays. Check that labels stay aligned, edits redraw promptly and removing plugin annotations preserves other overlays. If overlays prove cumbersome, repeat these checks with canvas drawing.

## Proposed marker model

A marker belongs to an image and has an ID, an X/Y position, a Z slice and optional named fields. A plain marker starts with no field values. Adding a count or changing a classification keeps the same marker ID.

Replace the fixed ten integer slots in [CellCounter3DMarker](../src/main/java/cc3d/CellCounter3DMarker.java) with configurable fields. Each field has a stable ID, a display name and a value type. Renaming or reordering fields should preserve existing observations.

| Example field | Value type | Example value |
| --- | --- | --- |
| Cell class | Category | Neuron |
| GFP status | Category | Positive |
| Puncta | Nonnegative integer | 7 |

Start with categories and counts. A second count field could track another puncta channel independently. Decide later whether decimal measurements and units are needed.

## Proposed interaction

A click belongs to the image that received it, even if two files share a title. Keep markers, selection, totals and unsaved changes separate for each image.

In plain mode, click once to place a marker. In count mode, click a nucleus, type the count and press Enter. Escape cancels placement. Select an existing marker to correct its value. Keep any pending edit tied to its original image and marker when focus changes.

Draw the selected field's value beside the marker on its Z slice.

## Proposed walkthrough

1. Open stacks A and B in ImageJ with one control panel. In A, mark a nucleus on slice 3, classify it as GFP positive and enter 7 puncta.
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
- Does a fallback change the global selection or only the current image? What if there is no valid previous category?
- Should the first click on an inactive image also place a marker?
- Should users save annotations per image, save a workspace or have both options? How should closing an image with unsaved edits work?

### 2. Multidimensional markers

- Should a user define one set of fields for a study, different sets for different objects such as nuclei and vessels, or custom fields per marker?
- Should category copies also include field definitions? What happens to existing annotations when a field changes?
- Which values should appear on the image when a marker has several fields?

### 3. Counting tools

- When scoring puncta, does the observer know the count before placing the marker, tally while examining the nucleus, or use both workflows?
- Should a tool apply several preset values in one click? Which values should prompt for input each time?
- How should a user correct a count or undo a misplaced marker while staying focused on the image?
