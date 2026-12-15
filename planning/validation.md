# Cell Counter 3D validation

## Large-stack probe

Run `ij.gui.CounterBenchmark` from the test sources with the packaged plugin and Fiji's ImageJ JAR. This manual probe uses Java 21, a 2 GiB heap, 5,000 markers and 20 integer categories with half of the assignments populated. The virtual viewing area covers a 1024 × 768 plane at 1× zoom. The distributed case visits five of 40 slices, show-all visits all 40, and the dense case puts all markers on one slice. Each measurement uses 15 warmups and 60 batches. The timings describe this local offscreen ImageJ run. They exclude physical display refresh and operating system input latency.

### Initial results

| Workload | Candidate traversal median / p95 (µs) | Hit test median / p95 (µs) | Paint median / p95 (ms) | Allocated per paint (MB) |
| --- | ---: | ---: | ---: | ---: |
| Distributed | 2.46 / 19.41 | 30.69 / 44.62 | 46.75 / 86.89 | 3.99 |
| Show all | 17.49 / 30.09 | 36.34 / 50.05 | 359.02 / 444.92 | 30.59 |
| Dense | 24.84 / 35.72 | 38.89 / 92.47 | 344.08 / 436.69 | 31.92 |

Indexed Next measured 0.105 µs median and 0.383 µs p95, with 24 bytes allocated per lookup. The forced-GC heap difference is noisy and includes JVM effects. Use the allocation counters for per-call comparisons. Ring painting dominates the dense workload.

### After reusing the ring geometry

| Workload | Candidate traversal median / p95 (µs) | Hit test median / p95 (µs) | Paint median / p95 (ms) | Allocated per paint (bytes) |
| --- | ---: | ---: | ---: | ---: |
| Distributed | 3.41 / 6.64 | 23.89 / 32.82 | 6.22 / 10.53 | 534 |
| Show all | 10.19 / 18.36 | 32.41 / 35.81 | 66.79 / 87.97 | 472 |
| Dense | 27.35 / 28.49 | 32.77 / 39.49 | 70.78 / 84.80 | 472 |

The same probe reported a retained heap difference of approximately 390 kB for the marker data in both runs. The renderer reuses one small transparent image for up to 48 visible rings and falls back to individual ovals above that. Both the live view and TIFF export render full rings before clipping at the edges for the cached case. Dense scenes still redraw more slowly than distributed stacks.

## Legacy import

The four original XML files contained 22, 18, 19 and 19 markers. Matching TIFFs had two channels and 28, 26, 24 and 22 Z planes respectively. All dimensions validated and all 78 imported X, Y and logical Z coordinates agreed with their XML records. A visual check of four locations per image used rendered rings and unobscured center crosshairs. Some recorded points fall between bright regions. This checks coordinate transfer only. The microscopy files and preview images are excluded from the repository.
