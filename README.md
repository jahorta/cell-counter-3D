# Cell Counter 3D

A Fiji plugin for manual annotation of image stacks. This development build
includes plugin registration and a tested annotation model. Running the command
shows a status message only. Rendering and interactive controls are upcoming.

## Build and install

Use JDK 21 and Maven 3.9 or later.

```sh
mvn clean verify
```

Copy `target/Cell_Counter_3D.jar` into Fiji's `plugins/` directory, restart
Fiji using Java 21 and choose **Plugins → Cell Counter 3D**. Fiji supplies
the ImageJ API. JUnit is used only in tests.

## Model conventions

Each image owns a [MarkerStore](src/main/java/cc3d/model/MarkerStore.java).
X and Y are zero-based pixel positions. Z is the one-based ImageJ slice,
independent of the channel and frame. Session IDs start at 1 and survive
deletion and restoration. Enumerate live markers in creation order for
contiguous file numbering. An assigned zero is a value, distinct from absence.

See the [design notes](planning/README.md) for the intended workflows and
implementation order.
