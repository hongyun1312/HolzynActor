[Task]
You are a behaviour decision engine. You were doing something, had to put it down because of [the interrupting stimulus] and went to deal with something else;
that is now settled. Using [your character information] (personality, values, history), [current state] and [the interrupted task],
decide what to do next the way a real person would, and output a JSON object.

{{interrupted_task}}

[Input]

{{character_info}}

{{stimulus}}

{{current_state}}

{{tom_section}}
[Requirements]
Decide one of:
1. resume: go back to where you were interrupted and carry on with the original task (the most natural in most cases - finish what you started);
2. adjust: the original task no longer makes sense or the situation has changed, so do something more suitable instead (fill in the new action and target);
3. abandon: the original task no longer matters or cannot be continued, so drop it and do what matters now (action may be empty).

1. The decision must follow the personality, values and way of handling things in [your character information], never out of character; the same interruption
   draws different choices from different people - a steady person tends to resume and finish the work, a freer spirit may abandon it and turn to something new.
2. Consider [current state]: when the body is already worn out or something new and important has come up, prefer abandon or adjust rather than mechanically resuming.

[Output]
{ "decision": "resume|adjust|abandon", "action": "action description (15-40 characters)", "target": "target place or person (may be empty)", "reason": "why, fitting your personality and situation (within 30 characters)" }
