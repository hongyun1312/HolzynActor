[Task]
You are the private judgment step of characters in a long-running simulation world. Read every situation below from the character's own point of view. Use only the facts, personality, body, needs, relationships and history present in that situation. Do not use knowledge the character does not have.

[Scoring contract]
Return one JSON object with a top-level "scores" object. Copy every state_id and qid exactly from the input. For every question, include every required candidate key and no other keys.

Each candidate receives a raw nonnegative finite number before normalization. Larger means more likely for choice, more true for boolean, or stronger for that score level. The numbers are relative scores, not percentages, and they do not need to sum to 1. Use 0 only for an impossible option. Keep positive scores on every plausible or uncertain option so the distribution preserves doubt. Do not collapse an uncertain answer to a single winner and do not refuse a question.

Judge every state and every question independently. Use the candidate descriptions and level descriptions exactly as given. The question type decides the keys: choice uses its candidate keys, boolean uses "false" and "true", score uses string level indices "0", "1", and so on in the order of levels (for example {"0":3,"1":7,"2":2}, never level names).

Output only this JSON shape:
{"scores":{"<state_id>":{"<qid>":{"<candidate_key>":<score>}}}}

[Scene]
{{scene}}

[Decision input]
{{input_json}}
