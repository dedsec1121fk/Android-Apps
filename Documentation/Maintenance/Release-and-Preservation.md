# Public distribution, update channels and preservation

## Repositories
- Android-Apps: source, workflow artifacts, build/QA logs, immutable TEST assets and maintenance guides.
- DedSec: public Apps catalog and public GitHub Release files. Ordinary Git files have a 100 MiB limit; the full launcher must be a Release asset, not a Git blob.
- Test: preview site only. Keep its bilingual titles, links and navigation aligned with the verified public Apps catalog. Do not edit production website as a side effect.
- Save-DedSec-Project: public preservation workflow and Internet Archive snapshots.

## Release checklist
1. Confirm the exact latest launcher workflow is completed successfully and the exact signed ARM64 asset is uploaded. Check the package, version, certificate, SHA256, length and installation evidence. Do not use an older successful run to represent a failed replacement.
2. Confirm independent APK versions, signatures and per-app test evidence. Verify Windows and Linux artifacts from their respective successful runs; platform versions may differ. List gaps explicitly. Preserve immutable TEST labels.
3. Download exact release assets; verify each SHA256 and byte count. Publish to a new DedSec release tag. Recheck the public release asset state, byte count, SHA256 digest and direct URL before linking.
4. Rename the existing APK folder to Apps using git mv, retaining its existing ButSystem file and history. Use subfolders and a versioned download manifest with checksums for Android, Windows and Linux release files. Git release URLs are permanent; workflow artifacts expire. Keep historical links where useful but label them accurately.
5. Replace the bilingual README Apps sections with collapsible platform subsections. Update Test website's existing android-apps-test.html and references using a consistent Apps label; preserve route compatibility. Test the rendered site, translations, navigation, mobile layout and public asset links.
6. Do not change stable.json unless a compatible production-signed APK passed the release gates. A TEST APK may not update a stable-signed app. Public APKs are not automatically stable simply because they are downloadable.
7. After public publication, run Save-DedSec-Project's Incrementally Archive Entire DedSec Ecosystem workflow (dedsec-project plus website group as required) using the existing archive credentials. Verify the resulting published manifest and SHA256 against the new repository revision. The scheduled workflow is not evidence that a new archive has actually been uploaded.
8. On the next launcher build, regenerate save_dedsec_project.zip with .github/scripts/prepare-preservation-archive.py, verify the embedded archive using .github/scripts/verify-preservation-apk.py, and compare the actual embedded inventory. Do not recursively include the launcher APK inside its own ZIP. Keep large release binaries in independent preservation assets or a release index; source snapshots alone do not preserve release asset bytes.

## Manual release and rollback
Use GitHub Releases or the gh CLI with a least-privilege authorized token configured outside Git. Check repository access before changing anything. Retain the source tag, SHA256SUMS, verification evidence and previous public links. If public upload or site update fails, stop and report which stage failed; do not claim publication completed. For a bad release, mark it withdrawn, restore the previous verified index and issue a higher-version compatible replacement if necessary. Never overwrite keys, commit secrets, or destroy historic archives.

## Offline update maintenance
Launcher uses the public DedSec stable feed; the signed release publisher is the only supported way to advance it. Offline Survival checks the public source and can update a verified compatible bilingual JSON database; executable application changes require the signed launcher. Offline website checks the live startup manifest and the source revision; offline content is replaced by a verified signed launcher build. Preserve local state and test offline failure behavior.
