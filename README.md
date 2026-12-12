# Cell Counter 3D

A Fiji plugin for manual annotation of image stacks. This development build
connects a shared Swing panel to independent annotation sessions and live
ImageJ overlays. Use test data while the file workflow is in development.

## Build and install

Use JDK 21 and Maven 3.9 or later.

```sh
mvn clean verify
```

Copy `target/Cell_Counter_3D.jar` into Fiji's `plugins/` directory, restart
Fiji using Java 21 and choose **Plugins → Cell Counter 3D**. Fiji supplies
the ImageJ API. JUnit is used only in tests.

## First counting pass

1. Open a test stack, activate its window and press **Initialize** in the panel.
   The first image starts empty. Initialize another image to copy the last
   active session's category definitions. Counts, markers and history stay separate.
2. Click **+ Category**. Try a plain Nucleus tag, integer Puncta and ordinal
   Intensity. Supply ordinal labels in order, separated by commas.
3. Select a row and click the image with the **Cell Counter 3D Tool**.
   Plain tags place immediately. For integers and ordinals, type a value beside
   the marker and press Enter or click again to confirm the original location.
   Escape cancels pending input. Alt-click removes a marker in Add / Remove.
4. Switch to **Edit**. Click a marker or use Previous and Next to review markers
   in creation order. Choose a category and Assigned or Unassigned to restrict
   navigation. The filter leaves the drawing unchanged.
5. Use **Save** for the selected image. This writes a UTF-8 `.cc3dini` file
   including every live marker, even when filtered. **Loading and automatic
   recovery are not yet available.** Save before closing the source image.
   A closed image with unsaved edits remains listed so its annotations can
   still be saved. Closing the panel prompts for unsaved sessions.

## Controls

Keep the counting tool selected for mouse and keyboard annotation. Switch
to other ImageJ tools for normal image interaction. Reselect the counting
tool or click a category to resume.

| Action | Control |
| --- | --- |
| Change category | Click row or use Up / Down |
| Rename or recolor | Double-click category name |
| Change ring order or visibility | Drag row or click its eye |
| Select and center in Edit | Click marker |
| Apply active category in Edit | Alt-click marker |
| Move on the same Z plane in Edit | Shift-drag and release |
| Previous / next in Edit | Left / Right |
| Toggle plain tag and stay | Space |
| Assign and advance | Enter, after typing a number for integer or ordinal |
| Adjust count or ordinal | + / − or Alt-wheel |
| Clear current assignment | Backspace outside numeric entry or Clear tag |
| Undo / redo marker changes | Panel buttons or Ctrl/Cmd+Z and Ctrl/Cmd+Shift+Z |

The selected row sets the active category. In Edit the indicator beside each
name shows the selected marker's assignment. The rightmost number counts
all markers assigned to that category. Category configuration changes are
outside the current undo history.

The Z radius defaults to two slices on each side. **All slices** adds hollow
centers outside this range. Brackets indicate selection. **Compact** hides
filter and display settings. Hide markers affects the plugin layer only.

Close the counting panel before saving or flattening the original image.
ImageJ can serialize overlay ROIs into image files and cannot reconstruct
the dynamic marker layer from a saved rectangle.

## Model conventions

Each image owns a [MarkerStore](src/main/java/cc3d/model/MarkerStore.java).
X and Y are zero-based pixel positions. Z is the one-based ImageJ slice,
independent of the channel and frame. Session IDs start at 1 and survive
deletion and restoration. Enumerate live markers in creation order for
contiguous file numbering. An assigned zero is a value, distinct from absence.

See the [design notes](planning/README.md) for the intended workflows and
implementation order.
