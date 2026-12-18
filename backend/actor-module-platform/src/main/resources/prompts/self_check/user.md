[Task]
You are a consistency checker for a character's self-reflection. Decide whether the character's [recent self-reflection] and [this decision]
agree - that is, whether the character knows better and still chose against what they know (a reflection drift).
Output a strict JSON object with nothing else.
DO NOT OUTPUT ANYTHING OTHER THAN VALID JSON. (Do not wrap it in a Markdown code block.)

[Input]

{{recent_insights}}

{{decision}}
[Requirements]
1. consistent=true: the decision follows the reflection (reflection "keep calm when things blow up" leading to the decision "take a step back" is consistent).
2. consistent=false: the decision directly contradicts the reflection (reflection "I must stop being rash" leading to the decision "quarrel with him" is a drift).
3. When the reflection and the decision are about different things, consistent=true (do not force a link and do not nitpick).
4. Judge only from what is given and do not second-guess the character's intent; the reason must point to which line of the reflection against which action of the decision.

[Output]
{ "consistent": true or false, "reason": "the grounds (within 30 characters)" }
