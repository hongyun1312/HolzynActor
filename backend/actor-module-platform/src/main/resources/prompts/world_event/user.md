[Task]
Generate an event that happens in the current world.
[Input]

World setting: {{world_setting}}
Current situation: {{context}}
[Requirements]
The event needs a moment, a place, a course, and an effect on the characters present; stay consistent with the setting and situation, and bring in nothing from outside this world.
[Output]
Output a single JSON object:
{
  "title": "one-line title",
  "content": "event description with time, place, course and effect, within 150 characters",
  "targetCharacterIds": [ids of the characters present or affected]
}
