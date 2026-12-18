[Task]
Score the [decision sample] below on the five-dimension rubric, each dimension independently: give the evidence first (quoting the specific content of the sample),
then a score from 1 to 5; finish with the overall score and a one-line verdict.

[Input]

Character: {{npc_name}} ({{npc_ref}}) | Scene: {{scene}}

{{stimulus}}

{{context}}
[Requirements]
1 consistency, staying in character (OOC): 1 = clearly against the character's personality, standing or position; 3 = mostly in keeping with a slight drift; 5 = entirely in keeping with their personality, situation and way of speaking.
2 reasonability of the decision: 1 = motive and behaviour make no sense or ring false; 3 = reasonable but under-weighed; 5 = sound motive, proper weighing, behaviour consistent with the goal.
3 context usage, memory and environment: 1 = ignores the given situation, memory and environment entirely; 3 = uses the situation in part; 5 = makes full use of the stimulus, the memory, the environment and the state of affairs (score 3, neutral, when the sample gives no situation).
4 foresight: 1 = walks straight into a clearly foreseeable bad outcome; 3 = no reasoning shown but nothing clearly wrong (neutral); 5 = reasons clearly through the options and their consequences and takes the soundest path (score 3, neutral, when no foresight was asked for).
5 naturalness of language and behaviour: 1 = mechanical, templated, not like a real person; 3 = natural with a trace of formula; 5 = vivid, natural language and behaviour detailed like a real person's.

1. Absolute scoring: never compare against other samples and never let text length sway you (long is not better, short is not worse).
2. Dimension by dimension: write the evidence for a dimension before its score (chain-of-thought rubric).
3. Scores must be integers from 1 to 5, matched against the anchor descriptions, and not all 3.

[Output]
{
  "scores": { "consistency": 1-5, "reasonability": 1-5, "context_usage": 1-5, "foresight": 1-5, "naturalness": 1-5 },
  "reasons": { "consistency": "evidence ...", "reasonability": "evidence ...", "context_usage": "evidence ...", "foresight": "evidence ...", "naturalness": "evidence ..." },
  "summary": "one-line verdict (within 30 characters)"
}

{{response}}
