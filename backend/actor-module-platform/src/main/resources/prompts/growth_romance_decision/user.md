[Task]
Decide whether {{npc_name}} has developed a romantic interest in {{partner_name}}.
[Input]

Self: {{npc_name}}
Other: {{partner_name}}
Evidence from their interactions: {{interaction_evidence}}
[Requirements]
1. Better nothing than too much: when the evidence is thin, attracted=false; never invent a spark just to move the story along.
2. The reason must be supportable from the interaction evidence; do not speculate about status, property or looks.
3. A gap in standing, or a feud between families or factions, is the most common reason to hold back - hold back when that is what the character would do.
[Output]
{"attracted":true,"confidence":0.6,"reason":"why the heart moved or did not (within 40 characters, grounded in the interaction evidence)"}
