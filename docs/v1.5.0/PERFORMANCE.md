# A36 · Android memory and processing measurements

The Android instrumented suite measures the debug application process on disposable, offline emulators. It does not measure production APK performance, battery use or a particular user’s phone.

## Repeat the tests

1. Use JDK 17 and run `python3 tools/stress.py` from the repository. Each of 50 isolated JVMs uses a 64 MiB Java heap and runs the existing 100-image JPEG regression, including independent ImageIO decoding, source preservation, progressive scans and the Linux storage-failure check. Each round has a fresh temporary directory. These 5,000 operations exercise the JVM parser. They cannot establish sustained Android memory usage.
2. On an isolated emulator run `./gradlew assembleDebug assembleDebugAndroidTest`, then `bash tools/device.sh`. This script changes emulator settings. It is for a disposable test environment only. The regular Android test runner includes [PerformanceTest](../../app/src/androidTest/java/com/nexvary/mc/PerformanceTest.java).
3. Retrieve `files/performance.csv` with `adb exec-out run-as com.nexvary.mc cat files/performance.csv`. Require the final `complete` row and a successful instrumentation result. Check each device separately. A missing row, abort or timeout is incomplete evidence.

## Workloads and checks

* One process runs JPEG batches of 1, 10, 50 and 100, two further 100-image batches, then a final 100 after the mixed and large cases. Each operation snapshots the selected URI, inspects, cleans and independently verifies the output. Output files are deleted between operations. Reusing a 96 × 64 tagged JPEG isolates repeated processing. Separate `jpeg100.txt` and `queue100.txt` workloads cover 100 different colors and holding 100 distinct copies through the UI.
* The mixed run cycles through JPEG, PNG, WebP and PDF five times. A device with HEIC decoding additionally runs one HEIC and two five-format cycles. A missing decoder must yield an explicit rejection. It does not count as HEIC processing.
* A 256 × 256 PNG with 23 MiB of removable private chunks exercises byte throughput independently of bitmap size. Interrupting a worker during this job measures cooperative cancellation through worker termination. No copy may be returned. The elapsed time excludes UI event delivery.
* The 12 MP JPEG contains a gradient and 600 seeded circles. The 12 MP transparent PNG has varying grayscale and alpha samples. They run when the application's ten-byte-per-pixel guard allows 12 MP. On smaller heaps the PNG must return the size-limit error, and no 12 MP performance claim applies.
* The 6,000 × 4,000, 8,000 × 6,000 and 12,000 × 9,000 transparent PNGs contain full zlib streams with valid checksums. The generator streams scanlines. These are **24, 48 and 108 MP rejection tests**. The app must refuse them with `LIMIT` at preview, before a full bitmap allocation. Processing support stops at the lower of 16 MP and the heap-based bound.
* Each scenario checks that working snapshots have been released. Tests leave personal storage untouched and remove only their own synthetic inputs.

## Interpreting evidence

The CSV includes SDK, package version, ABI, reported device RAM and VM heap limit. Wall time uses Android elapsed realtime. Process CPU includes sampling and test code. File byte counts are logical source and verified-copy sizes for completed processing, excluding fixture generation, repeated snapshot reads and filesystem overhead. The largest observed scratch size includes active input and encoded temporary files. A value of zero can mean the sampler missed a short allocation.

Sampling runs at both endpoints and approximately every 50 ms plus collection overhead. Process PSS in KiB, managed heap usage and allocated native heap bytes are **sampled maxima**, not continuous high-water marks. The reported heaps overlap process PSS and must not be added to it. Compare start and end PSS and repeat runs before inferring growth. Changes in allocator caches, JIT, GC and instrumentation overhead can dominate a single round. A passing suite rules out an uncaught OOM in those completed tests. An ANR count requires separate OS evidence. The CSV alone cannot establish zero ANRs.

## Comparison baseline

[Earlier 1.5.0 run 50780265028](https://github.com/nexvary/NEXVARY-MC/actions/runs/50780265028) recorded the following values. For direct comparison use the new run's same `jpeg100.txt` and `queue100.txt` scenarios. The 32 × 32 case includes writing the source and confirming its hash again after processing. Its PSS sample interval was ten images. The UI case includes inspection and cleaning of 100 selections.

| Android API | 32 × 32 wall ms | CPU ms | Maximum observed PSS KiB | UI queue wall ms |
|---|---:|---:|---:|---:|
| 29 | 1,855 | 1,034 | 50,343 | 2,710 |
| 35 | 1,343 | 801 | 48,980 | 1,978 |

The new high-resolution and mixed stress cases have no matching Android baseline. Compare equal workloads on similar runners and retain the exact run URL and commit with the evidence. Do not infer a speedup from changes in emulator capacity.

On a shared Linux host with JDK 17.0.21.1, `tools/stress.py` completed all 50 rounds against the v1.4.0 sources in 14.609 s. The candidate completed two runs of 50 rounds in 13.864 s and 18.041 s. Times include JVM launches and fixture processing, excluding compilation. The compared JPEG parser differs only in a comment and the batch driver is unchanged. This spread illustrates runner variability. It does not quantify the Android changes.
