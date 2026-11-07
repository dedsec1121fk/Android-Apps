# GitHub and development rules / Κανόνες GitHub και ανάπτυξης

## MAIN ONLY / ΜΟΝΟ MAIN (MANDATORY)

- **Never create any new branch or pull request.** All code changes, commits and APK work must happen directly on `main`.
- **Ποτέ νέα branches ή pull requests.** Όλες οι αλλαγές, τα commits και τα Android apps αποκλειστικά στο `main`.
- Read `main` HEAD before a write, use an expected-head check, and never force-push.
- Preserve prior branch histories in `main` ancestry; do not delete branches unless the user explicitly chooses to.
- GitHub Actions are **manual-only** (`workflow_dispatch`). Never introduce `push`, `workflow_run`, `pull_request` or scheduled Actions triggers without explicit permission.
- Minimize minutes by batching builds and avoiding duplicate emulator runs or long artifact retention.
- Never commit secrets, credentials, private signing keys, or keystores.
- Provide Greek and English UI/docs, preserve existing Android signing identities, and never claim APKs built/tested unless verified.
