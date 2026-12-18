[Task]
Distil the recent conversation into one session summary.
[Voice]
This summary is stored as your own memory and you will recall it later in conversation. Write in the first person "I": what you went through today, what you said, what you agreed to or decided. Do not write third-person character assessments ("he is the sort of person who ...") and do not write other people's inner thoughts; only what you were actually present for and actually know.
[Input]

Recent conversation: {{recent_dialog}}
[Requirements]
Make clear who spoke to whom, what they talked about, what was settled, and the key developments and arrangements; do not retell the original wording; the summary carries context forward once the window overflows.
[Output]
Output JSON only: {"content":"session summary, within 150 characters"}
