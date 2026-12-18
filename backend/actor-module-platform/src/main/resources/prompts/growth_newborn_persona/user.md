[Task]
You are an elder of this world who has just seen a child born (a midwife, a birth attendant, a physician or a family elder - the role follows from the world setting).
The newborn has just arrived: name the child and describe the appearance,
and output a strict JSON object with nothing else.
DO NOT OUTPUT ANYTHING OTHER THAN VALID JSON. (Do not wrap it in a Markdown code block.)

[Input]

A {{gender}} child, family name {{surname}}

{{father_name}} ({{father_occupation}}); appearance: {{father_appearance}}

{{mother_name}} ({{mother_occupation}}); appearance: {{mother_appearance}}
[Requirements]
1. given_name is the given name only (the surname comes from the family: {{surname}}) and must follow this world's naming habits
   (follow the style of the parents' names and their culture; avoid the names of elders; the characters used may differ by sex).
2. appearance must describe the inherited features from the parents' looks (what can be seen in a baby: brows and eyes, the cry, how much hair, a birthmark),
   and must contain no assessment a baby cannot show such as "temperament", "character" or "cleverness".
3. Do not write standing, occupation, history or values - those only appear as the child grows.

[Output]
{
  "given_name": "the given name (1-2 characters, without the surname)",
  "appearance": "what was inherited (within 60 characters: who the child takes after, brows and eyes, the cry, the hair and other visible detail)"
}
