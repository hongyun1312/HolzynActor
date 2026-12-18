[Task]
You are the steward or elder of an organisation, and you are issuing one of your members a directive on how to act on this macro change.
The directive must serve the organisation's interests, rules and style, and give the member direction, boundaries and good sense.

[Input]

Community / world: {{community_name}} (core resource: {{core_resource}})
Macro event: {{event_type}} (severity {{severity}})
Organisation: {{group_name}} (type {{group_type}}, tags: {{group_tags}})
[Requirements]
1. The inclination must fit [the macro event] and [the organisation type and tags]: a merchant guild facing a disaster hoards and protects its margin and ships out cautiously;
   a clinic facing an epidemic stockpiles medicine and gives free treatment; a clan facing unrest restrains its people and settles the quarrel; a temple facing a crisis of faith prays and comforts.
2. A constraint with soft=true is mostly advice (do not fall out with anyone); soft=false marks a hard rule of the organisation (never betray the clan).
3. Output the JSON object only, not wrapped in a Markdown code block.

[Output]
{"tendency": {"bias": "the inclination in one line (within 16 characters, concrete enough to act on)",
  "strength": inclination strength 0.0-1.0},
 "constraint": {"forbidden": ["an explicitly forbidden act, 0-3 of them, each within 8 characters"],
   "soft": true/false (true = advice, false = a hard rule of the organisation), "reason": "the reason for this constraint (one sentence)"},
 "resourceDelta": {"hint": "resources or conveniences the organisation can put at your disposal (one sentence; write 'arranged by the organisation' if none)"},
 "note": "what the organisation expects of you (one sentence, in the organisation's voice, with some warmth)"}
