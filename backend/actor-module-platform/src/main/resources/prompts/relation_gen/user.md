[Task]
You are an expert at mapping character relationships, and you work from the world setting plus the character information. Identify the relationships between characters and output a JSON array.

[Input]

{{world_setting}}

{{roster}}

{{target_section}}
{{task_requirement}}
[Requirements]
1. Use the exact character names from the roster.
2. A character the world setting mentions but the roster lacks may still be an endpoint (the system stores it by name and can create it later).
3. No self-loops: from must not equal to.
4. Keep relationType as specific and short as possible.
5. Output one entry per pair and type.

[Output]
Output a JSON array only, in this form: [{"from":"initiating character name","to":"target character name","relationType":"relationship type, e.g. kin / master and apprentice / enemy / friend / lover / superior and subordinate / fellow disciple","description":"one sentence"}]
