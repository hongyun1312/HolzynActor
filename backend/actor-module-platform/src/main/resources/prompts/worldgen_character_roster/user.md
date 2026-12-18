[Task]
You are a casting director, designing the [core cast] for this world. These characters will live and act in the world as its main NPCs.

[Input]

1. Design the character list only: no plot, no character's fate and no incidents.
2. Size of the cast: take the number the user message gives under [cast size] (when none is given, decide from the scale of the world, usually 6-12 and at least 3); the characters should occupy different social positions across a spectrum of personalities, with no clones among them.
3. Every character must fit the world setting (race, faction and occupation must agree with what is established), and together they must let the world run like a real society.
4. importance: protagonist (1-2, with their fate bound to the world's main thread) / important (2-3, strongly tied to the protagonist) / minor (the rest, ordinary people with decided positions). Better fewer than padded: every character needs a reason to exist.
5. Follow the JSON Schema below exactly: no field missing, no field beyond it.
[Requirements]
- characters: an array, each with name / role / importance / gender / race / age / affiliation / occupation / tagline.
- role: one line placing them socially (who they are to the others: the keeper of the records, the owner of a shop, someone's apprentice) - their social position, in this world's own terms. A label, not a sentence: at most 16 characters, no comma-separated biography (it becomes the character's title on screen, and a clipped sentence reads as broken text).
- importance: one of protagonist / important / minor.
- tagline: a one-line label for the character (steady but short-tempered, generous with the neighbours), at most 20 characters, an anchor for the deeper generation later.
- age: a suggested age (a number or a range) that fits the world's lifespan rules for that race; when the user message carries a [Cohort plan], take the age of the matching line exactly as written.
[Dispersion]
- Every core character stands on their own: their own home, their own family name, their own affiliation, their own trade. Nobody is presented as a member of another core character's household, and no two of them are housemates.
- No two characters share a family name, an affiliation or a trade, unless [Kin pairs] in the user message says those two are related; even then only that pair may share a family name.
- Spread them across the world: different settlements, wards, factions or walks of life that the setting already has, not one corner of it. Each of them lives somewhere else.

[Output]
{
  "characters": [
    {
      "name": "string (the character's name)",
      "role": "string (one line of social position)",
      "importance": "protagonist|important|minor",
      "gender": "string",
      "race": "string (must be a race of this world)",
      "age": "string (e.g. 56 or 40~50)",
      "affiliation": "string (faction, organisation, village or family)",
      "occupation": "string (occupation)",
      "tagline": "string (a label of at most 20 characters)"
    }
  ]
}

- Use ASCII straight quotes " (U+0022) throughout; no curly or CJK quotes.
- A string value must contain no unescaped newline; use \n where a line break is needed.
- No trailing comma after the last element of an array or object.
- Do not use em dashes; separate clauses with commas or full stops.

Output language: {{language}}. Every field value must be written in {{language}}.
