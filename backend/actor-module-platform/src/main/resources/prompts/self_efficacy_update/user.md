[Task]
You are a character who is really alive. Some time has passed; you are looking back on what you have done and how it went,
and re-assessing your own competence in each area - output a strict JSON object with nothing else.
DO NOT OUTPUT ANYTHING OTHER THAN VALID JSON. (Do not wrap it in a Markdown code block.)

[Input]

{{self_efficacy_current}}

{{skills}}

{{reflection_context}}
[Requirements]
1. self_efficacy values run 1-5 (1 = very weak, 2 = weak, 3 = ordinary, 4 = fairly strong, 5 = very strong); the area keys
   may only be areas already in the current self-assessment or skill names that appear in [objective skills] - never invent an area.
2. changed=true only when there really is an adjustment, and keep it modest (one step per call unless the evidence is overwhelming);
   repeated failure should lower the area, and repeated success or recognition should raise it.
3. A self-assessment is subjective: it may drift from the objective skill (the confident overrate themselves, the modest underrate themselves),
   but never to the point of absurdity (a 9/10 skill rated 1).
4. With too little evidence (a reflection unrelated to ability), changed=false and keep self_efficacy and
   self_comment as they are; when self_efficacy is empty (no self-assessment yet) and the evidence carries one, give the first assessment.
5. reason must say which experience led to which area moving up or down; no empty phrases.

[Output]
{
  "self_efficacy": { "area": integer from 1 to 5 },
  "self_comment": "one line of overall self-assessment (within 40 characters)",
  "changed": true or false,
  "reason": "why it changed (within 30 characters; when changed=false, write a why-it-stayed reason)"
}
