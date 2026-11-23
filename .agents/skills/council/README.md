# Gemini Council Skill for Google Antigravity

An implementation of the **Council Deliberation Pattern** adapted specifically for **Google Antigravity** and powered entirely by **Gemini models** with **zero external API keys**.

---

## What It Does

When facing high-stakes architectural choices, migration decisions, or tricky bug investigations, this skill convenes a council of 4 independent Gemini subagents:

1. **The Architect:** Focuses on modular design, clean separation, and long-term maintainability.
2. **The Skeptic:** Adversarially probes for edge cases, performance bottlenecks, and hidden assumptions.
3. **The Pragmatist:** Identifies the simplest, fastest path to production value, cutting unnecessary fluff.
4. **The Researcher:** Brings in established best practices, proven libraries, and verified industry standards.

---

## Deliberation Flow

```text
User Question / Code Problem
           │
           ▼
┌────────────────────────────────────────────────────────┐
│  Phase 1: Parallel Independent Opinions (Gemini)      │
│  - Isolated context (zero anchoring bias)              │
│  - Workspace & repo-aware (inspects project files)     │
└────────────────────────────────────────────────────────┘
           │
           ▼
┌────────────────────────────────────────────────────────┐
│  Phase 2: Blind Anonymized Peer Review                 │
│  - Personas stripped (Response A, B, C, D)             │
│  - Cross-critique & rank ordering                      │
└────────────────────────────────────────────────────────┘
           │
           ▼
┌────────────────────────────────────────────────────────┐
│  Phase 3: Chairman Synthesis                           │
│  - Aggregated rank scorecard                           │
│  - Consensus & dissent analysis                        │
│  - Actionable plan with inline attribution             │
└────────────────────────────────────────────────────────┘
```

---

## How to Trigger

You can invoke the council simply by asking in the chat:
* *"Consult the council on whether we should migrate SQLite to PostgreSQL."*
* *"Ask the council to review our Docker and Cloudflare setup."*
* *"Run the council on this architecture dilemma: [question]"*
* *"Gemini council: [question]"*

---

## Files in This Skill

* [`SKILL.md`](./SKILL.md): Agent instruction manual and triggers.
* [`scripts/council_workflow.py`](./scripts/council_workflow.py): Native Antigravity Python workflow handling parallel execution and peer review.
