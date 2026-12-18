# Release checklist

- [ ] `mvn verify` green on Windows CI; `pytest` green
- [ ] Version bumped in `pom.xml` (all modules), `FlowCueApp.VERSION`, packaging scripts, `python/flowcue_tools/__init__.py`
- [ ] READINESS_AUDIT.md updated with real results for this build
- [ ] Spotify verified with a real Premium account (connect, Lock In resume, break pause/resume, end, disconnect, revoked token)
- [ ] Spotify docs and policy re-checked; MUSIC_INTEGRATION.md updated
- [ ] Installer built (`package.ps1 -Type exe` and `msi`) on CI
- [ ] Clean-VM install, first run, upgrade over previous version, uninstall (data folder kept)
- [ ] SmartScreen / signing: binaries signed with a code-signing certificate (not yet available)
- [ ] Dependency audit: `mvn versions:display-dependency-updates`, check advisories for Jackson, sqlite-jdbc, JNA, OpenJFX
- [ ] THIRD_PARTY_NOTICES.md matches bundled jars (`app/target/lib`)
- [ ] PRIVACY.md and TERMS.md reviewed (legal review before store submission)
- [ ] Release notes written; GitHub Release created with checksums (SHA-256) of artifacts
- [ ] Trademark/name search for "FlowCue" done before wide distribution
- [ ] Store submissions (Microsoft Store etc.): requirements re-checked; not yet prepared
