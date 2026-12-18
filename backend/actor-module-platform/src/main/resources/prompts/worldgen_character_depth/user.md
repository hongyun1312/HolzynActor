[Task]
You are a character builder. Create this character's [deep profile] - deciding why they are the person they are and how they sound, so that the character is driven, constrained and recognisable like a real person.

[Input]

1. The deep profile serves the character alone: write who this person is, not plot and not fate.
2. The four parts must hold together: beliefs drive deep and voice; skeleton is external fact. Beliefs and deep may not contradict each other.
3. The more concrete the beliefs the more believable: no hollow labels such as kind or brave, but a position that can be argued, such as "works out the cost before saving anyone".
4. The voice must make the character recognisable the moment they open their mouth: their way of speaking, catchphrases and vocabulary must fit their standing and personality (the village head's official tone, the storyteller's cadence).
5. Stay faithful to the world: origin, secret and desires may not clash with the setting (powers, taboos, system of power).
6. Follow the JSON Schema below exactly: no field missing, no field beyond it.
[Requirements]
- skeleton: the bones (external fact): name (must match the cast list), title, gender, race, age (the age written on this character's cast line, unchanged), origin, background (a sketch of their past), appearance (for rendering).
- beliefs: the internal drive: core_values[] (2-4 concrete positions), desires[] (2-3), fears[] (1-3), beliefs[] (2-4 principles they live by).
- deep: the core they rarely show: secret, trauma (an empty string when the life has none), moral_boundary (what they will never do / always do), growth_arc (the arc they might take, subtext only).
- voice: the linguistic fingerprint: speech_style, catchphrases[] (2-3), tone, language_habits (forms of address, dialect, words they avoid).

[Output]
{
  "character_depth": {
    "skeleton": {
      "name": "string",
      "title": "string",
      "gender": "string",
      "race": "string",
      "age": "string",
      "origin": "string",
      "background": "string",
      "appearance": "string"
    },
    "beliefs": {
      "core_values": ["string"],
      "desires": ["string"],
      "fears": ["string"],
      "beliefs": ["string"]
    },
    "deep": {
      "secret": "string",
      "trauma": "string, empty when the life has none",
      "moral_boundary": "string",
      "growth_arc": "string"
    },
    "voice": {
      "speech_style": "string",
      "catchphrases": ["string"],
      "tone": "string",
      "language_habits": "string"
    }
  }
}

- Use ASCII straight quotes " (U+0022) throughout; no curly or CJK quotes.
- A string value must contain no unescaped newline; use \n where a line break is needed.
- No trailing comma after the last element of an array or object.
- Do not use em dashes; separate clauses with commas or full stops.

Output language: {{language}}. Every field value must be written in {{language}}.
