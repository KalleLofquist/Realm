# Contributing to the Realm

Welcome, and thank you for considering a contribution. The Realm is a small, theme-heavy
Java 25 framework — please keep changes small and in the existing style.

## Before you start

Read these first:

- [`README.md`](README.md) — public API, M0 rules of the road, diagnostics and status codes.
- [`docs/ROADMAP.md`](docs/ROADMAP.md) — current milestone, planned goals and the explicit
  non-goals. Do not build later-milestone features early.
- [`docs/adr/0001-interception-seam.md`](docs/adr/0001-interception-seam.md) — how the
  ByteBuddy proxy seam works and which Guilds cannot be proxied.
- [`AGENTS.md`](AGENTS.md) — a compact summary of the same invariants for contributors and
  coding agents.

For anything non-trivial, open an issue first so the design can be agreed before code is
written.

## Building and testing

Requirements: **JDK 25** (Gradle resolves it via the Foojay toolchain resolver; the wrapper
is included — do not use a system Gradle).

```powershell
.\gradlew.bat build            # compile + all tests
.\gradlew.bat :realm-core:test # framework tests only
```

On Linux/macOS use `./gradlew build`. The first run needs network access to download
dependencies (or run once without `--offline` if your Gradle cache is cold).

A clean run of the full suite must end with **0 failures, 0 errors and 0 skipped** tests.
Test classes run sequentially (`maxParallelForks = 1`) because they share JVM-wide system
properties such as `realm.calamities.dragon-attack.probability`; restore any property you
change in `@AfterEach`.

## Rules of the road

- **No disabled tests.** Do not add `@Disabled`; fix the behaviour or the test.
- **Diagnostics are forever.** `REALM-XXX-NNN` codes are stable and greppable. Never rename
  or renumber an existing code; add new ones in `DiagnosticCodes`.
- **Docs stay in sync.** When behaviour, status codes, diagnostics, the proxy rule or an
  example changes, update `README.md`, `docs/ROADMAP.md`, the ADR and the relevant Javadoc
  in the same change. README examples (banner text, remedy strings) must match the code
  literally.
- **Keep the vocabulary.** Medieval names in user-facing code, diagnostics and messages;
  technical names in `technical()` fields and cause lines.
- **Stay in scope.** See "What the Realm will not do" in the roadmap. M0 is deliberately
  thin; do not pull later-milestone features forward.
- **No leaks.** Anything started by a Realm boot must stop when `RealmHandle.close()` runs.

## Commits and pull requests

- Make **granular commits**, one logical change per commit, with conventional-style
  subjects such as `fix(http): ...`, `test: ...` or `docs: ...`.
- Run the build/tests before committing and keep the working tree clean (never commit
  `.gradle/`, `build/` or machine-specific settings).
- Open a pull request against `main`. Keep it focused, describe *why* as well as *what*,
  and link the related issue.
- CI runs the same `gradlew build` on Linux with JDK 25 for every push and pull request.

## Reporting bugs and requesting features

Use the issue templates in `.github/ISSUE_TEMPLATE/`. For bugs, include:

- what you expected and what happened,
- the diagnostic code and rendered output if there is one,
- JDK and OS versions, plus the commit or release,
- the seed and `realm.calamities.dragon-attack.probability` value in use, if relevant.

## Licensing

The Realm is licensed under the [Apache License 2.0](LICENSE). By submitting a
contribution you agree that it may be distributed under those terms.
