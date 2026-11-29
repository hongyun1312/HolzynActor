<div align="center">

# HolzynActor

<a href="assets/brand/emblem.svg" title="HolzynActor · 全境众生 · 浮生">
  <img src="assets/brand/emblem.svg" width="140" alt="HolzynActor — 全境众生 · 浮生">
</a>

> "Life is not what one lived, but what one remembers, and how one remembers it in order to recount it."
>
> — Gabriel García Márquez, *Living to Tell the Tale*

![version](https://img.shields.io/badge/version-v1.1.4--beta.1-2F81F7?style=flat-square)
![license](https://img.shields.io/badge/license-Apache--2.0-blue?style=flat-square)
![java](https://img.shields.io/badge/Java-21-ED8B00?style=flat-square)
![desktop](https://img.shields.io/badge/desktop-Windows-6C7A89?style=flat-square)

**English** · [简体中文](README.ch.md)

An open-source AI world simulation engine: give it a lore brief, skip the scripting — it grows a world and its people, then keeps running on its own clock and rules.

</div>

> **You bring the model.** World progression, character decisions and dialogue all depend on model calls. The procedural fallback only keeps the world from collapsing — lean on it for long and everything turns stiff.
>
> The project is still in development and model output can be wrong. Worlds and characters are fiction; do not treat them as real information.

> Developers: see the [technical README](README.tech.md) (in Chinese) for architecture, module boundaries, build, test and extension.

## Key Facts

| Field | Value |
|---|---|
| Project | HolzynActor（全境众生 — "all beings in the realm"） |
| What it is | A self-hosted AI world-simulation engine: it grows a world, its residents and their daily life from a lore brief, then keeps running on its own clock and rules |
| What it is not | Not a scripted chatbot, not a level-and-score game, not a cloud service |
| Runs as | A Windows desktop app, or a local service with a browser UI (default `http://localhost:18080`) |
| Built with | Java 21 · Spring Boot · Vue 3 · Electron |
| Model | Bring your own: any OpenAI-compatible endpoint, or a locally deployed model |
| Data | Stays on your machine; no cloud account system |
| License | Apache License 2.0 (Copyright (c) 2026 HONGYUN) |
| Status | Beta, under active development |
| Repository | https://github.com/hongyun1312/HolzynActor |
| Downloads | https://github.com/hongyun1312/HolzynActor/releases |

## Contents

| Group | What is inside |
|---|---|
| Start | [What it does](#what-it-does) · [Screens](#screens) · [Quick start](#quick-start) |
| Understand | [Why not just prompt a chatbot?](#why-not-just-prompt-a-chatbot) · [Architecture](#architecture) · [Data and privacy](#data-and-privacy) · [FAQ](#faq) |
| Go deeper | [Research and design stance](#research-and-design-stance) · [Docs and license](#docs-and-license) |

## What it does

### It grows a world from a brief

- **Three starting points**: paste or upload a long lore document for the AI to parse, fill in sections by hand, or let the ideation mode draft a first version.
- **A generation workflow**: rules, time and space, society, history and culture, existence, and information are produced by six cooperating dimensions. Nodes run in parallel, retry, and resume from checkpoints, with progress streamed over SSE.
- **A guided setup**: worldview, places, characters, relationships and the opening situation are completed step by step. The AI can cast a roster from the worldview, then each character's file is filled in.
- **A map pipeline (S0–S5)**: the AI only decides what geographic character a world should have and which facilities belong in it. Terrain, coastline, rivers, roads, facility placement and the realistic top-down composite are solved by deterministic algorithms on real terrain — so houses do not end up in rivers and roads do not cut through ridges.
- **Same seed, same island**: one seed plus the same input yields the same layout. With `mapgen.ai-enabled=false` the whole chain is deterministic, which makes comparison and replay possible.
- **One world, one file**: a world exports to a single `.holzyn` archive (optionally password-protected). Moving machines or sharing a world takes one file.

### The world runs on its own clock

- **A single world clock**: time advances from real time at a configured rate. Pause freezes it, resume continues from the freeze point, and offline time is never back-filled.
- **Staggered scheduling**: the world advances in 5-game-minute ticks; perception, decisions and memory maintenance each have their own cadence, and AI calls never block a world tick.
- **Seasons and weather**: seasonal rotation, temperature curves, weather changes and felt temperature all feed into perception, dialogue and decisions.
- **A daily world frame**: each game day aggregates regional weather, macro events, information packets and environmental changes for characters and the UI to read.
- **News spreads, and distorts**: messages propagate by distance and speed and get embellished along the way. Each character hears only the version they can reach, are entitled to hear, and understand from their own angle.
- **Facts have versions, events have causes**: who owes whom, who promised what, who holds which object — all queryable, all versioned. New events are attached to the reason they happened, so causes can be followed.
- **Chronicle and foresight**: events are archived before being pruned; world memory, the chronicle and a "shape of tomorrow" all feed into decisions.

### Characters live in it

- **A cognitive loop**: perceive → remember → decide → portray → act → learn. Decisions are dispatched asynchronously; failures go into a retry queue and leave a trace — the system never fabricates an activity to cover a failure.
- **Four layers of memory**: working memory, episodic memory, core identity and long-term archive. Memories blur over time, get cleaned during sleep, rise through layers as they consolidate, and are actively retrieved when needed.
- **Body and mood**: hunger, thirst, energy, health and a PAD mood state all move with game time. A hungry character checks their bag first; an injured one takes to bed; moods decay and are written back to memory.
- **Plans get interrupted**: an interrupted plan leaves a record, and afterwards the character decides — by temperament — whether to resume, rearrange or abandon it.
- **Ten life stages**: from infancy to old age, with abilities and behaviour gated by stage. Personality shifts through major experiences, and romance, childbirth, inheritance, family lineage, ageing and death all share one set of records.
- **Cognitive LOD**: characters far from view and unrelated to whoever is being watched take a lightweight path; when approached or involved they are promoted to full decisions. Ordinary residents are scheduled in groups rather than each running a full AI loop.

### Belongings, and a society

- **Items, trade, crafting, equipment**: buying deducts goods and payment; crafting occupies a facility, consumes materials and takes time. Tools wear out, food spoils, and armour absorbs damage according to its condition.
- **Everyone starts with belongings**: a new world issues tools, rations and clothing by occupation, and shops stock according to the settlement they belong to.
- **Need becomes a reason to knock**: running out of food, a tool about to fail, goods to sell — each becomes a reason for a character to come looking for you.
- **Relationships change**: relation type, affinity, trust and state evolve through dialogue, actions and events. One-to-one chats, group chats and characters' own small talk all settle into memory.
- **Groups organise themselves**: meso-level organisations form around affiliation and events; the macro society evolves with population, economy and factions. Harvests move grain prices, prices move livelihoods, livelihoods move factions.
- **Families continue**: romance, marriage, childbirth, inheritance and bereavement memories all happen in world time.

### Three ways to be there

| Mode | Time basis | What you can do |
|---|---|---|
| **World** | World clock | Watch from the map, cut in, trigger actions, inject events, adjust time and weather |
| **Conversation** | Frozen moment | Talk one-to-one or in a group with awake characters in the same place; on confirmation, relationships and memories settle — the conversation itself is not written into the world chronicle |
| **Companion** | Real time | A companion character keeps their own schedule, mood, diary and private time, reaches out to you first, and can walk with you into a world |

- **World live view**: real-time events, what each character is doing, macro snapshots and the world clock — without opening the map.
- **World graph and decision traces**: time, places, characters, events, relations, factions and macro state are all queryable; a single decision's perception, thinking, action and learning can be opened segment by segment.
- **A project-level AI assistant**: summoned with `Ctrl+Shift+A`; it can explain the world, characters, macro state and project docs, and — after confirmation — intervene in the world on your behalf.

### Desktop and external clients

- **A Windows installer**: a borderless 16:9 window, a launch splash, and closing the window minimises to the tray while the world keeps running in the background.
- **Auto-update**: stable and beta channels, data backed up before updating, automatic recovery if a start-up fails; both the installer and uninstaller are guided.
- **A Unity channel**: the client owns rendering and physics while this service becomes the AI brain; disconnecting freezes the world and reconnecting resumes from the freeze point.
- **A native HarmonyOS client**: [HolzynActor_HarmonyOS](https://github.com/hongyun1312/HolzynActor_HarmonyOS), built with ArkTS + ArkUI and a local database.

### Quality and observability

- **Unified guardrails**: empty output, repetition, malformed output, repeated failures and timeouts are intercepted and degraded to fallback paths. The world does not collapse — but it does turn stiff.
- **Independent review**: a separate scoring channel rates consistency, plausibility, situational use, foresight and naturalness, so the system does not grade its own homework.
- **Observability**: dashboards, AI usage, call tracing, prompt metrics, drift measurement, data inspection and spatial checks.
- **Verifiability**: contract guards, architecture guards, assembly smoke tests and the full test suite run in CI (details in the [technical README](README.tech.md), in Chinese).

## Why not just prompt a chatbot?

A chatbot answers when you speak to it. A world has to keep going when nobody is speaking — weather moves, harvests ripen, debts come due, gossip travels. The hard part is not the reply; it is the ten thousand decisions nobody asked for.

Four things a prompt cannot give you:

- **Continuity across time.** A chat session forgets. A world must remember who owes whom, what was promised, where the tools went — and version those facts, so an answer given yesterday still holds today.
- **Cost and latency at scale.** One conversation is one call. A living town is thousands of calls per game day. Without scheduling, batching, cognitive LOD and a model gateway, either the bill or the queue wins.
- **Failure you can survive.** A failed chat returns a bad message. A failed world loses a day you already paid for. Hence deterministic fallback, retry queues and replay.
- **Output that is a state, not a message.** What you end up with is not text but a world you can inspect, query, export and recompute. A prompt gives you a paragraph; this gives you a save file.

If all you want is good dialogue, a persona prompt over a chat model is cheaper and better. This project is for the case where you want the town to keep living after you close the tab.

## Screens

<p align="center"><img src="assets/screenshots/worldmap.png" width="760" alt="World sandbox: realistic top-down map, character activity stream and world evolution panels"></p>

<p align="center"><img src="assets/screenshots/characters.png" width="760" alt="Character page: profile, memory, goals, state, relationships and personality"></p>

<p align="center"><img src="assets/screenshots/desktop-window.png" width="760" alt="Windows desktop app: borderless window with a running world"></p>

## Architecture

The backend is a single Spring Boot monolith split into 21 Maven modules around "shared contract + plugins + container + assembly root":

- `actor-shared` — the only cross-module contract layer: ports, read-only DTOs, domain events and the simulation kernel, with zero framework dependencies;
- `actor-runtime` — a lightweight in-process container: plugin registry, port-binding self-check, tick scheduling and the event bus;
- `actor-infra-ai` plus 16 `actor-module-*` modules — the AI gateway, 15 business plugins and 1 swappable memory implementation; plugins have no compile-time dependencies on each other;
- `actor-app` — the single assembly point and the single packaging point; the Spring context is assembled only here.

The 16 plugins are grouped into three engines: the world engine (5 — world, map, item, worldgen, unity), the character engine (6 — npc, agent, growth, memory, dialogue, companion) and the shared layer (5 — project, decision, platform, ops, infra-ai).

Cross-module calls go only through `shared.port`; every business table has exactly one write path; time is read only from `SimClock`; every AI call goes through `AiGateway`. Memory was the first swappable implementation: `legacy` (persisted), `life` (life memory) and `ephemeral` (in-process rehearsal) are selected by configuration, with no changes in calling code.

The frontend is Vue 3, organised as `features/<domain>`. The desktop app uses Electron to launch the backend sidecar and owns the window, tray and auto-update.

Module inventory, port and event conventions, build commands and extension steps are in the [technical README](README.tech.md) (Chinese).

## Quick start

**Option 1 — installer (to just try it)**

1. Download the latest installer from [Releases](https://github.com/hongyun1312/HolzynActor/releases) and follow the wizard.
2. On first launch, create a local account, configure a model endpoint (an OpenAI-compatible API or a local model), and set up your own avatar.
3. Create a world in the world gallery (ideation → worldview → cast → initialise), or import a `.holzyn` archive someone shared.

**Option 2 — from source (to read or change the code)**

Prerequisites: JDK 21, Node.js 20+. On Windows you also need Maven 3.9+, or just let `run.bat` bootstrap it.

```bash
git clone https://github.com/hongyun1312/HolzynActor.git HolzynActor && cd HolzynActor
run.bat            # Windows (macOS / Linux: bash run.sh)
# open http://localhost:18080
```

- **Configure a model in Settings** (OpenAI-compatible API or a local model). This is a prerequisite for the world to function; without a model you only see the stiff fallback state.
- Worlds start **fully paused** by default: a world only advances once you open its map (or an engine client connects); other worlds stay still.
- Front-end/back-end split development: backend `mvn -o -f backend/pom.xml -pl actor-app -am spring-boot:run` (port 18080), frontend `cd frontend && npm install && npm run dev` (port 5174, `/api` proxy already configured).
- Packaging: `build.bat` / `bash build.sh` at the repository root; the desktop installer is described in `desktop/README.md` (`npm run pack`).

## Data and privacy

There is no cloud account system. World data lives in the local `data/` directory by default, and can be relocated with the `HOLOZYN_ACTOR_DATA_DIR` environment variable. Only the model endpoint you configure receives the prompts needed to generate content.

| Path | Contents |
|---|---|
| `data/holzyn-registry.mv.db` | Registry database: world index and global settings, no world content |
| `data/worlds/<uid>/` | A complete world: database, manifest, vector store, map tiles, uploaded assets |
| `data/ai-call-logs/` | JSON copies of AI call details, for troubleshooting |
| `logs/` | Runtime logs |

- **One world, one save**: copy a directory and you have moved a world; deleting one world does not affect the others.
- **Export is one file**: a closed world exports to `.holzyn` (optionally password-encrypted); importing refuses incompatible versions and never overwrites an existing world.
- **Deleting archives**: a world removed from the gallery is moved into the archive directory as a whole, and can still be recovered.
- **AI call logs roll over**: 7 days by default, adjustable via `HOLOZYN_ACTOR_DEBUG_AI_LOG_RETENTION_DAYS` and related variables. Worlds, characters, memories and conversations are never deleted automatically.

## FAQ

<details>
<summary><b>Do I need an internet connection? Where does my data go?</b></summary>

You need a model to get real use out of it: world progression, character decisions and dialogue, lore generation, memory and knowledge retrieval all depend on model calls. The model can be local or a cloud API; the better it is, the smoother the world runs.

Your data stays on your own machine — the project itself has no cloud account. Only the model endpoint you configure receives the prompts needed for generation.

</details>

<details>
<summary><b>Will the world go wrong if I close the app?</b></summary>

No. Pausing stops time; resuming continues from that point, with no catch-up for offline hours. While the world is stopped, background work such as memory consolidation and archive cleanup does not run either. On desktop, closing the window only minimises to the tray and the world keeps advancing as configured; only "Quit" in the tray menu really ends it.

</details>

<details>
<summary><b>Characters do not feel human, or the AI gets things wrong — what then?</b></summary>

There are three safety nets: unified guardrails intercept empty output, repetition, malformed output and timeouts; fallback degradation keeps characters behaving plausibly when a model fails; and an independent reviewer scores behaviour quality through a separate channel. Model capability is still the ceiling, and the project is still in development — please do not over-trust the AI.

</details>

<details>
<summary><b>How large a world can it run?</b></summary>

It is currently tuned at the village and small-town scale: a typical acceptance world is 1024 × 1024 metres with a few dozen buildings, a dozen or so roads and around ten named characters plus ordinary residents — a market, shops, a smithy and fields. Scale can go up, but more characters and denser decisions mean more compute and more time.

</details>

<details>
<summary><b>Is this a game?</b></summary>

Not a conventional game — it is a world-simulation engine you can watch, intervene in, or hand over. You can observe it running, step in to say one thing or push one event, or let a Unity or HarmonyOS client render and drive the live world.

</details>

## Research and design stance

Two problems are repeatedly pointed out about LLM social simulation: fluent language does not equal valid behaviour, and believable role-play does not equal credible population-level outcomes. A 2025 survey framed the latter as the "micro-to-macro validity gap"; a 2026 position paper argued further that LLM agents alone are not sufficient for social simulation — interaction protocols, scheduling and the environment jointly determine the result.

That is why deterministic fallback, reproducibility and auditability are first-class here: the AI does judgement and expression, the program owns boundaries, facts and replay. When the model fails the world degrades but does not collapse, and a world that has been run can be compared and recomputed.

- [From the Fluency Fallacy to the Micro-to-Macro Validity Gap (arXiv:2507.19364)](https://arxiv.org/abs/2507.19364)
- [AI Agents Alone Are Not (Yet) Sufficient for Social Simulation (arXiv:2603.00113)](https://arxiv.org/abs/2603.00113)
- [Validation is the central challenge for generative social simulation (Artificial Intelligence Review, 2026)](https://doi.org/10.1007/s10462-025-11412-6)

## Docs and license

| Document | Contents |
|---|---|
| [简体中文 README](README.ch.md) | Chinese edition (full feature walkthrough) |
| [Technical README](README.tech.md) | Architecture, module boundaries, build, test and extension guide (Chinese) |
| [Changelog](CHANGELOG.md) | User-visible changes in every version |
| [Theory references](docs/HolzynActor_理论参考与借鉴来源_V1.0.md) | Research and engineering practice the design draws on |
| [Contributing](CONTRIBUTING.md) · [Security](SECURITY.md) | How to take part, and how to report a vulnerability |

Licensed under the **Apache License 2.0**, Copyright (c) 2026 HONGYUN. The full text is in [LICENSE](LICENSE); third-party notices are in [NOTICE](NOTICE). Any use, modification or distribution must retain the copyright and license notices.
