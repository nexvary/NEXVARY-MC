# Annual continuity check

Repeat every twelve months, after a change of custodian or storage provider, and before each release. Keep the evidence in the owner's restricted records.

- [ ] Verify two independent encrypted backups can be retrieved. Do not overwrite either.
- [ ] Review the access list, recovery roles and separation of the unlock material.
- [ ] Confirm the original APK checksum and certificate from public and independently held records.
- [ ] Review the offline workstation, SDK, signer code and absence of network, sync, telemetry and dumps.
- [ ] Test each copy separately using [check mode](KEY-RECOVERY.md). Record the date, result and public fingerprint.
- [ ] Confirm no sensitive output, artifacts, shell history or temporary copies persist.
- [ ] Record the next review date. Block signing after any failed or incomplete restore.
