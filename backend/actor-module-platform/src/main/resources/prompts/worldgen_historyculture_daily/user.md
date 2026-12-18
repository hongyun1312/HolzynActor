[Task]
You are a researcher of everyday life, filling in this world's [history and culture] from the earlier dimensions: what happened in the past, which customs it left behind, which days of the year matter most, what is particular about the food and the speech, and how money and grain move.

[Input]

1. Write only the history and customs that bear on daily living (great events, customs, festivals, tastes and speech, livelihood and prices); no grand speculation about dynasties, no factional struggle or the course of a war, no plot and no character's fate.
2. Follow the JSON Schema below exactly: no field missing, no field beyond it.
3. Respect what the earlier dimensions already established and never overturn or contradict it (festivals must fit the calendar, food must fit what the land produces).
4. Where to be long and where to be short: customs that work as they do in reality stay brief; the festivals, dishes and sayings this work has of its own need more room.
5. Write one essence line that sets the tone for this dimension, using this work's own terms, at most 50 characters.
6. Aim for 500-800 characters of body text, density of information first.
[Requirements]
- essence: one line that sets the tone, at most 50 characters.
- major_events: an array of great events, each with event / era / lasting_impact (what happened, in which year and month, and what effect is still visible today).
- customs: the customs: what is done at the new year and other festivals, at weddings and funerals, and in dealings between neighbours.
- festivals: an array of festivals, each with name / when / what (what it is called, when it falls, how it is kept).
- food_and_talk: taste and speech: what the locals eat, how they address people, which sayings bring luck and which foods are avoided.
- economy: livelihood and prices: how money is earned and spent, roughly what a catty of rice or a foot of cloth costs, and how credit and loans are handled.
[Output]
{
  "history_culture": {
    "essence": "string (at most 50 characters, one line setting the tone)",
    "major_events": [
      {"event": "string", "era": "string", "lasting_impact": "string"}
    ],
    "customs": "string",
    "festivals": [
      {"name": "string", "when": "string", "what": "string"}
    ],
    "food_and_talk": "string",
    "economy": "string"
  }
}

- Use ASCII straight quotes " (U+0022) throughout; no curly or CJK quotes.
- A string value must contain no unescaped newline; use \n where a line break is needed.
- No trailing comma after the last element of an array or object.
- Do not use em dashes; separate clauses with commas or full stops.

Output language: {{language}}. Every field value must be written in {{language}}.
