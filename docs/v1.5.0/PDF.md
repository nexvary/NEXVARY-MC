# A15 · PDF protection and integrity

The cleaner accepts simple, single-revision PDFs with classic cross-reference tables, at most **32 pages** and **8 MiB**. Available memory can lower the byte limit. It rewrites the reachable document graph, omitting supported Info properties, XMP streams and trailer IDs. It preserves page content, fonts and images. Text in pages and metadata inside embedded image bytes remain outside the cleaning scope.

The app refuses signed and encrypted files. It does not validate a signer’s identity or ask for a password. An earlier PDF revision or a form can stop parsing before the signature dictionary. In an already refused file, signature and byte-range markers help select the protection warning. These hints can never permit a rewrite. Unknown or obscured structures can still produce the more general unsupported-PDF warning.

## Host evidence

The checked-in [test corpus](../../app/src/androidTest/assets/pdf-lab.b64) contains synthetic PDFs only. The [generator](../../tools/pdf_lab.py) used two in-memory, disposable lab identities. The signatures use detached CMS, ECDSA P-256 and SHA-256. The certificate subjects identify the test lab. No app signing material was used. The second signed file appends a signed revision to the first. Poppler validated the signature over each signed range offline, without checking certificate trust. The first signature covers the first revision, the second covers the final revision.

| Synthetic case | Expected and observed result |
|---|---|
| Single signature and two signatures | Valid CMS signatures on input. Both documents refused as protected. |
| AES-256 permissions and a separate password-required file | Both refused as protected. No password submitted. |
| Incremental revision, form, attachment, annotation, damaged trailer | All five refused as unsupported. |
| 31, 32 and 33 pages | First two accepted. The 33-page input triggered the PDF limit. |
| 8,388,607, 8,388,608 and 8,388,609 bytes | First two accepted. The largest input triggered the PDF limit. |
| Arabic text with self-drawn Type 3 glyphs and a Unicode map | The extracted word باب and rendered pixels matched the input. |

The five host JUnit tests passed. Each of the 11 refusal cases exercised both inspection and an independent call to cleaning. Input bytes remained identical and the destination stayed empty. For all five accepted cases, Poppler 25.03.0 independently compared **68 pages**. Page counts, boxes, rotations, extracted UTF-8 text and every page rendered at 96 dpi matched. The resulting files had no supported properties or XMP. The two byte-boundary inputs use valid padding immediately before the cross-reference table, so this test measures input length independently of image complexity.

| Sample | SHA-256 |
|---|---|
| Decoded ZIP | `0f0a8c31b4aef5c5d59b7fc0ec7b9184c5a9833e525dda05e3670ceb124d744a` |
| Single signature | `b6b6e7f53ffceb554a825307a9028784d992aad2daf66872e645866a46eb3cad` |
| Two signatures | `51493beaa11b4bf2c783c9695032e835e20945a20f3e7257292870bc4c3e92f7` |

## Reproduction

Run the [JVM tests](../../app/src/test/java/com/nexvary/mc/PdfStructureTest.java) and [external checks](../../tools/pdf_verify.py) from the project root. The latter require Python 3 and Poppler utilities on the test host.

```sh
./gradlew :app:testDebugUnitTest --rerun-tasks
python3 tools/pdf_verify.py
```

The verifier writes hashes for the documents, extracted text and rendered pages to `app/build/reports/pdf/independent.json`. Pixel hashes may vary across renderer versions. Comparisons use the same renderer for each input and output. [Android instrumentation](../../app/src/androidTest/java/com/nexvary/mc/PdfProcessorTest.java) separately checks the 13 archived cases on the device, including PDFium rendering of accepted pages. The exact byte-boundary tests run on the host. Use the Android workflow run for the tested commit to establish device results.

Regeneration is optional. It used pyHanko 0.32.0 and PyMuPDF 1.26.6 in a separate desktop environment. Fresh disposable identities change the archive and signature hashes. The test corpus and lab dependencies do not ship in the app.
