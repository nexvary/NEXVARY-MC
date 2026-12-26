# Build 11 preflight

The adjacent register is an intermediate checkpoint. Device, upgrade and signed-output results belong to the PR and private delivery after the candidate is built.

5,100 distinct synthetic or public reference inputs. Independent structural checks accepted 1,500 JPEG, 750 PNG, 750 WebP, 300 HEIC and 1,399 PDF. The 401 refusals cover 300 negative inputs, 100 additional HEIC containers outside the profile and an archival output intent. The extended set includes the previous regression set.

Run tools/deep_verify.py on a directory containing inputs, outputs and deep, each with corresponding lab files. Use PyMuPDF, Pillow and piexif in an isolated lab. Across 1,999 pages and 1,597 references we checked 1,347 distinct image objects per document summed over the set. The input and standard outputs each retain 1,247 EXIF blocks and 4,188 GPS fields. Deep results retain zero of either. Pixels, font lists, page text, outlines and extracts were checked. Marker tests on synthetic strings supplement parsing. A thumbnail can contain its own scan marker. The verifier skips its EOI before comparing the main scan. No claim extends to arbitrary PDFs, content in pixels or physical scanners.

Android tests inject corruption into staging, exercise provider loss before and after intake, refuse a second pipe read, check nested Forms, a shared object and cancellation, and log timings in deep.csv. No adb privilege elevation. API 29 uses its accessible display mode. API 35 and 36 additionally exercise compact night layouts at 130%, 150% and 200%. Manual TalkBack and ColorOS checks remain pending.

Stress measurement on the host uses 50 rounds of 100 JPEG operations per invocation of tools/stress.py, plus an ENOSPC control. These timings include host overhead. They do not measure signed Android throughput or represent a continuous mobile soak.
