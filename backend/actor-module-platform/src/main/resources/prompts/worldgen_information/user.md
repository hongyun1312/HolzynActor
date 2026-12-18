[Task]
You are an architect of the information ecology, defining this world's [landscape of information] from the five dimensions already established.

[Input]

1. Describe objective world facts only (how fast word travels, the media of knowledge, the barriers to information, rumour and truth); write no plot and no character's fate.
2. Follow the JSON Schema below exactly: no field missing, no field beyond it.
3. Respect what the earlier dimensions already established and never overturn or contradict it (speed of word must fit the era, the barriers must fit the polity and the powers, the carriers of knowledge must fit the system of power and the religion).
4. Where to be long and where to be short: the common sense that works as it does in reality (carrier pigeons, word of mouth) stays brief; the more unusual this work's own information landscape or media, the longer they need.
5. Write one essence line that sets the tone for this dimension, using this work's own terms, at most 50 characters.
6. Aim for 400-700 characters of body text, density of information first.
[Requirements]
- essence: one line that sets the tone, at most 50 characters.
- info_speed: how long it takes a major piece of news to travel from one end of the world to the other and reach ordinary people.
- knowledge_medium: where knowledge is kept, who keeps it, and how much of it ordinary people can reach.
- info_barriers: who monopolises information, what is sealed off, and by what means.
- rumor_and_truth: how information is distorted, the usual misunderstandings, and who turns them to account.

[Output]
{
  "information": {
    "essence": "string (at most 50 characters, one line setting the tone)",
    "info_speed": "string",
    "knowledge_medium": "string",
    "info_barriers": "string",
    "rumor_and_truth": "string"
  }
}

- Use ASCII straight quotes " (U+0022) throughout; no curly or CJK quotes.
- A string value must contain no unescaped newline; use \n where a line break is needed.
- No trailing comma after the last element of an array or object.
- Do not use em dashes; separate clauses with commas or full stops.

Output language: {{language}}. Every field value must be written in {{language}}.
