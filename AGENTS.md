# XtraDual — agent instructions

Standing rules for any agent working in this repo. Read `CLAUDE.md` too (upstream
conventions, e.g. TV player button icons).

## Never build locally

- Do **not** run `./gradlew`, `gradle`, `assembleDebug`/`assembleRelease`, or any
  local Android build on this machine.
- Verification is GitHub Actions only (`.github/workflows/ci.yml`): push to
  `main`, then watch with `gh run watch` / `gh run list` and read failures with
  `gh run view <id> --log-failed`. Fix forward with a new commit if CI fails.
- Local source edits, `git`, and `gh` commands are fine; compiling is not.

## Always bump the version

- Every push to `main` that changes the app must bump the version **before** pushing:
  - `versionCode` in `app/build.gradle.kts`: increment by 1.
  - `versionName`: patch bump for fixes (e.g. `1.2.1-dual`), minor bump for features
    (e.g. `1.3.0-dual`). Keep the `-dual` suffix.
  - `docs/release-notes.md`: update the heading to the new version and describe the change.
- Why: the Release workflow only publishes a GitHub Release when the tag
  `v<versionName>` does not exist yet, so an unbumped push never reaches users.

## Workflow

- Direct pushes to `main` (no PRs unless asked). One logical change per commit.
- Repo: `clearpath-mind/XtraDual`. One CI pipeline: parallel test/debug/release
  jobs, Publish reuses the release artifact. Artifacts live 7 days.
- Never commit secrets. Kick OAuth values come from GitHub Secrets / a git-ignored
  root `.env` (see `.env.example`); the Kick `client_secret` must never ship in
  the APK or this repo (it lives only on the OAuth backend).
