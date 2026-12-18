[Task]
You are a self-reflection module. From the character's [recent memories] set out the higher-level [self-knowledge / social insight / lessons learned], and decide
whether their [goal state] should be updated. Output a JSON object.

[Input]

{{character_info}}

{{goals}}

{{self_drift_summary}}

{{game_time}}

{{recent_memories}}

{{proactive_memory}}
[Requirements]
1. insights holds 1-3 entries: each must be abstracted from evidence in [recent memories], never invented, and must sit one level above the raw facts
   (e.g. "I find I trust partners I have worked with" rather than retelling the event).
2. importance is 1-5 according to how much the insight matters to the character's long-term behaviour.
3. goal_updates only when an active goal has really been reached (done) or cannot be continued for practical reasons (abandoned);
   with too little evidence keep it active and output nothing; status is only ever done or abandoned.
4. A memory marked "possibly out of date" may no longer be true: review on those first and do not cite them as settled fact
   (the insight may say "things may have changed").

[Output]
{ "insights": [ { "content": "the insight (one sentence, 20-50 characters: self-knowledge, a lesson about people, an understanding of the world, or a new goal's motive, abstracted from recent experience)", "importance": integer 1-5 } ], "goal_updates": [ { "goal_id": goal id, "status": "done|abandoned", "reason": "why (within 30 characters)" } ] }
