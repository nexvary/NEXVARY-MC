# 1.5.0 release criteria (before testing)

Do not merge or publish on an incomplete acceptance matrix. Require A01–A45 with evidence on the reviewed commit, including verification on API 29 and 35, intact sources, supported metadata absent, content preserved, explicit conversion, restricted URI grants, no private material, no new access permissions, no critical lint or dependency issues, unchanged icons and a successful build. Fail closed on unverified formats. A device-specific unsupported feature must have an explicit rejection test and documented scope.

Before distribution require the pinned 1.4.0 signer, byte-identical tested release candidate, clean install and in-place upgrade with data preserved on both platforms. Check the draft first. Verify public assets and latest status immediately after release, withdraw a broken release. Never use the debug build as a substitute.
