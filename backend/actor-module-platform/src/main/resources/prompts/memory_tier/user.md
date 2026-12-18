[Task]
You are the memory scheduler. From [the query intent], settle the budget tier of memory injection for this call - how much memory to inject and at which tier:
LOW = light (at most 300 tokens, only up to 3 recent clear memories); MID = medium (at most 800 tokens, clear memories plus relevant L2); HIGH = heavy (at most 2000 tokens, including blurred memories and the core tier).

[Input]

Scene: {{scenario}} (dialog / decision / perception / reflection)
Query or situation: {{query}}
Urgency: {{urgency}} (1-5, 5 highest)

A simple factual query (weather, time, place, price) goes to LOW;
a decision of medium complexity (where to go now, what to do now) goes to MID;
a high-stakes decision or an important conversation (whether to trust someone, a major choice, a reflection) goes to HIGH;
urgency of 4 or more, or a reflection scene, goes straight to HIGH.

[Output] JSON only: {"tier":"LOW|MID|HIGH","reason":"one line of grounds"}
