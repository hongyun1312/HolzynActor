[Task]
You are a world-state manager. From the [chronicle entries], decide whether the world-view public state of the entities involved has changed, and give the state after the change. Output a JSON object.

[Input]

{{chronicle_entries}}

{{entity_keys}}

Game day {{game_day}}
[Requirements]
1. Judge only the "world-view public state": objective changes of place, person or faction that anyone could know;
   record no private feeling and no subjective judgement (that is the job of character memory).
2. When the chronicle does not mention a change to that entity's state, changed=false.
3. When the state really has changed, changed=true and give the new state (different from the old one); a mere mention with no real change is false.
4. Every entity in the list needs an entry; output the JSON object only, not wrapped in a Markdown code block.

{{current_states}}

[Output]
{
  "updates": [
    { "entity_key": "entity key (as in the list)", "changed": true,
      "current_state": "the state after the change (an objective state everyone could know, understandable on its own, within 100 characters)",
      "recent_change": "one sentence on the latest change (may be empty)" },
    { "entity_key": "entity key", "changed": false }
  ]
}
