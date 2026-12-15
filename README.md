# Cell Counter 3D

A Java 21 Fiji plugin for manual annotation of image stacks. Use a shared panel to annotate independent images, count category combinations and export counts or annotated TIFF copies. See [validation results](planning/validation.md) for package checks, legacy import and large-stack performance.

## Run or debug in Eclipse

Import the project as an existing Maven project with JDK 21. If it is already open, refresh the project. Choose **Run → Run Configurations → Java Application → FijiLauncher** and click **Run**, or select the same configuration under **Debug Configurations** for breakpoints.

The shared [Eclipse configuration](FijiLauncher.launch) supplies the Java 21 VM option Fiji needs. [FijiLauncher](src/test/java/cc3d/FijiLauncher.java) starts Fiji in the Eclipse-launched JVM with the workspace classes and opens the counting panel. Open a test image in Fiji and click **Initialize**. Close the panel and quit Fiji before relaunching to pick up changes. No plugin JAR installation is needed for this workflow.

The launcher defaults to `C:\Fiji`. For a different installation, append `-Dfiji.dir="D:\Path To\Fiji"` to the configuration's **Arguments → VM arguments**, keeping `--add-opens=java.base/java.lang=ALL-UNNAMED`.

## Build and install

Use JDK 21 and Maven 3.9 or later.

```sh
mvn clean verify
```

Copy `target/Cell_Counter_3D.jar` into Fiji's `plugins/` directory, restart Fiji using Java 21 and choose **Plugins → Cell Counter 3D**. Keep a single copy of the plugin in the installation. Fiji supplies the ImageJ API. JUnit is used only in tests.

## First counting pass

1. Open a test stack, activate its window and press **Initialize** in the panel. The image title gains a single `CC3D - ` prefix. The first image starts empty. Initialize another image to copy the last active session's category definitions. Counts, markers and history stay separate.
2. Click **+ Category** to create a plain tag with an automatic color. Type a name such as Nucleus and press Enter, or press Escape to keep the default name. Open the row gear to choose Integer, Ordinal or Categorical before placing markers. Enter ordinal levels one per line or use **+ Add choice** for categorical values.
3. Select a category row and click the initialized image with a selection tool such as Rectangle. Plain tags and the selected categorical choice place immediately. For integers and ordinals, type a value beside the marker and press Enter or click again to confirm the original location. Escape cancels pending input. Alt-click removes a marker in Add / Remove.
4. Switch to **Edit**. Click a marker or use Previous and Next to review markers in creation order. Filter by assignment or by a specific categorical choice to restrict navigation. **Other markers** can remain visible, appear dimmed or be hidden. Hidden markers cannot be clicked. Filters leave counts and exported data unchanged.
5. Use **Save** for the selected image. This writes a UTF-8 `.cc3dini` file with the original image name and every live marker, even when filtered. **Save** updates the file chosen for that image. **File → Save annotations as** chooses a new destination.

## Count combinations

Choose **Counts → Combinations** to open a live table for the active image. Each row shows one exact set of assignments. A marker with A, B and C belongs only to the A+B+C row, while each individual category count still includes it. Blank cells mean unassigned. A row with all category cells blank counts markers with no tags. The table counts each marker once across the entire stack, including hidden categories and markers outside the current review filter.

By default, values are grouped together. Under **Separate by value**, check any integer, ordinal or categorical category to see distinct rows for its values. A recorded zero is always an assignment.

Choose **New** to name a rule. All its conditions must match. For example, set A and B to **Assigned** and leave C on **Ignore** to keep both the A+B and A+B+C rows. Set C to **Unassigned** to exclude the latter. Value comparisons apply before grouping, so a threshold counts only qualifying markers even with the value checkbox off. Ranges include both endpoints. Ordinal comparisons use the defined level order. Categorical comparisons use the selected choice. Choose **All markers** to clear the selection.

Use **Categories → Templates** to save rules and value grouping for later sessions. These settings stay out of annotation and recovery files. New images inherit the active image's settings with its category definitions. Rule and grouping changes support Undo and Redo. Removing a required category removes the whole rule, as does changing the format used by a value condition. Undo restores it.

## Export counts

Choose **Export → Image counts (CSV)** for the active image, a combined table or a separate file per initialized image. Counts include all committed markers across slices and ignore display and review filters. A repeated image title gains its ImageJ ID. Category names match exactly, including spaces and case.

If any selected marker has multiple assignments, choose automatic exact combinations, optional value splits and named rules from the active image or a template. Named columns include the rule name and exact matching group. Only observed groups appear. Each category has an individual column even when unused. A zero means the definition exists but nothing matched. A blank means a required definition or value was unavailable. Ordinal comparisons require the same ordered labels across images.

**Export → Count folder (CSV)** works without open images. Choose a directory and optionally include subfolders. The preview lists saved `.cc3dini` files, reports malformed files and updates category warnings as you change the selection. The CSV includes relative file paths alongside image titles. Only saved annotations are read. If a selected file changes after preview, scan again.

## Export an annotated image

Choose **Export → Annotated TIFF** to write an RGB copy of the current slice or entire Z-stack, using the current timepoint and channel display. The copy uses the original pixel grid, visible categories, Z radius and All slices setting. It includes committed markers even when hidden temporarily or excluded by review filters. Selection brackets, input previews and unrelated overlays are omitted. The source pixels, current position and overlays are preserved.

## Resume counting

Initialize the matching image, then choose **File → Load annotations** or drop one `.cc3dini` file onto the panel. The reader validates all five image dimensions, category definitions, marker rows and assignments before asking to replace this image’s annotations and undo history. Check the image name and ID in the prompt. Loading a different image’s file with matching dimensions requires care. Use **Save annotations as** to keep the loaded file unchanged.

## Import Cell Counter X XML

1. Initialize the target image and choose **File → Import Cell Counter X XML**. The importer checks image width, height and marker coordinates, including Z. Check the filenames in the preview. XML lacks a time axis, so a marker on a given Z slice applies across frames.
2. Every source type starts as a separate plain category, including types with zero markers. To combine types, Ctrl-click or Shift-click their rows and choose **Map selected**. Enter a destination name and choose a format. Leave unrelated rows alone. Select a single row to rename its destination.
3. Review the destination and value columns. Repeat for other groups as needed. **Reset selected groups** restores the original plain definitions for the entire selected group. Combining types is exclusive to this preview. Existing categories cannot be joined or split.
4. **Import annotations** replaces the selected image’s categories, markers and undo history. The panel offers to save unsaved work first. Each XML marker becomes one marker in file order, even when coordinates coincide. **Save** writes a separate native file and leaves the XML unchanged.

| Destination format | How to map the source rows |
| --- | --- |
| Categorical | Give each source a distinct choice label. For example, group Diakinesis, Diplotene and Pachytene under Stage. Each marker can have one Stage choice at a time. Its ring keeps the source color. |
| Integer | Check the numbers suggested from source names such as “5 foci” and “6 foci”. Edit any suggestion and fill every blank. Zero is a valid assignment. |
| Ordinal | Edit the level labels and move rows into order from lowest to highest. |

A group is visible if any source was visible. Integer and ordinal groups use the first row’s color.

To reuse only the definitions, choose **Categories → Import categories from XML**. This appends new categories without importing markers or requiring matching image dimensions. Give each destination a name distinct from existing categories.

## Reuse categories

After initializing an image, use **Categories → Templates** to save or load a named template in the ImageJ preferences directory, or exchange a standalone INI file. Templates contain definitions, order, colors, gradients, choices, visibility, counting rules and value grouping. They contain no image metadata or markers. The first image still starts empty.

When adding a template, skipping an existing category name lets incoming rules use that category if its format matches. Renaming an incoming category keeps its rules attached to the new definition. Duplicate rule names receive numbered suffixes. Replacing a template also replaces counting settings. Older templates start with no rules and group by assignment.

**Categories → Load categories from annotations** reads just the definitions from a native `.cc3dini` file. Image dimensions can differ. **Add** keeps existing categories and lets you rename or skip incoming names that conflict. **Replace** keeps assignments only for matching category IDs with the same type and level definitions. Review the number of affected assignments before accepting. Both operations preserve marker positions and support Undo.

## Recovery and closing images

Every minute, the panel writes unsaved annotations to separate recovery files under `CellCounter3D/recovery` in the ImageJ preferences directory. A recovery copy contains committed edits only. Initializing an image offers available copies with the same original title and dimensions. Check the timestamp if several images have the same title. Cancel to defer or use **File → Recover annotations** later. Restored annotations need an explicit save. Saving or deliberately discarding the session retires its recovery copy.

Closing a participating image through ImageJ’s Close command offers **Save**, **Discard** and **Cancel** for unsaved annotations. Confirm or cancel pending numeric input first. If another plugin closes an image directly, the panel keeps its unsaved annotations available to save.

**Closing Cell Counter 3D also closes all initialized images.** Other images stay open, even if their titles start with `CC3D - `. The panel asks about unsaved annotations before closing any images. Cancelling at this stage keeps all images open.

Fiji then closes the initialized images one at a time and may ask to save changes to the images themselves. The plugin removes its marker overlay and any prefix it added before this prompt. Cancelling in Fiji restores the current image's counting session and stops the close sequence. Images already closed remain closed.

Avoid saving or flattening the source image directly while the counting overlay is attached. ImageJ can serialize the temporary overlay as a rectangle and cannot reconstruct the markers from it.

## Controls

These are the default keys. Choose **Gear → Keyboard shortcuts** to change them or restore defaults. Focus a field and press the desired key combination. Digits remain reserved for numerical input. ImageJ preferences retain the bindings. Mouse gestures and wheel modifiers stay fixed.

Hold **H** to hide all plugin annotations temporarily. Release H or switch windows to restore the previous display, including filters, slice settings and the persistent Hide markers checkbox. Other ImageJ overlays stay visible.

Cell Counter 3D leaves the ImageJ toolbar unchanged. On initialized images, use the built-in selection tools, lines, Arrow, Angle, Point, Multipoint, Wand or Text for counting. The same tools work in both modes. **Add / Remove** places or removes markers and **Edit** selects or moves existing markers.

Hand, Zoom, Eyedropper and custom tools on the right keep their normal functions. Annotation shortcuts and Alt-wheel counting pause while one of those tools is selected. Switch back to a selection tool to resume. Uninitialized images always keep their native controls.

| Action | Control |
| --- | --- |
| Change category | Click row or use Up / Down |
| Rename inline | Double-click category name or choose Categories → Rename |
| Set category properties | Click the row gear or choose Categories → Properties |
| Change ring order or visibility | Drag row or click its eye |
| Inspect a visible marker in either mode | Right-click the marker, then press Escape or click elsewhere to dismiss |
| Select and center in Edit | Click marker |
| Apply active category in Edit | Alt-click marker |
| Move on the same Z plane in Edit | Hold Shift over a marker and drag with the left button. Release to commit. |
| Cancel a move | Press the right mouse button while dragging, press Escape or release outside the image |
| Previous / next in Edit | Left / Right |
| Toggle plain tag and stay | Space |
| Assign and advance | Enter, after typing a number for integer or ordinal |
| Adjust count or ordinal | + / − or Alt-wheel |
| Clear current assignment in Edit | Backspace outside numeric entry or Clear tag |
| Undo / redo marker and category changes | Panel buttons or Ctrl/Cmd+Z and Ctrl/Cmd+Shift+Z |

The selected row sets the active category. Beside the color swatch, a dot indicates a plain tag, a number sign indicates an integer, rising bars indicate an ordinal and a diamond indicates a categorical choice. The rightmost number counts all markers assigned to that category.

Right-click a category row or open **Categories** to rename, duplicate, delete or edit its properties. Duplication creates an independent definition and optionally copies assignments, including recorded zeroes. Deleting a category removes its assignments and keeps every marker. Undo and redo cover these operations, colors, visibility, ordering and format changes.

When changing a populated category’s type, levels or choices, review the conversion for each recorded value. The table shows how many markers use each value. Fill in every blank before confirming. Converting to Plain keeps membership and removes recorded values. Unassigned markers stay unassigned. The conversion affects only the selected category.

For **Categorical**, the picker shows each choice’s number, color, label and count. Choose once to place multiple markers with that value. In **Edit**, select a marker and use **Apply** to change its value, or Alt-click a marker to apply the selected choice directly. Typing a choice number and pressing Enter assigns it and advances.

**Edit** shows review navigation, filters and the selected marker’s assignment beside each name. **Clear tag** is enabled only when that marker has the active assignment, including an integer zero. It removes that assignment and leaves the marker in place. Space toggles plain membership.

Hold **Shift** in Edit to see a pointing hand over a movable marker. The cursor changes to a four-way arrow during the drag. The marker and its brackets follow your pointer from where you grabbed it. A completed move takes one undo step. Right-clicking during a drag immediately cancels the move and skips the tooltip.

Use the number row or numeric keypad for integer and ordinal values. While a value is pending, Cell Counter 3D intercepts digit shortcuts such as ImageJ’s Gel Analyzer commands. The ordinal reference brackets the pending level. Confirm with Enter or cancel with Escape. In Edit mode, typing a digit on a selected numeric marker starts a new edit.

Switching initialized images suspends each unfinished value. Returning restores the digits, original location or marker, category and mode. Changing the category or mode directly cancels the current input. Drafts are excluded from exports and recovery. Confirm or cancel each draft before closing its image.

Click **Navigation**, **Filter** or **Display** to expand or collapse each section independently. The panel resizes to preserve space for the category list. **Compact** hides review filters and marker display settings. Compact and On top are also available from the gear menu. Closing the panel saves its position, size, section states, compact mode, always-on-top setting, Z radius, All slices, bracket color and filter display preference in ImageJ preferences.

The Z radius defaults to two slices on each side. **All slices** adds hollow centers outside this range. Selection brackets appear only in **Edit** mode. **Hide markers** affects the plugin layer only.

## Marker values and colors

Right-click a marker with a counting tool to see its ID, original Z slice and all assigned values with their colors, including assignments for hidden categories. Inspection leaves the selection unchanged. Right-clicking empty space keeps ImageJ’s usual behavior.

Open a category’s row gear to change colors, even after assigning markers. The swatch beside the category name previews its colors.

- **Plain** uses one color.
- **Integer** starts with one color. Enable **Use gradient**, choose the low and high colors and set a fixed minimum and maximum. A count beyond either limit uses the nearest endpoint color. The tooltip and saved file retain the exact count.
- **Ordinal** starts with one color. Enable **Use gradient** to distribute colors evenly from the first level to the last. A single level uses the low color.
- **Categorical** has a color button beside each choice. Imported choices keep their original colors until you change them.

Unassigned rings remain black. An assigned zero uses the category’s color settings. Saving annotations includes the gradient settings and individual choice colors.

## Model conventions

Each image owns a [MarkerStore](src/main/java/cc3d/model/MarkerStore.java).
X and Y are zero-based pixel positions. Z is the one-based ImageJ slice,
independent of the channel and frame. Session IDs start at 1 and survive
deletion and restoration. Enumerate live markers in creation order for
contiguous file numbering. An assigned zero is a value, distinct from absence.

See the [design notes](planning/README.md) for the intended workflows and
implementation order.
