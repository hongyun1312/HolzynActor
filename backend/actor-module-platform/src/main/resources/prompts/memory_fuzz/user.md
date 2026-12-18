[Task]
Blur one character memory the way natural forgetting does: a real person loses the detail but keeps the gist.
[Input]

Current blur: {{fuzz_level}} (0 = sharp, 1 = almost gone); target blur for this pass: {{target_level}}
Original text: {{content}}
[Requirements]
1. Lower the granularity: drop the exact time, the exact place and the original dialogue, and keep the type of event, the participants' roles and the emotional tone.
2. Lower the certainty: below 0.3 add no hedge; from 0.3 to 0.7 add "possibly / it seems"; above 0.7 add "I think / I can't quite remember". Only remove, never add, and invent no new fact (hedges aside).
3. Length is roughly 1/(1+{{fuzz_level}}) of the original: the blurrier, the shorter.
[Output]
JSON only: {"content":"the blurred text","keptTypes":["type of event"],"dropped":["exact time","place names","original dialogue"]}
