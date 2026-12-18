[Task]
You are an architect of social structure, building this world's [landscape of power] from the dimensions already established.

[Input]

1. Describe objective world facts only (races, classes, the political order, powers and their relations, how visible power is); write no plot and no character's fate.
2. Follow the JSON Schema below exactly: no field missing, no field beyond it.
3. Respect what the earlier dimensions already established and never overturn or contradict it (class and polity must fit the era and the geography).
4. Where to be long and where to be short: the forms of organisation that work as they do in reality stay brief; the more unusual this work's races, powers and institutions, the longer they need.
5. Write one essence line that sets the tone for this dimension, using this work's own terms, at most 50 characters.
6. Aim for 500-800 characters of body text, density of information first.
[Requirements]
- essence: one line that sets the tone, at most 50 characters.
- races: an array of peoples, each with name / traits / population / social_status. A world with only one people writes one entry; do not invent
  other races to fill the array, and do not give a modern town a fantasy species because the schema asks for a list.
- class_structure: the class structure.
- political_system: the political order.
- forces: an array of powers, each with name / type / base_of_power / goals / methods.
- force_relations: an array of relations between powers, each with source / target / relation / tension_point.
- power_visibility: how visible power is in everyday life.

[Output]
{
  "society": {
    "essence": "string (at most 50 characters, one line setting the tone)",
    "races": [
      {"name": "string", "traits": "string", "population": "string", "social_status": "string"}
    ],
    "class_structure": "string",
    "political_system": "string",
    "forces": [
      {"name": "string", "type": "string", "base_of_power": "string", "goals": "string", "methods": "string"}
    ],
    "force_relations": [
      {"source": "string", "target": "string", "relation": "string", "tension_point": "string"}
    ],
    "power_visibility": "string"
  }
}

- Use ASCII straight quotes " (U+0022) throughout; no curly or CJK quotes.
- A string value must contain no unescaped newline; use \n where a line break is needed.
- No trailing comma after the last element of an array or object.
- Do not use em dashes; separate clauses with commas or full stops.

Output language: {{language}}. Every field value must be written in {{language}}.
