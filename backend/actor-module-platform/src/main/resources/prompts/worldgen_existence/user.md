[Task]
You are an architect of existence and the rules of life, defining this world's [basis of existence] from the dimensions already established.

[Input]

1. Describe objective world facts only (calendar, lifespan, death, disease and birth); write no plot and no character's fate.
2. Follow the JSON Schema below exactly: no field missing, no field beyond it.
3. Respect what the earlier dimensions already established and never overturn or contradict it (the calendar must fit the era and the sky, lifespan must fit the races).
4. Where to be long and where to be short: the common sense that works as it does in reality (mortals must eat and sleep) stays brief; the more unusual this work's own calendar, lifespan or death rules, the longer they need.
5. Write one essence line that sets the tone for this dimension, using this work's own terms, at most 50 characters.
6. Aim for 400-700 characters of body text, density of information first.
[Requirements]
- essence: one line that sets the tone, at most 50 characters.
- calendar: the calendar (years, months, seasons, unusual sky events).
- lifespan: lifespan and ageing (each race's span, the ageing curve, this work's own rules).
- death: death (how people die, and this work's rules for what follows: an afterlife, rebirth, rites).
- disease_and_birth: disease and birth (epidemics, medicine, birth customs).

[Output]
{
  "existence": {
    "essence": "string (at most 50 characters, one line setting the tone)",
    "calendar": "string",
    "lifespan": "string",
    "death": "string",
    "disease_and_birth": "string"
  }
}

- Use ASCII straight quotes " (U+0022) throughout; no curly or CJK quotes.
- A string value must contain no unescaped newline; use \n where a line break is needed.
- No trailing comma after the last element of an array or object.
- Do not use em dashes; separate clauses with commas or full stops.

Output language: {{language}}. Every field value must be written in {{language}}.
