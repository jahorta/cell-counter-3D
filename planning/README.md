# Cell Counter 3D planning

Discussion draft. This describes proposed behavior, not features available in the current build.

## Goals

- Use one control panel to annotate several open ImageJ images or Z-stacks without ending the session when switching files.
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

## First walkthrough

1. Open stacks A and B in ImageJ with one control panel. In A, mark a nucleus on slice 3, classify it as GFP positive and enter 7 puncta.
2. Switch to B. At the same coordinates and slice, mark a nucleus with 0 puncta. Add a second plain marker and leave its count blank.
3. Return to A. Change 7 to 9. Verify that the existing label updates, the classification remains and B is unchanged.

| Image | Nuclei marked | Nuclei scored | Total recorded puncta |
| --- | ---: | ---: | ---: |
| A | 1 | 1 | 9 |
| B | 2 | 1 | 0 |

Zero means the observer counted and found none. A blank means unscored. Exclude blanks from the denominator when calculating mean puncta per scored nucleus.

## Questions for discussion

1. Are images independent samples, aligned views of the same specimen that should share markers, or both?
2. Is it faster to type a known count, increment it while inspecting a nucleus, or use both methods?
3. Should all images share one set of field definitions, or should each image be configurable?
4. Should users save a whole session, annotations alongside each image, or both? What should happen when an image with unsaved edits closes?
