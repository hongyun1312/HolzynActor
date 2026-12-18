[Actor] {{actor_name}} ({{actor_ref}})
[Intent] {{intent}}
[Action] {{action}}
[Current place] {{location}}
[World time] {{game_time}}
[State] {{state}}
[Relation to the target] {{relation}}
[Known facts]
{{known_facts}}
[Carried items] {{inventory}}
[Market] {{market}}
[Craft] {{craft}}
[Worn equipment] {{wear}}
[Rule verdict so far] {{rule_hint}}

Output JSON only:
{"verdict":"SUCCESS|PARTIAL|FAIL","reasonCode":"short reason code","observedText":"one sentence of what bystanders can see","durationMinutes":0,"effects":[{"op":"relation.delta","body":{},"idempotencyKey":"may be empty"}]}
