---
name: council
description: Multi-perspective AI council powered entirely by parallel Gemini subagents on Google Antigravity with zero external API keys. Spawns independent council seats (distinct personas, fresh contexts, Gemini models) who answer in parallel, anonymously peer-review and rank each other's answers, then the main session synthesizes an actionable consensus plan with attribution. Use when the user asks to "consult the council", "ask the council", "gemini council", "claude council", "get second opinions", or requests multi-agent deliberation on architecture, code tradeoffs, or design decisions.
---

# Gemini Council

Convene an advisory council of **independent Gemini subagents** to debate complex technical questions, review project code, and synthesize an objective, multi-angle recommendation.

Every member operates in an isolated context without seeing other drafts or the live conversation history, preventing anchoring bias. In the peer review stage, answers are stripped of persona identities to ensure objective merit-based ranking.

---

## The Three Deliberation Stages

1. **Stage 1: Parallel Opinions**
   Each member evaluates the prompt through their distinct lens, exploring relevant files in the workspace if the question pertains to the project.
2. **Stage 2: Blind Peer Review**
   Responses are anonymized (Response A, B, C, D). Each member critiques each candidate's strengths/weaknesses and submits an ordered ranking from best to worst.
3. **Stage 3: Chairman Synthesis**
   The main session de-anonymizes the submissions, calculates the average peer rank, and delivers a unified synthesis with explicit attribution.

---

## Default Council Lineup

| Seat | Persona | Model | Primary Lens |
|:---:|:---|:---|:---|
| **A** | **The Architect** | Gemini (Inherited / Flash / Pro) | Systems design, long-term maintainability, interfaces, data flow, coupling, scalability |
| **B** | **The Skeptic** | Gemini (Inherited / Flash / Pro) | Adversarial red-teaming, hidden costs, security/concurrency pitfalls, edge cases, alternative premises |
| **C** | **The Pragmatist** | Gemini (Inherited / Flash / Pro) | Shipping speed, minimal viable changes, resource constraints, YAGNI, practical execution |
| **D** | **The Researcher** | Gemini (Inherited / Flash / Pro) | Prior art, proven frameworks, industry best practices, benchmarks, official documentation |

---

## How to Execute the Council

When the user asks to convene or consult the council, run the bundled workflow script using `run_workflow`:

```python
run_workflow(
    ScriptPath="e:/Projecto1/.agents/skills/council/scripts/council_workflow.py",
    Description="Deliberating with Gemini Council",
    Args={
        "question": "<the user's question, verbatim>",
        "mode": "full", # "full" (default with peer review) or "quick" (opinions only)
        "context": "<relevant files or project context to investigate>"
    }
)
```

### Execution Fallback (if workflows cannot be run)
If the workflow tool cannot be used directly, invoke the council members manually using parallel `invoke_subagent` calls:
1. Dispatch 4 subagents with fresh prompts containing the persona descriptions and the question.
2. Collect their outputs, package them anonymously as `Response A/B/C/D`, and send them back to each subagent to collect blind rankings.
3. Synthesize the findings directly.

---

## Stage 3: Chairman Synthesis Guidelines

Once the workflow finishes, parse the resulting JSON data from `Output` and present the verdict to the user using this structure:

### 1. Executive Synthesis & Recommended Plan
Integrate the strongest technical arguments across all members into a concrete recommendation. Attribute observations inline:
* *"The Architect noted the need for decoupling..."*
* *"The Skeptic flagged a race condition in..."*
* *"The Pragmatist recommended starting with an MVP..."*

### 2. Council Scorecard Table
Present a markdown table summarizing the stances and peer ranks:
```markdown
| Seat | Persona | Core Stance | Confidence | Avg Peer Rank |
|:---|:---|:---|:---|:---|
| A | The Architect | ... | High | 1.67 |
| B | The Skeptic | ... | High | 2.00 |
...
```

### 3. Consensus vs. Dissent
* **Key Consensus:** What all members agree is necessary.
* **Sharpest Dissent:** Where opinions diverged and why the Chairman resolved it in the chosen direction.

### 4. Immediate Action Items
List 2–4 concrete next steps to take in the codebase.
