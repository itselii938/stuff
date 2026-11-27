# Push and Publish

- When asked to **"push and publish"**, perform:
  1. **OTA publish** using `scripts/publish_ota.py` (e.g. `python3 scripts/publish_ota.py --bump --changelog "..."` or without `--bump` if version was already bumped).
  2. `git push` (after committing with the user's exact, unedited commit message).
- **Never** modify, upload to, or update files in Google Drive unless the user explicitly asks for Google Drive.
