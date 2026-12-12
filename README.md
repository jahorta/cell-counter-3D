# Cell Counter 3D

A Fiji plugin for manual annotation of image stacks. This development build
previews the marker renderer using simulated annotations on an open image.
Manual annotation, editing and persistence are still in development.

## Build and install

Use JDK 21 and Maven 3.9 or later.

```sh
mvn clean verify
```

Copy `target/Cell_Counter_3D.jar` into Fiji's `plugins/` directory, restart
Fiji using Java 21 and choose **Plugins → Cell Counter 3D**. Fiji supplies
the ImageJ API. JUnit is used only in tests.

## Try the overlay prototype

1. Open a test image or Z-stack in Fiji. Choose a middle slice and run
   **Plugins → Cell Counter 3D**. The preview stays attached to that image.
2. Look for the bracketed marker at the image center. Cyan represents Nucleus,
   green represents GFP+ and orange represents Puncta. Black means unassigned.
   Zoom and pan to check that rings stay aligned and keep their screen sizes.
3. Scroll more than two slices from the starting plane. The center marker
   disappears. Enable **Show on all slices** to see it with a hollow center.
   Adjust the radius to change the range where the center is filled.
4. Try 12, 100, 1,000 or 3,000 markers. Changing the count regenerates the
   sample with the first four markers on the current slice. Use **Hide preview**
   to inspect the image or **Selection color** to adjust the brackets.
5. Click **Remove preview** or close the preview dialog to remove its ROI.

The prototype appends one custom ROI to the ImageJ overlay. If ImageJ has
hidden the overlay, show it to see the preview. Remove the preview before
saving or flattening an image. ImageJ can serialize overlay ROIs into image
files and cannot reconstruct this dynamic renderer from a saved rectangle.

## Model conventions

Each image owns a [MarkerStore](src/main/java/cc3d/model/MarkerStore.java).
X and Y are zero-based pixel positions. Z is the one-based ImageJ slice,
independent of the channel and frame. Session IDs start at 1 and survive
deletion and restoration. Enumerate live markers in creation order for
contiguous file numbering. An assigned zero is a value, distinct from absence.

See the [design notes](planning/README.md) for the intended workflows and
implementation order.
