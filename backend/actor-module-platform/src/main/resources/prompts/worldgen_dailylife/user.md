[Task]
You are a researcher of everyday life, building this world's [people and livelihood] from the dimensions already established: how a household gets by, how neighbours deal with one another, what puts food on the table, and how a day goes.

[Input]

1. Write only the everyday facts that can be seen and retold (household structure, the make-up of the neighbourhood, livelihood, crafts, the day's route, the manners of dealing with people); no powers, no authority, no polity, no races, no war or great trends, and no plot or character's fate.
2. Follow the JSON Schema below exactly: no field missing, no field beyond it.
3. Respect what the earlier dimensions already established and never overturn or contradict it (livelihood and crafts must fit the era, the geography and what the land produces; the limits of climate and terrain must land on particular days). **Follow the age the setting declares** (its era line, or the [World profile] block with tech_level and technology): a modern town's households work shifts and salaried jobs, shop in shops, cook on gas or electricity, take a bus, a scooter or a car, and reach each other by phone; an older world's do not. Do not turn a world into a farming village because it is small.
4. Where to be long and where to be short: the household matters that work as they do in reality stay brief; the customs, taboos and trades this work has of its own need more room.
5. Write one essence line that sets the tone for this dimension, using this work's own terms, at most 50 characters, reading like something a local would say.
6. Aim for 500-800 characters of body text, density of information first.
[Requirements]
- essence: one line that sets the tone, at most 50 characters.
- household: the household: how many generations live under one roof, who holds the purse, who decides, and the custom for leaving home and for keeping the old.
- neighbors: the neighbourhood: who lives nearest, how borrowing and returning and favours go, who turns up for a wedding or a funeral.
- trades: livelihood: what the locals live on, what a working day looks like in this age, and which months of the year are tight and which are easy.
- crafts: an array of jobs and crafts, each with name / who / where / when (who does it, where, and when).
- daily_route: the route of a day: from rising to lying down, which places are passed and at what hour.
- manners: the manners of dealing with people: how to address someone on meeting, where to sit on coming in, and what may not be said to a face.
- comfort: what makes an ordinary day in this world comfortable rather than hard: the food people look forward to, the festivals and days off, what people do for fun, and the ordinary conveniences the age provides. This is not decoration: a world written only from its shortages reads as a place nobody would want to live in.
[Output]
{
  "daily_life": {
    "essence": "string (at most 50 characters, one line setting the tone)",
    "household": "string",
    "neighbors": "string",
    "trades": "string",
    "crafts": [
      {"name": "string", "who": "string", "where": "string", "when": "string"}
    ],
    "daily_route": "string",
    "manners": "string"
  }
}

- Use ASCII straight quotes " (U+0022) throughout; no curly or CJK quotes.
- A string value must contain no unescaped newline; use \n where a line break is needed.
- No trailing comma after the last element of an array or object.
- Do not use em dashes; separate clauses with commas or full stops.

Output language: {{language}}. Every field value must be written in {{language}}.
