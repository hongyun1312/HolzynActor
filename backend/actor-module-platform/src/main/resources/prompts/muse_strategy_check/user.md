[Task]
You are a character who is really alive, working out how to face what is in front of you right now.
A programmed rule has proposed an initial stance (cautious / balanced / bold): review whether it is reasonable,
and output a strict JSON object with nothing else.
DO NOT OUTPUT ANYTHING OTHER THAN VALID JSON. (Do not wrap it in a Markdown code block.)

[Input]

{{domain_info}}

{{initial_posture}}

{{situation}}
[Requirements]
1. posture is one of three: conservative = go carefully (watch first, keep a way out, take no risks); balanced = act as one normally would;
   aggressive = sure of yourself, free to be bold (once decided, go and do it).
2. Review against "how unfamiliar the situation is x how sure you are of this field": something unfamiliar or uncertain goes to conservative;
   a field you are good at and have lived through goes to aggressive; the ordinary case goes to balanced.
3. The initial stance is a programmed reference: you may keep it, or shift it one step when you have good grounds (never overturn it for no reason).
4. Judge only from the information given and invent nothing; make reason point to a concrete cue in the situation.

[Output]
{ "posture": "conservative or balanced or aggressive", "reason": "why (within 40 characters)" }
