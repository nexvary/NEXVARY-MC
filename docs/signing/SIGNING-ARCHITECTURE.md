# NEXVARY MC Secure Release Signing

The production trust anchor is the certificate on the original Android package. Its SHA-256 is `0d39b619663937e57e23453bdcdb3d5f952c4356f69608c8a65f9a4ebbd701a0`.

| Boundary | Responsibility | Access to production key |
|---|---|---|
| Reviewed source and public CI | Build, lint, test, record unsigned SHA-256 and source revision | None |
| Owner-controlled offline Linux workstation | Independently approved digest and exact source revision, recovery check and signing | In memory for one process |
| Disposable validation machines | Verify the single signed APK and compare with the original release | None |
| Publisher | Attach the tested bytes and public evidence to a draft, then verify the public download | None |

The selected design has no subscription or network service. An owner-managed encrypted vault is appropriate for storage. A managed signing service would need separate authorization, tested recovery and cost review. Shared CI secrets and a production GitHub Environment would expose an additional trust boundary. No production credentials or signing jobs are provisioned in Actions. Forks and pull requests have no path to the offline machine.

The separate [local workflow](../../tools/signing/offline.sh) uses Android Build Tools 35.0.0 and JDK 17. It checks the owner-controlled approval record, APK alignment, package, version and permissions, then the in-memory [signer](../../tools/signing/OwnerSigner.java) checks the recovery record, certificate validity, exact signer fingerprint and a random RSA signature challenge before using apksig. It verifies v2 and v3 on the finished APK. The output path is exclusive. The owner approval file and the workstation are trusted inputs. An attacker controlling that machine could alter the policy, so do not run CI scripts or unreviewed checkout code there.

Only encrypted containers and split unlock archives are staged on an ephemeral private volume. Temporary copies are removed on normal exit. Power loss can interrupt cleanup. Disable crash dumps, swap, shell tracing and automatic backup. Unmount the volatile workspace after use. Ordinary deletion cannot guarantee physical removal from flash. Never attach recovery files to issues, releases, CI artifacts, caches, logs or chat.
