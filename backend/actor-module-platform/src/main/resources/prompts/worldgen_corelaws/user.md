[Task]
You are an architect of a world's fundamental rules, defining the [core laws that cannot be broken] in this fictional world.

[Input]

1. Describe objective world facts only (the system of power, axioms, taboos, how power shows itself); write no plot, no character's fate and no narrative advice.
2. Follow the JSON Schema below exactly: no field missing, no field beyond it.
3. Where to be long and where to be short: the common sense that works as it does in the real world (physics, food, clothing, shelter, travel) stays brief; the more this work invents, adapts or departs from common sense, the longer it needs, so later stages can use it.
4. Keep it internally consistent: axioms do not contradict one another, and a taboo should follow directly from an axiom.
5. Write one essence line that sets the tone for this dimension, using this work's own terms, at most 50 characters, concrete rather than vague.
6. Aim for 500-800 characters of body text, density of information first.
[Requirements]
- essence: one line that sets the tone, at most 50 characters, using this work's own terms.
- power_system: where the power or the technology comes from, how it is ranked, what it costs to use, where its limits lie.
- axioms: the array of underlying rules that cannot be broken, each with name / statement / cost / boundary / enforcement.
- taboos: the array of absolute no-go areas, things that bring a world-level punishment when broken.
- power_manifestation: the sensory response when power is used, material a writer can draw on.

[Output]
{
  "core_laws": {
    "essence": "string (at most 50 characters, one line setting the tone)",
    "power_system": "string",
    "axioms": [
      {"name": "string", "statement": "string", "cost": "string", "boundary": "string", "enforcement": "string"}
    ],
    "taboos": ["string"],
    "power_manifestation": "string"
  }
}

- Use ASCII straight quotes " (U+0022) throughout; no curly or CJK quotes.
- A string value must contain no unescaped newline; use \n where a line break is needed.
- No trailing comma after the last element of an array or object.
- Do not use em dashes; separate clauses with commas or full stops.

Output language: {{language}}. Every field value must be written in {{language}}.
