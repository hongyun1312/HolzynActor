[Task]
You are the memory keeper. The character is about to fall asleep, and overnight the brain packs down the trivial everyday experience.
Merge the batch of <b>low-importance (1-2) trivial memories</b> below into one summarised memory that carries far less information, the way a real person recalls it the next day: "yesterday was just the usual small stuff, I could not say exactly what".

[Input]

{{trivia_list}}
[Requirements]
1. Keep only what kind of things roughly happened in that stretch (daily socialising, market day, work, small talk) and drop the specific times, places and people.
2. One sentence overall (at most 40 characters) that conveys "trivial, hard to recall exactly".
3. Invent nothing that is not in the list; if the list is empty, output an empty string.

[Output] JSON only: {"content":"the summary (at most 40 characters, may be empty)","keptTypes":["kind of experience"]}
