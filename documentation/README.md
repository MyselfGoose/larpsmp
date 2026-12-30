# LarpSMP Documentation

Canonical documentation for LarpSMP: a five-day Minecraft competition for twelve players, and the Paper plugin (`MoneyEvent`) that runs its economy, auth, teams, and events.

Older paths under [`docs/`](../docs/) redirect here. Prefer these pages when reading or linking.

## How to read this set

| If you need… | Start here |
|--------------|------------|
| What the event is | [Purpose and vision](01-overview/purpose-and-vision.md) |
| Gameplay rules | [Competition rules](02-competition-rules/economy.md) |
| How the plugin is built | [System overview](03-architecture/system-overview.md) |
| Running a local server | [Getting started](04-development/getting-started.md) |
| Next features to build | [Development roadmap](06-roadmap/roadmap.md) |

## Status legend

| Label | Meaning |
|-------|---------|
| **Implemented** | Present in source on `main` |
| **Confirmed** | Settled product rule; may or may not be coded yet |
| **Planned** | Agreed direction; naming or exact UX may change |
| **Suggestion** | Working recommendation until playtest |
| **Open** | Still needs a decision before that part is finished |
| **Superseded** | Older draft text replaced by a later decision |

Do not treat **Confirmed** as **Implemented**. Game rules and code can diverge until a feature ships.

## Documentation map

### 01 — Overview

- [Purpose and vision](01-overview/purpose-and-vision.md)
- [Glossary](01-overview/glossary.md)

### 02 — Competition rules

- [Economy](02-competition-rules/economy.md)
- [Teams and tiers](02-competition-rules/teams-and-tiers.md)
- [Combat and kills](02-competition-rules/combat-and-kills.md)
- [Spawn and world](02-competition-rules/spawn-and-world.md)
- [Capture points](02-competition-rules/capture-points.md)
- Events
  - [Overview and calendar](02-competition-rules/events/overview-and-calendar.md)
  - [Mystery shulker auctions](02-competition-rules/events/auctions.md)
  - [Gladiators](02-competition-rules/events/gladiators.md)
  - [Ace Hunt](02-competition-rules/events/ace-hunt.md)
  - [Day 5 finale](02-competition-rules/events/finale.md) — **Implemented** ([specs](06-roadmap/categories/02-day-five-finale/README.md))
- [Ending and schedule](02-competition-rules/ending-and-schedule.md)

### 03 — Architecture

- [System overview](03-architecture/system-overview.md)
- [Auth and identity](03-architecture/auth-and-identity.md)
- [Economy architecture](03-architecture/economy-architecture.md)
- [Teams architecture](03-architecture/teams-architecture.md)
- [Player state](03-architecture/player-state.md)
- [Persistence and schema](03-architecture/persistence-and-schema.md)
- [Integration contracts](03-architecture/integration-contracts.md)

### 04 — Development

- [Getting started](04-development/getting-started.md)
- [Project layout](04-development/project-layout.md)
- [Configuration and secrets](04-development/configuration-and-secrets.md)
- [Testing](04-development/testing.md)

### User guide (testing handbook)

- [LarpSMP Testing Handbook](user-guide/README.md) — player / host / tester PDF and editable HTML source (`user-guide/dist/LarpSMP-Testing-Handbook.pdf`)

### 06 — Development roadmap

Same branch-by-branch format as the original plan. Sections 1–13 are **DONE** on `main`; §15+ is the next work.

- [**Working roadmap (start here)**](06-roadmap/roadmap.md) — DONE / NEXT / QUEUED, progress glance, must-ship tables
- [Folder index + detailed specs](06-roadmap/README.md)
- [Stakeholder traceability](06-roadmap/traceability.md)
- Specs: [Persistent login](06-roadmap/categories/01-persistent-login/README.md) · [Day 5 finale](06-roadmap/categories/02-day-five-finale/README.md) · [Public website](06-roadmap/categories/03-public-website/README.md)

### Assets

- [Ace Hunt timeline](assets/ace-hunt-timeline.png)

## Repository facts

| Item | Value |
|------|--------|
| Plugin name | `MoneyEvent` |
| Artifact | `money-event` `0.1.0` |
| Package | `com.larpsmp.moneyevent` |
| Minecraft / Paper | 1.21.11 |
| Java | 21+ |
| Database | PostgreSQL 16+ |
