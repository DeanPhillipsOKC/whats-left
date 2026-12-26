# 0003: Build setup

Date: 2026-12-26
Status: Accepted

**Context.** The design names the stack but not the build tools, test library or CI.

**Decision.**
- Gradle with a version catalog, and shared module setup in `build-logic/`.
- Tests use `kotlin-test` on JUnit. Both are test-only and never ship in the app.
- Compile against API 37.1, which Compose requires, and target API 36, which is also the minimum.
- `:core` modules are plain JVM modules, and a test in `:core:model` scans all of `:core` for Android references.
- GitHub Actions runs the full build on every push, and keeps the debug app as a download.
- `:tools:probe` is not created yet. It belongs to W-02.

**Consequences.** Core tests need neither a phone nor an emulator. Libraries for later items, such as Room, are added by the item that first uses them.
