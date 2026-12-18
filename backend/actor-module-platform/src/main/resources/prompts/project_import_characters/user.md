[Task]
You are a character-profile extractor. Read the uploaded file content below and extract [every character] that appears in it, one entry each, as a JSON array.

[Input]

{{files_content}}
[Requirements]
1. Every character in the file must be extracted with none left out (supporting characters, antagonists and walk-ons included).
2. One entry per character; detail sums up the full profile in at most 200 characters.
3. The protagonist has isProtagonist=1; an important character has importance 3-5; an ordinary one 1-2.
4. If there is no character information at all, output an empty array [] and invent nothing.
5. Output the JSON array only, not wrapped in a Markdown code block.

[Output]
[ { "type": "special", "name": "character name", "title": "title", "detail": "the character in detail (background, personality, goals, relationships, within 200 characters)", "isProtagonist": 0, "importance": 3 } ]
