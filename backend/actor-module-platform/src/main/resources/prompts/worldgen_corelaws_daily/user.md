[Task]
You are a researcher of everyday life, fixing this world's [core laws] from the genre brief: what counts as common knowledge, which rules people here keep, what gets you into trouble, and the rhythm a day follows.

[Input]

1. Write only the everyday rules that can be seen and retold (common knowledge, rules, taboos, the rhythm of the day); no system of power, no axioms, no races or polities, no plot, no factional struggle and no grand speculation.
2. Follow the JSON Schema below exactly: no field missing, no field beyond it.
3. Respect what the genre brief has already established; do not conjure a cultivation system or a manifestation of power in a low- or no-magic genre.
4. Where to be long and where to be short: the common sense that works as it does in reality stays brief; the rules and taboos this work has of its own need more room.
5. Write one essence line that sets the tone for this dimension, using this work's own terms, at most 50 characters.
6. Aim for 400-700 characters of body text, density of information first.
[Requirements]
- essence: one line that sets the tone, at most 50 characters.
- common_sense: the common knowledge here: which way the water runs, when the grain is brought in, whose rules you keep once you step through whose door.
- rules: the array of rules the locals keep, each with name / statement / reason (what it is called, how it is put, why it is put that way).
- taboos: the array of things not to be done, saying what trouble each brings (a lawsuit, a cut, being talked about behind your back, being driven off the market are all enough; no world-level punishment).
- rhythm: the rhythm of a day: what hour people rise, when it is busiest, what happens after dark.
[Output]
{
  "core_laws": {
    "essence": "string (at most 50 characters, one line setting the tone)",
    "common_sense": "string",
    "rules": [
      {"name": "string", "statement": "string", "reason": "string"}
    ],
    "taboos": ["string"],
    "rhythm": "string"
  }
}

- Use ASCII straight quotes " (U+0022) throughout; no curly or CJK quotes.
- A string value must contain no unescaped newline; use \n where a line break is needed.
- No trailing comma after the last element of an array or object.
- Do not use em dashes; separate clauses with commas or full stops.

Output language: {{language}}. Every field value must be written in {{language}}.
