[Participants]
{{characters_context}}
[Player] {{player_name}}
[Place] {{location}}
[Known facts] (a STATEMENT may only cite a fact_key from here; when nothing matches, write "heard tell of it" and create no new fact)
{{known_facts}}
[Recent dialogue]
{{recent_dialog}}
[Task]
1. For each participating character, judge the change in the relationship and the points worth remembering (better nothing than too much).
2. Extract the strong claims that explicitly happened this round: PROMISE (a promise, an arrangement, a loan, a hiring), STATEMENT (a statement about a known fact) or GIFT (something handed to the other person on the spot).
[Output]
Output JSON only:
{"relations":[{"character_ref":"npc:1","affinity_delta":0,"trust_delta":0,"stage":"new stage or omit","note":"note or omit","state_summary":"cross-session relationship summary (at most 80 characters)","memory_points":["what explicitly happened with the player / agreement / promise"]}],"claims":[{"claim_type":"PROMISE","speaker_ref":"npc:1","subject_ref":"npc:2","fact_key":"may be empty, the server generates it","name":"short name of the promise","state_text":"what was promised (one sentence)","visibility":"private","due_game_minutes":4320,"confidence":90}]}
Constraints:
- character_ref / speaker_ref / subject_ref must be a reference from [Participants]; never use a character name.
- affinity_delta / trust_delta are integers from -20 to 20; 0 when nothing changed.
- memory_points entries are at most 60 characters each, 1-3 of them, and only what explicitly happened.
- A STATEMENT's fact_key must be a key from [Known facts]; a PROMISE's fact_key may be left empty.
- Write GIFT only when something was really handed over in this round's dialogue: fact_key is the item name, qty the count (default 1) and subject_ref the person who took it; merely saying "I will give you one later" is a PROMISE, not a GIFT.
- At most 3 claims; output an empty array when there are none.
