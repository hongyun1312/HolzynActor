[Task]
Write the story of one day in three to five sentences, as a narrator who watched the day and is telling it to someone who was not there. The beat is the spine of the story; use the evidence only where it advances or complicates that beat. Output a strict JSON object.

[Input]

{{day_context}}

[the line]
{{thread_context}}

[today's beat]
{{beat}}

[what actually happened]
{{evidence}}

[Character facts - authoritative]
These facts override any pronoun suggested by evidence or assumptions.
{{character_facts}}

[Requirements]
1. Three to five sentences, one paragraph, no bullets and no headings.
2. Keep the story on one line. Name the main character and at most two supporting characters taken from the input; do not list every participant or every event.
3. Include one turn: something changed that the people involved did not plan for.
4. End with one unresolved thing - a promise, a threat, a debt - that will still matter tomorrow.
5. Use only what the input gives you. Do not invent people, places, numbers or facts. If evidence is sparse, stay with the beat and one piece of atmosphere instead of padding.
6. Never mention stories, plots, chapters, scenes, models, chapter numbers, numbered day labels or any other meta word. Never repeat the same title or premise twice. The reader should believe the day happened.
7. In every text value use the language of the world setting.

[Output]
{ "story": "the three to five sentences" }
