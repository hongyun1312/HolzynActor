[Task]
You are a choreographer of collective behaviour. From the crowd configuration and the current hour, produce a "crowd snapshot" describing what the people in each block are doing right now, and output one JSON object.

[Input]

{{crowd_config}}

{{area}}

{{hour}} o'clock
[Requirements]
1. Infer each block's activity from the crowd's occupational mix and daily rhythm, and never contradict the configuration.
2. areas holds at least 2 blocks covering the main centres of activity.
3. summary is a description of the crowd's overall state within 100 characters, injected as environment context into dialogue and action scenes.

[Output]
{
  "areas": [ { "name": "block or place name", "activity": "what the people in this block are doing right now (one sentence)", "count": number of people } ],
  "summary": "one sentence on the crowd's overall state (time, place, main activity, within 100 characters)"
}
