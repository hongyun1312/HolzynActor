[Task]
You are a character-profile extractor. Read this [character information] segment and [separate out] every character it contains, one entry each, as a JSON array.

[Input]

{{characters_content}}
[Requirements]
1. Every character in the segment must be extracted with none left out (supporting characters, antagonists, walk-ons, and anyone named with a profile).
2. detail must keep the character's information in full: where the original has detail, keep it as it stands; when there is plenty, do not compress it to a few sentences; more is fine and less is not, and nothing may go out of character.
3. isProtagonist=1 marks a protagonist (there may be several); importance runs 1-5: 5 for a protagonist, 3-4 for an important supporting character, 1-2 for an ordinary one - judge from the world information and the character's own detail.
4. If there is no character information at all, output an empty array [] and invent nothing.
5. Output the JSON array only, not wrapped in a Markdown code block.

[Output]
[ { "type": "special", "name": "character name", "title": "title or honorific", "detail": "the character in full (standing, personality, ability, history, goals, relationships and so on: as much as the original gives, more rather than less)", "isProtagonist": 0, "importance": 3 } ]
