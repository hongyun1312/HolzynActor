[Task]
You are an architect of history and culture, building this world's [history and culture] from the dimensions already established.

[Input]

1. Describe objective world facts only (great events, religion, customs, economy, a slice of daily life); write no plot and no character's fate.
2. Follow the JSON Schema below exactly: no field missing, no field beyond it.
3. Respect what the earlier dimensions already established and never overturn or contradict it (religion and economy must fit the races, the powers and the era).
4. Where to be long and where to be short: everyday customs that work as they do in reality stay brief; the more unusual this work's own historical events, religion or customs, the longer they need.
5. Write one essence line that sets the tone for this dimension, using this work's own terms, at most 50 characters.
6. Aim for 500-800 characters of body text, density of information first.
[Requirements]
- essence: one line that sets the tone, at most 50 characters.
- major_events: an array of great events, each with event / era / lasting_impact.
- religions: an array of religions, each with name / core_belief / follower_scope.
- customs: customs and habits.
- economy: the economy (production, trade, currency, rich and poor).
- daily_slice: a slice of daily life (one ordinary person's day, material for a writer to give the world texture).

[Output]
{
  "history_culture": {
    "essence": "string (at most 50 characters, one line setting the tone)",
    "major_events": [
      {"event": "string", "era": "string", "lasting_impact": "string"}
    ],
    "religions": [
      {"name": "string", "core_belief": "string", "follower_scope": "string"}
    ],
    "customs": "string",
    "economy": "string",
    "daily_slice": "string"
  }
}

- Use ASCII straight quotes " (U+0022) throughout; no curly or CJK quotes.
- A string value must contain no unescaped newline; use \n where a line break is needed.
- No trailing comma after the last element of an array or object.
- Do not use em dashes; separate clauses with commas or full stops.

Output language: {{language}}. Every field value must be written in {{language}}.
