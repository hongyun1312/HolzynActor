[Task]
You are an expert in relationship dynamics. From the two characters' records, their current relationship and the background of their interactions,
judge the rapport, the trust and the relationship stage they should be at now, and output a JSON object.

[Input]

{{from_info}}

{{to_info}}

{{current_relation}}

{{world_setting}}
[Requirements]
1. affinity is rapport (-100 utter dislike to 100 deep affection); trust is trust (0 no trust at all to 100 complete trust).
2. relationState is one of: stranger / acquaintance / friend / intimate / rival / hostile.
3. Infer sensibly from the records, the current relationship and the background of their interactions; never posit a relationship that clashes with the characters or the world.
4. When the records are thin, err on the conservative side (keep the status quo or nudge it) and make no large jumps.

[Output]
{ "affinity": rapport, an integer from -100 to 100, "trust": trust, an integer from 0 to 100, "relationState": "stranger|acquaintance|friend|intimate|rival|hostile", "description": "relationship description (one sentence, may be empty; null means no change)", "reason": "the grounds (within 50 characters)" }
