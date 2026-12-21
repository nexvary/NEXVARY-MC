# 1.5.0 release gates

## Before merging

Attach evidence to the exact reviewed tree for A01–A41 and A45. Resolve each mandatory safety and functional check. Include API 29–36 emulator results, the production signer, clean installs and upgrades on 29, 35 and 36. A narrower declared format scope requires both successful examples and explicit rejection of unsupported variants. An unverified format must never be exported. Require intact sources, preserved content, supported metadata absent, explicit conversion, restricted URI grants, verified cleanup, acceptable performance, no secret disclosure, no critical lint or dependency issues, unchanged artwork and successful builds. Review A43 public copy against the actual binary. Document A44 as an administrative gate separately from application security.

## Before publication

Follow the [owner workflow](../docs/signing/RELEASE-RUNBOOK.md). Freeze a single signed APK. Match the merged tree to the reviewed one, rerun CI, verify the draft, hash and certificate. Do not build a replacement after acceptance. Do not distribute a debug APK or unverified output. Keep 1.4.0 intact.

## Immediately after publication

A42 and the live links in A43 require a real public release. Validate the latest tag, release assets, README links, public bytes, certificate, icon, clean install and upgrade again. Withdraw a broken release and restore the previous stable download without silently moving its tag. Record actual outcomes before claiming success.
