# PokeIdle Deck Lab

> Experimental Android implementation space. This branch is isolated from the stable `main` branch.

## Purpose

Evaluate substantial architectural changes for running four independent PokeIdle accounts on Android, prioritizing sustained execution, memory use, input latency, and session reliability on low-memory devices.

## Baseline

- Source repository: https://github.com/jpzin282/pokeidle-deck
- Baseline branch: `fix/preserve-four-account-slots`
- Baseline commit: `0ee8d0a1d1c9c99ec6239865c264be22bcb00d86`
- Experimental branch: `lab/android-session-architecture`
- Reference project: https://github.com/muinoscaio/idle-multi-viewer/tree/v1.2.0

## Non-negotiable safety rules

1. Never merge experimental work into `main` without comparative tests and explicit review.
2. Never reuse the stable app's Android application ID, signing key, Room database, Gecko profile directory, or account storage.
3. Use a distinct lab application ID and isolated data directory before producing an installable APK.
4. Do not clear, migrate, or overwrite stable user data from the experimental app.
5. Preserve four independent account slots and per-account authentication isolation.
6. Do not claim background farming works based only on a session being loaded; validate JavaScript heartbeat, game progress, and network reconnect behavior.
7. Keep a known-good build and document rollback steps for every experiment.

## Research tracks

### Track A — GeckoView session host
- Keep one GeckoRuntime and four isolated GeckoSessions.
- Prototype a native host that keeps each GeckoView attached to a controlled Android view hierarchy while only one account is interactive.
- Measure whether off-screen/non-focused views preserve game timers and WebSockets.
- Compare attached, detached, hidden, and reduced-rendering variants. Do not assume a 1x1 or invisible view is safe.

### Track B — Chromium / Android WebView
- Build a separate proof of concept only after verifying per-account profile isolation, persistent Google login, storage separation, and extension limitations.
- Measure actual renderer process count and PSS on the target phone.
- Treat WebView as a system-provider engine, not as an Electron-equivalent multi-window implementation.

### Track C — Native session and recovery controller
- Separate session lifecycle, visibility, focus, process priority, health checks, and recovery policy.
- Avoid reload loops and avoid simultaneous recovery storms.
- Preserve cookies and local storage during recovery.

### Track D — Measurement
Record device/build conditions and collect:
- PSS/RSS per process and total app footprint;
- CPU and GPU activity where available;
- input-to-response latency;
- per-account JavaScript heartbeat;
- WebSocket connectivity and reconnects;
- game progress before/after focus changes;
- 30/60/120-minute stability and behavior under memory pressure.

## Acceptance criteria

An experimental build is not considered better unless it:
- reliably runs all four accounts simultaneously;
- preserves independent login state;
- continues measurable game progress when accounts are not focused;
- does not regress input latency materially;
- demonstrates repeatable memory/CPU improvements against the same stable build and test conditions;
- survives extended foreground use without silent disconnections;
- installs alongside the stable app without sharing or overwriting its data.

## Current status

- [x] Create an isolated experimental branch.
- [x] Record source baseline and safety constraints.
- [ ] Create a separate GitHub repository for the lab (requires repository-creation capability or a one-time empty-repository creation by the owner).
- [ ] Add a distinct lab application ID and storage namespace.
- [ ] Implement session-host proof of concept.
- [ ] Add telemetry and reproducible comparison tests.
- [ ] Build and verify a separate lab APK.

This branch is a staging area, not yet an installable experimental application.
