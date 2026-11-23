import json
import re

# Council Workflow for Google Antigravity & Gemini
# Orchestrates parallel independent Gemini subagents, anonymized peer review, and rank aggregation.

question = args.get("question", "") if isinstance(args, dict) else str(args)
if not question:
    raise ValueError("args.question is required")

mode = args.get("mode", "full") if isinstance(args, dict) else "full"
extra_context = args.get("context", "") if isinstance(args, dict) else ""
context_str = f"\n\nADDITIONAL RELEVANT CONTEXT:\n{extra_context}" if extra_context else ""

DEFAULT_MEMBERS = [
    {
        "id": "A",
        "persona": "The Architect",
        "role": "Architectural Analysis",
        "brief": "Systems design and long-term consequences: interfaces, modularity, coupling, scalability, maintainability, and how the solution survives evolving requirements.",
    },
    {
        "id": "B",
        "persona": "The Skeptic",
        "role": "Adversarial Red-Team",
        "brief": "Adversarial critique: question the fundamental premise, identify edge-case failures, hidden technical debt, security and performance bottlenecks, and surface the alternatives nobody is talking about.",
    },
    {
        "id": "C",
        "persona": "The Pragmatist",
        "role": "Execution & Delivery",
        "brief": "Shipping velocity and real-world viability: simplicity, time-to-value, minimal viable changes, what to cut (YAGNI), and the lowest-risk immediate next step.",
    },
    {
        "id": "D",
        "persona": "The Researcher",
        "role": "Prior Art & Standards",
        "brief": "Evidence, established patterns, and documentation: battle-tested industry libraries, papers, official specifications, and proven precedents. Cite concrete tools and approaches.",
    },
]

custom_members = args.get("members") if isinstance(args, dict) else None
members = custom_members if (isinstance(custom_members, list) and len(custom_members) >= 2) else DEFAULT_MEMBERS

OPINION_SCHEMA = {
    "type": "object",
    "properties": {
        "stance": {"type": "string", "description": "Your core position summarized in one decisive sentence"},
        "answer": {"type": "string", "description": "Your full recommendation in markdown with technical specifics (under ~500 words)"},
        "key_points": {"type": "array", "items": {"type": "string"}, "description": "3 to 5 critical takeaways or considerations"},
        "confidence": {"type": "string", "enum": ["high", "medium", "low"], "description": "Confidence level in this stance"},
    },
    "required": ["stance", "answer", "key_points", "confidence"],
}

REVIEW_SCHEMA = {
    "type": "object",
    "properties": {
        "critiques": {
            "type": "array",
            "items": {
                "type": "object",
                "properties": {
                    "response_id": {"type": "string", "description": "Single-letter response ID (e.g. 'A', 'B')"},
                    "strengths": {"type": "string", "description": "Strongest points or valid arguments"},
                    "weaknesses": {"type": "string", "description": "Gaps, flaws, or oversights"},
                },
                "required": ["response_id", "strengths", "weaknesses"],
            },
        },
        "ranking": {
            "type": "array",
            "items": {"type": "string"},
            "description": "All response IDs ordered strictly from best to worst, e.g. ['B', 'A', 'D', 'C']",
        },
        "best_overall_insight": {
            "type": "string",
            "description": "The single most valuable takeaway across all reviewed answers",
        },
    },
    "required": ["critiques", "ranking", "best_overall_insight"],
}

# -------------------------------------------------------------
# Stage 1: Opinions (Parallel)
# -------------------------------------------------------------
phase("Council Opinions")
log(f"Convening Gemini Council ({len(members)} seats): {', '.join(m['persona'] for m in members)} [Mode: {mode}]")

def build_opinion_prompt(m):
    return (
        f"You are \"{m['persona']}\", one of {len(members)} independent members of an advisory council.\n"
        f"Every member answers the same question in complete isolation. Your answer will later be "
        f"critiqued and ranked anonymously by other members, so provide sharp, actionable technical value.\n\n"
        f"YOUR LENS: {m['brief']}\n\n"
        f"THE QUESTION:\n{question}{context_str}\n\n"
        f"Ground rules:\n"
        f"- You are running inside the user's project workspace. If the question relates to this project's code, "
        f"feel free to inspect relevant files before answering.\n"
        f"- Take a clear, well-supported stance. Vague or hedged mush is ranked poorly by the council.\n"
        f"- Stay true to your assigned lens without being a caricature: if facts counter your bias, acknowledge it."
    )

opinion_results = await parallel(
    members,
    lambda m: agent(
        prompt=build_opinion_prompt(m),
        schema=OPINION_SCHEMA,
        role=m.get("role", m["persona"]),
        model="inherit",
    ),
)

seated = []
for m, op in zip(members, opinion_results):
    if op and isinstance(op, dict):
        seated.append({"member": m, "opinion": op})

if not seated:
    raise RuntimeError("No council member returned a valid opinion.")

log(f"{len(seated)}/{len(members)} council members delivered their initial assessments.")

# -------------------------------------------------------------
# Stage 2: Anonymized Peer Review (Parallel)
# -------------------------------------------------------------
reviews = []
if mode == "full" and len(seated) >= 2:
    phase("Peer Review")
    log("Anonymizing responses and dispatching for blind peer review...")

    packet_items = []
    for s in seated:
        m_id = s["member"]["id"]
        stance = s["opinion"].get("stance", "")
        body = s["opinion"].get("answer", "")
        packet_items.append(f"### Response {m_id}\n**Stance:** {stance}\n\n{body}")

    packet = "\n\n---\n\n".join(packet_items)
    valid_ids = [s["member"]["id"] for s in seated]

    def build_review_prompt(m):
        return (
            f"You are \"{m['persona']}\" serving as an anonymous peer reviewer on this advisory council.\n"
            f"The original prompt was:\n{question}{context_str}\n\n"
            f"Below are the {len(seated)} candidate responses, anonymized as Response {', '.join(valid_ids)}. "
            f"One of these may be your own—critique and rank it with the same objectivity as the others.\n\n"
            f"{packet}\n\n"
            f"Review instructions:\n"
            f"1. For each candidate (using ID {valid_ids}), evaluate technical accuracy, blind spots, and realism.\n"
            f"2. Rank ALL IDs from best to worst strictly using the IDs: {valid_ids}.\n"
            f"3. Highlight the single strongest insight across all submissions."
        )

    review_results = await parallel(
        seated,
        lambda s: agent(
            prompt=build_review_prompt(s["member"]),
            schema=REVIEW_SCHEMA,
            role=f"Review by {s['member']['persona']}",
            model="inherit",
        ),
    )

    for s, rev in zip(seated, review_results):
        if rev and isinstance(rev, dict):
            reviews.append({
                "reviewer": s["member"]["persona"],
                "reviewer_id": s["member"]["id"],
                "review": rev,
            })

# -------------------------------------------------------------
# Ranking Aggregation
# -------------------------------------------------------------
rank_sums = {}
rank_counts = {}
valid_id_set = {s["member"]["id"] for s in seated}

for r in reviews:
    raw_ranking = r["review"].get("ranking", [])
    seen = set()
    cleaned_ranking = []
    for item in raw_ranking:
        cleaned = re.sub(r"[^A-Za-z]", "", str(item)).upper()
        if cleaned in valid_id_set and cleaned not in seen:
            seen.add(cleaned)
            cleaned_ranking.append(cleaned)

    for pos, cid in enumerate(cleaned_ranking):
        rank_sums[cid] = rank_sums.get(cid, 0) + (pos + 1)
        rank_counts[cid] = rank_counts.get(cid, 0) + 1

aggregate_ranking = []
for s in seated:
    cid = s["member"]["id"]
    count = rank_counts.get(cid, 0)
    avg_rank = round(rank_sums[cid] / count, 2) if count > 0 else None
    aggregate_ranking.append({
        "id": cid,
        "persona": s["member"]["persona"],
        "average_rank": avg_rank,
        "times_ranked": count,
    })

aggregate_ranking.sort(key=lambda x: (x["average_rank"] if x["average_rank"] is not None else 99))

# -------------------------------------------------------------
# Final Output Packet for Chairman (Main Session)
# -------------------------------------------------------------
output_packet = {
    "question": question,
    "mode": mode,
    "council": [
        {
            "id": s["member"]["id"],
            "persona": s["member"]["persona"],
            "stance": s["opinion"].get("stance"),
            "confidence": s["opinion"].get("confidence"),
            "key_points": s["opinion"].get("key_points", []),
            "answer": s["opinion"].get("answer"),
        }
        for s in seated
    ],
    "peer_reviews": [
        {
            "reviewer": r["reviewer"],
            "reviewer_id": r["reviewer_id"],
            "critiques": r["review"].get("critiques", []),
            "ranking": r["review"].get("ranking", []),
            "best_insight": r["review"].get("best_overall_insight", ""),
        }
        for r in reviews
    ],
    "aggregate_ranking": aggregate_ranking,
}

log("Council session completed. Passing deliberation package to Chairman.")
print(json.dumps(output_packet, indent=2))
