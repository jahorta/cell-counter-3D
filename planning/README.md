# Cell Counter 3D planning

Discussion draft. This describes proposed behavior, not features available in the current build.

## Confirmed direction

- Use one control panel to annotate several open ImageJ images or Z-stacks without ending the session when switching files.
- Treat each image as independent. Users assemble corresponding images in ImageJ before annotation. The plugin does not register or link separate images, synchronize their views or propagate markers between them. Editing or deleting a marker in one image leaves every other image unchanged.
- Keep multidimensional markers. Allow plain marks, categorical labels and numerical observations on the same object.
- Mark a nucleus once and display its puncta count beside it. Recording seven puncta should require only one marker.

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

The panel lists participating images and highlights the current image. By default, activating an image selects it in the panel. A click belongs to the image that received it, even if two files share a title. Keep markers, selection, totals and unsaved changes separate for each image.

In plain mode, click once to place a marker. In count mode, click a nucleus, type the count and press Enter. Escape cancels placement. Select an existing marker to correct its value. Keep any pending edit tied to its original image and marker when focus changes.

Draw the selected field's value beside the marker on its Z slice. Draw labels as overlays so the source pixels stay unchanged.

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

- Which ImageJ windows participate? Should the user opt in each image, choose a batch or include every open image automatically?
- When switching from A to B, should the panel follow focus or require explicit selection? Should the first click on B also place a marker?
- Should the active tool and category carry over or be remembered separately per image?
- Should users save annotations per image, save a workspace or have both options? How should closing an image with unsaved edits work?

### 2. Multidimensional markers

- Should a user define one set of fields for a study, different sets for different objects such as nuclei and vessels, or custom fields per marker?
- Can independent images reuse a field template? What happens to existing annotations when a field changes?
- Which values should appear on the image when a marker has several fields?

### 3. Counting tools

- When scoring puncta, does the observer know the count before placing the marker, tally while examining the nucleus, or use both workflows?
- Should a tool apply several preset values in one click? Which values should prompt for input each time?
- How should a user correct a count or undo a misplaced marker while staying focused on the image?
