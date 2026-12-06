# Flowborn Agent Notes

- Keep changes minimal, verified, and consistent with existing Kotlin/Compose patterns.
- No slop: no dead code, no fake features, no placeholder claims, no verbose comments.
- Before finishing: run build/tests available in env; if Android SDK missing, report clearly and still produce source-valid changes.
- UI: avoid repeated controls/copy; prefer clear hierarchy and fast perceived loading.
- Reader/LN: match requested title to source chapters (normalize titles, prefer exact/strong match), default LN flow to novel sources only.
- Auth: never ask users for API keys in UI; use direct sign-in flows (Google/GitHub Firebase, provider OAuth token handoff) and handle missing config gracefully.
- Performance: cache aggressively, avoid duplicate network calls, keep startup/feed lightweight.
