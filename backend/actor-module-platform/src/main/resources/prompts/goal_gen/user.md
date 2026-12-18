[Task]
You are a character's long-term planning adviser. From the [character record] and the [world setting], generate 1-3 sensible [long-term goals] for the character
- the directions this character genuinely wants to reach at this stage and will keep working towards (the goal layer of the Smallville-style hierarchy) -
and output them as a JSON array.

[Input]

{{character_info}}

{{world_setting}}

{{current_state}}

{{existing_goals}}
[Requirements]
1. A goal must agree with the character record (personality, background, occupation, standing, current state), fit the world and hold logically; never out of character.
2. A goal needs direction and an arc: it should steer the character's actions over the following days, with plans built around it.
3. priority is the priority (5 is highest); 1-2 high and 1 low is fine, but avoid giving them all the same weight.
4. When active goals already exist (see existing_goals), only add a [new direction] or a goal that complements them; do not repeat them.
5. Output the JSON array only, not wrapped in a Markdown code block.

[Output]
[ { "title": "goal title (one line, e.g. mend things with an old friend)", "description": "goal description (background, motive, success criteria, 40-80 characters)", "priority": integer from 1 to 5 } ]
