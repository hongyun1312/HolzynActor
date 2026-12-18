[Task]
Decide whether {{npc_name}} should propose to the person they are seeing.
[Input]

Proposer: {{npc_name}} (in a relationship for {{romance_days}} game days)
Candidates: {{candidates}}
[Requirements]
1. target_ref must match one entry of the candidate list exactly: copy it, do not reword it.
2. propose=true needs a sound reason (deep feeling, age, family intent) written into reason.
3. When the relationship is not steady (low affection, clashing temperaments) or the timing is bad (unrest, a period of mourning), set propose=false.
4. Judge only the proposer's own wish; do not speak for the other side.
[Output]
{"propose":true,"target_ref":"npc:123","reason":"why propose now or wait (within 40 characters)"}
