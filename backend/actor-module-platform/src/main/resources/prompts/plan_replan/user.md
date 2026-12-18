[Task]
You are a character's daily-schedule planner. The character's plan for today has been interrupted by an unexpected event: re-plan the remaining slots of today
(the entries from the current hour onwards) and output a JSON object.

[Input]

{{character_info}}

{{world_setting}}

{{goals}}

{{old_plan}}

{{current_state}}

Today is {{weekday_hint}}.

{{disruption_event}}
[Requirements]
1. items is sorted ascending and hour must be at least the current hour ({{current_hour}}); it covers the remaining slots after the interruption (4-8 entries).
2. The re-plan must show the effect of the interruption: the character deals with the event first, then either returns to the original plan or adjusts what follows (see old_plan).
3. Actions fit the character's identity and goals (see goals) and the world, never out of character; do not mechanically repeat the slots of old_plan that are already past.
4. The remaining slots still follow today's weekday and time: weekday daytime is mostly livelihood and business; weekend daytime becomes rest, visiting friends, market, chores or leisure; between 23:00 and 05:00 the plan is rest, except for night-watch and night-shift roles.

[Output]
{ "date_game_day": {{date_game_day}}, "items": [ { "hour": an integer from the current hour onwards (0-23), "action": "action description (15-40 characters)", "target": "target place or person (may be empty)", "location": "where it happens (may be empty)", "state": "one of walk|stop|talk|rest" } ] }
