# JarvisLab audit source provenance (GitHub-verified)

## Source commit evidence

- Private repository: `kondralivan02-boop/JarvisMobile`
- Source branch: `feature/lab-unified-task-pipeline-cg04-20261017`
- Source branch ref resolved through GitHub API at preparation: `a0ed900c57e7e5a0f5f003d3ab543e543faa1d3e`
- Source commit: `a0ed900c57e7e5a0f5f003d3ab543e543faa1d3e`
- Source commit tree: `9f29b90e0f566011aaaaaf8213f44e4716005fa4`
- Source commit URL: https://github.com/kondralivan02-boop/JarvisMobile/commit/a0ed900c57e7e5a0f5f003d3ab543e543faa1d3e
- **Equivalent of `git rev-parse HEAD` for this exact source branch at the time of preparation:** `a0ed900c57e7e5a0f5f003d3ab543e543faa1d3e`.
  This value comes from GitHub's `git/ref` and `git/commits` APIs. The shell command was **NOT executed**.
- **`git status`: NOT AVAILABLE / NOT VERIFIED.** No source working copy was opened, and GitHub remote commits cannot reveal uncommitted or untracked changes on the developer's machine. Do not infer a clean local checkout from this archive.
- **`.git` is intentionally NOT included.** The GitHub-generated ZIP contains the selected tracked tree, not repository history or a working copy.

## Audit export branch evidence

- Artifact branch: `artifact/claude-cell-cognitive-audit-a0ed900-20261017`
- Previous export commit, verified as the starting branch HEAD: `d86ff2b4b401918acf014eb688be8dafa7d4ce39`
- Previous export tree: `4936620dd85e9c58cd63beda05f415861850c6fe`
- The archive branch is updated by a subsequent evidence-only commit that adds this file and `AUDIT_SOURCE_BLOBS.tsv`. Resolve the final artifact HEAD using the URL below; this file cannot embed its own enclosing commit SHA.
- Artifact ref API URL: https://api.github.com/repos/kondralivan02-boop/JarvisMobile/git/ref/heads/artifact/claude-cell-cognitive-audit-a0ed900-20261017

## File-count verification

- Original immutable source snapshot: **327** tracked blobs.
- Excluded by path from this export: **4** blobs.
- Preserved **byte-for-byte by Git blob identity:** **323** source blobs.
- Export-only `AUDIT_EXPORT_README.md`: 1 file.
- Export-only `AUDIT_GIT_EVIDENCE.md` (this document): 1 file.
- Export-only `AUDIT_SOURCE_BLOBS.tsv`: 1 file.
- **Expected final GitHub-generated ZIP: 326 files**, excluding any implicit directory entries.
- `AUDIT_SOURCE_BLOBS.tsv` lists the 323 original included source files with Git SHA-1 blob identifiers and byte sizes. These are **Git blob hashes**, not SHA-256 digest values.
- All 323 source blob identifiers and byte sizes were compared against the source tree when preparing this metadata.
- The Git tree listing was complete (`truncated=false`).

Excluded paths:
- `.github/workflows/android-build.yml`
- `.github/workflows/lab-integration.yml`
- `artifacts/manifests/JarvisLab-owner-step-timing-bfa0f30.json`
- `gradle/wrapper/gradle-wrapper.jar`

## Security and trust limits

- Export uses tracked files from a pinned commit; it does not include untracked local content.
- Path-level exclusions applied as listed above. No complete secret-value scan was performed across all source file contents. Claude should scan this archive before opening it to other parties.
- Do not treat memory or stored context as device authorization. OwnerGate and Android permission enforcement require separate review.
- This metadata proves repository object identity and export composition only. **No JVM tests, Android builds, APK or real-device checks were performed for this export.**
