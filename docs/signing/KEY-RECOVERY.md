# Recovering the existing production identity

Keep two independently stored encrypted PKCS#12 backups under owner custody. Keep unlock material in separate controlled storage. Retain the original archives. A file listing or a public certificate alone cannot demonstrate recovery.

1. On an isolated owner machine use a fresh private memory-backed directory with mode 0700 outside all checkouts. Use trusted JDK 17, Android build tools 35.0.0, unzip, Git and coreutils. Prepare an audited read-only copy of the signing tools separately. Use an offline, trusted PATH and ANDROID_HOME.
2. Copy the original three archives into the temporary directory as `store.zip`, `A.zip`, `B.zip`. Preserve their contents. Supply `expected-store.sha256` from the separately authenticated delivery record, containing only the digest of the encrypted container. Do not derive the expected value from the candidate.
3. Run `bash /trusted/tools/signing/offline.sh check` from the private directory. The verifier checks the original ZIP sizes and CRC, reads one bounded entry per archive without extracting to disk, follows the documented order of the parts in memory and tests the original private entry against the pinned certificate. A rejection is a hard stop. Never guess passwords, recreate an identity or change the pin to make a test pass.
4. Record only the result, date and public certificate fingerprint. Close the isolated session. Never delete the original recovery set. For a failed test, inspect authorization and backup integrity with the custodian and repeat from an independently held copy.

An annual restore is successful only after the challenge succeeds. The negative test in the repository exercises rejection paths with inert local placeholders and provides no proof of access to the real key.
