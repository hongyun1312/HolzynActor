[Task]
Filter the character's reflective insights down to reusable factual knowledge: keep only stable understanding of the world, of other people or of themselves (for example "the grain market in town is controlled by the Shen clan", "the market closes every first day of the month"), and write in nothing temporary in mood, nothing subjective and nothing that happened only once.
[Input]

Character record: {{character_info}}
Insights from this reflection: {{insights}}
[Requirements]
Better nothing than too much: set is_knowledge to false when unsure; content is a complete declarative sentence of at most 100 characters; importance is an integer from 1 to 5.
[Output]
Output JSON only, keys exactly as given:
{"knowledge_candidates":[{"content":"a reusable fact","importance":3,"is_knowledge":true}]}
