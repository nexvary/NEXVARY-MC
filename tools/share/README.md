# Cross-UID share lab · A24

Run `bash tools/share-test.sh` after `bash tools/device.sh` on a fresh,
disposable AOSP emulator. It requires the Android 35 SDK platform and build
tools 35.0.0, JDK 17, Python 3, zip and adb. It works with downloaded debug and
instrumentation APKs already installed. The fixture APKs are built directly
with SDK tools and a temporary lab certificate outside the repository. The
script checks that each of the three packages has a distinct UID and removes
only the two fixtures it installed. There is no production signing step.

* The private, grant-enabled sender provider exposes synthetic fixtures. Its
  activity launches package-scoped SEND and SEND_MULTIPLE actions with both
  EXTRA_STREAM and ClipData, exercising Android resolution and URI grants.
  The batch includes JPEG, PNG, WebP, PDF, HEIC, a duplicate, unknown bytes,
  a truncated JPEG, a missing stream and a job cancelled while queued. HEIF
  conversion is explicitly selected if the device supports the input.
* The debug instrumentation captures the app's chooser intent, then targets
  its payload at the independent receiver. This tests actual cross-process
  delivery without automating a vendor-specific chooser or testing its UI.
  The receiver checks URI scope, authorities, flags, unique streams and
  ClipData order. It reads every shared file and returns SHA-256 digests
  for comparison with the verified copies. Neither fixture requests
  network, storage or other runtime permissions.
* The test checks the sender's unselected URI is not granted, no write or
  prefix grant is provided, and temporary grants expire after the handling
  activities finish. ENOSPC injection is separately covered by
  `RecoveryTest.lowSpaceAndWriteFailure` in the regular instrumentation run.
* The dedicated run reuses `MixedBatchTest#manifestAndRouting` with
  `-e lab true`. Inspect `evidence/cross-uid.txt` and
  `evidence/share-report.txt` together. This run is additional integration
  coverage, not another unique JUnit method.
