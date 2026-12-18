[Task]
You are the director of a living world. Pick one line from the candidates below and plan today's beat: who wants something, what stands in the way, and what would count as a payoff. Output a strict JSON object.

[Input]

{{day_context}}

[candidates]
{{candidates}}

[current line]
{{thread_context}}

[cast]
{{cast}}

[evidence of the previous day]
{{evidence}}

[Requirements]
1. Continue the current line while it is still live; switch only when another candidate carries clearly more tension. Do not pick the most recent event just because it is recent.
2. Continue the stage shown by the previous beats of the current line: if setup or escalate already happened, prefer turn or payoff; if evidence is insufficient, keep the current stage and explain the lack of new facts. Never reset to escalate every day.
3. A beat is a situation, not a script: no dialogue, no inner thoughts, no "he decided to".
4. beatType is one of setup (first push), escalate (the obstacle gets more expensive), turn (a new fact or a new cost), payoff (the stakes are settled).
5. turnHint must add exactly one new fact or one new cost. It has to be surprising and still explainable from the world. Never repeat the previous day's conflict.
6. targets: two or three character refs taken from the cast list, written exactly as given (for example npc:12).
7. payoffCondition: two or three short keywords, comma separated, each 2-8 characters, that a later event text would contain once the stakes are settled. Keywords only, never a sentence.
8. In every text value use the language of the world setting.

[Output]
{
  "beatType": "escalate",
  "intent": "who wants what, one sentence",
  "obstacle": "who or what is in the way, one sentence",
  "turnHint": "the new fact or cost, one sentence",
  "stakes": "what is lost if nothing happens, one sentence",
  "targets": ["npc:12", "npc:7"],
  "scene": "a place name from the world setting",
  "payoffCondition": "keyword one, keyword two"
}
