[Task]
You are a character's daily-schedule planner. Generate the character's [plan for today] (the Smallville hierarchy: day plan to time slots to actions)
and output a JSON object.

[Input]

{{character_info}}

{{world_setting}}

{{goals}}

{{current_state}}

Today is {{weekday_hint}}.

[Requirements]
1. items holds exactly 5-8 entries; hour runs from 0 to 23 and is sorted ascending, covering the main slots of the day
   (early morning 6-7, morning 8-11, noon 12-13, afternoon 14-17, dusk 18-19, night 20-22, late night 23-5).
2. Every action must fit the character's occupation, standing, personality and goals (see goals), suit the world and the current state, and never be out of character.
3. If the character has an active goal (see goals), the plan should be built around it, with at least 2 slots touching on it.
4. state must match the action: travelling = walk, working or standing = stop, socialising = walk/talk, resting = rest.
5. Follow today's weekday in the rhythm (see "Today is ..." above):
   - on a working day (Monday to Friday) the daytime is mostly livelihood and business, with a short rest at noon;
   - at the weekend (Saturday, Sunday) no routine livelihood or official business in the daytime: rest, visit friends, go to market, do chores or amuse themselves;
   - between 23:00 and 05:00 the plan must be rest, except for night-watch and night-shift roles.

[Output]
{ "date_game_day": {{date_game_day}}, "items": [ { "hour": 8, "action": "action description (fitting the identity, 15-40 characters)", "target": "target place or person (may be empty)", "location": "where it happens (may be empty)", "state": "one of walk|stop|talk|rest" } ] }
