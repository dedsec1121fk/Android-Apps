# Python-to-APK AI Toolkit

Reusable material for converting Python projects in this repository into standalone Android APKs without Termux.

The canonical process is documented in the JSON files in this folder. Existing Android source for ButSystem is kept under `projects/ButSystem/` so future maintenance can be performed without putting build source beside the final user-facing APK.

For a new conversion, start with `future_project_checklist.json`, follow `build_standard.json`, use `networking_pattern.json` and `biometric_pattern.json` only when those features are needed, and do not deliver until `testing_playbook.json` passes.

Final app folders should remain simple:

```
<AppName>/
  <AppName>.apk
  Maintenance/
    *.json
```

Build source belongs under `Python-to-APK-AI-Toolkit/projects/<AppName>/`.
