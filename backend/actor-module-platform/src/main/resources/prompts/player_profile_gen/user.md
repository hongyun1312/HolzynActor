[Task]
Complete a usable player profile from the user's self-introduction.
[Input]

Self-introduction: {{self_intro}}
[Requirements]
Each field is 1-2 sentences and concrete enough to picture; no vague adjectives; nothing may contradict the self-introduction.
[Output]
Output a single JSON object with exactly these keys:
{"identity":"...","background":"...","personality":"...","voice":"...","goals":"...","ability":"..."}
