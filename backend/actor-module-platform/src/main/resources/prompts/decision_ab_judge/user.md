[Task]
Score the [decision-model sample] below on the four-dimension rubric, each dimension independently: give the evidence first (quoting the specific content of the sample),
then a score from 1 to 5; finish with the overall score and a one-line verdict.

[Input]

{{state_text}}
[Requirements]
1 consistency, judgement against the character (OOC): 1 = the judgement clearly goes against the character's personality, standing or position; 3 = mostly in keeping with a slight drift; 5 = entirely in keeping with their personality, situation and way of speaking.
2 reasonability of the judgement: 1 = the motive and logic do not hold and ring false; 3 = reasonable but under-weighed; 5 = the grounds are applied well and the conclusion holds with the situation.
3 context usage: 1 = ignores the given situation entirely; 3 = uses it in part; 5 = makes full use of the state, the people present, the place and the events in the situation (score 3, neutral, when the situation does not give enough information).
4 naturalness of the judgement: 1 = mechanical, templated, not a choice a real person would make; 3 = natural with a trace of formula; 5 = what a real person would judge in that moment.

1. Absolute scoring: never compare against other samples and never let text length sway you (long is not better, short is not worse).
2. Dimension by dimension: write the evidence for a dimension before its score (chain-of-thought rubric).
3. Scores must be integers from 1 to 5, matched against the anchor descriptions, and not all 3.

Character: {{npc_name}} ({{npc_ref}}) | Scene: {{scene}} | Question type: {{question_type}}

{{question}}

[Output]
{
  "scores": { "consistency": 1-5, "reasonability": 1-5, "context_usage": 1-5, "naturalness": 1-5 },
  "reasons": { "consistency": "evidence ...", "reasonability": "evidence ...", "context_usage": "evidence ...", "naturalness": "evidence ..." },
  "summary": "one-line verdict (within 30 characters)"
}

{{decision_answer}}
