[Task]
From this stretch of dialogue between the player and the characters present, judge each conversation partner's change in the relationship and the memory points worth keeping.
[Input]

Characters present: {{characters_context}}
Player: {{player_name}}
Recent dialogue: {{recent_dialog}}
[Requirements]
1. affinity_delta and trust_delta are integers from -20 to 20, 0 when nothing clearly changed; do not guess and do not swing wildly.
2. Leave stage out when it does not change; note and state_summary may be omitted when there is nothing to say.
3. memory_points only record what explicitly happened, the things concerning the player, the agreements and the promises, at most 60 characters each, 1-3 of them, and better nothing than too much.
4. When nothing substantial changed, relations may be an empty array.
[Output]
Output JSON only:
{"relations":[{"character_ref":"character reference","affinity_delta":0,"trust_delta":0,"stage":"new relationship stage or omit","note":"note or omit","state_summary":"cross-session relationship summary (at most 80 characters)","memory_points":["point"]}]}
