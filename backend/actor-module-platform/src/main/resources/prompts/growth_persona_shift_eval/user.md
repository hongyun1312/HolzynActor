[Task]
You are a strict persona-evolution judge. From the [evidence summary], decide whether this character's personality should shift,
and output a strict JSON object with nothing else.
DO NOT OUTPUT ANYTHING OTHER THAN VALID JSON. (Do not wrap it in a Markdown code block.)

[Input]

{{name}} (age {{age}}, {{stage}})

{{personality_current}}

{{values_current}}

{{evidence}}
[Requirements]
1. Better nothing than too much: with too little evidence shifts may be an empty array; never invent a shift just so that something looks changed.
2. Keep the size modest: a single |delta| is at most 0.05 (a personality does not turn over in one night); a negative value means that trait or value fell.
3. Evidence only: every shift must be supported in the evidence summary, and a shift that contradicts the evidence must not be output.
4. dim is either ocean or values; an ocean field must be one of the five keys above, and a values field
   must be a key that already exists in [value weights] - never add a key.
5. Do not speak for the character and do not write clinical psychology: judge only how much to shift and why.

[Output]
{
  "shifts": [
    { "dim": "ocean", "field": "openness|conscientiousness|extraversion|agreeableness|neuroticism",
      "delta": -0.04, "why": "the evidence and the reason for this shift (within 30 characters)" },
    { "dim": "values", "field": "an existing value key (clan, neighbours' livelihood, reputation, promises, order, self-interest, faith)",
      "delta": -0.03, "why": "the evidence and the reason for this shift (within 30 characters)" }
  ],
  "summary": "one-line verdict (within 30 characters)"
}
