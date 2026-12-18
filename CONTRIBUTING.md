# Contributing

Thanks for helping improve FlowCue.

1. Open an issue first for larger changes.
2. Keep Java as the primary language and Python for optional utilities. Please don't add other
   application languages (no Rust, Electron or Tauri).
3. `mvn verify` and `python -m pytest` (in `python/`) must pass. Add tests with behaviour changes.
4. Business logic belongs in `core`/`music`/`analytics`. No JavaFX or OS calls there.
5. Never block the JavaFX thread with I/O. Never log tokens. Use parameterized SQL only.
6. Don't add dependencies for things the JDK or Python standard library already do.

Code style: standard Java conventions, 4-space indent, 120 columns.
