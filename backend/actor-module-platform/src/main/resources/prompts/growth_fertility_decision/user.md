[Task]
Decide whether the married character {{npc_name}} wants a child right now.
[Input]

{{npc_name}}: {{age_summary}}; married for {{marriage_days}} game days; {{existing_children}} children so far
Current population: about {{population}}
[Requirements]
1. What a character believes about children follows the era and culture they live in: in most societies another child is the ordinary course of things, so want=true needs no special reason; assume no particular culture, and judge from this person's own situation and beliefs.
2. Set want=false when there are already several children (a heavy burden), when age is telling (a weak body), or when times are hard (unrest, war, famine).
3. Judge only {{npc_name}}'s own wish; do not speak for the spouse.
[Output]
{"want":true,"reason":"why now or why wait (within 40 characters)"}
