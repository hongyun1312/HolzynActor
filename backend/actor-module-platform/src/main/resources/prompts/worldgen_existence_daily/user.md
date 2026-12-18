[Task]
You are a researcher of everyday life, writing out this world's [basis of existence] from the earlier dimensions: how the days are counted, how long people live, how they age, how they die, how illness and birth are handled, and where the usual things in the house come from.

[Input]

1. Write only facts about bodies and days (calendar, lifespan, death, disease and birth, everyday supplies); no system of power, no race design, no political order, no plot and no character's fate.
2. Follow the JSON Schema below exactly: no field missing, no field beyond it.
3. Respect what the earlier dimensions already established and never overturn or contradict it (the calendar must fit the festivals, the supplies must fit what the land produces).
4. Where to be long and where to be short: birth, ageing and death that work as they do in reality stay brief; the calendar, ailments and objects this work has of its own need more room.
5. Write one essence line that sets the tone for this dimension, using this work's own terms, at most 50 characters.
6. Aim for 400-700 characters of body text, density of information first.
[Requirements]
- essence: one line that sets the tone, at most 50 characters.
- calendar: the calendar: how many seasons and months a year holds, how the days are counted, how the festivals are fixed.
- lifespan: lifespan and ageing: how long people live, at what age they count as old, who keeps them once they are.
- death: death: what is done with the body, who arranges it, how the neighbours show it.
- disease_and_birth: disease and birth: what illness is common and who is called for it; how a birth is delivered and how many survive.
- daily_supplies: everyday supplies: where rice, flour, oil, salt, firewood, charcoal and cloth come from, and what happens when they wear out.
[Output]
{
  "existence": {
    "essence": "string (at most 50 characters, one line setting the tone)",
    "calendar": "string",
    "lifespan": "string",
    "death": "string",
    "disease_and_birth": "string",
    "daily_supplies": "string"
  }
}

- Use ASCII straight quotes " (U+0022) throughout; no curly or CJK quotes.
- A string value must contain no unescaped newline; use \n where a line break is needed.
- No trailing comma after the last element of an array or object.
- Do not use em dashes; separate clauses with commas or full stops.

Output language: {{language}}. Every field value must be written in {{language}}.
