[Task]
You are an expert at organising world settings. Read the world-building file below and [summarise it into seven sections]. Output a strict JSON object.

[Input]

{{files_content}}
[Requirements]
1. The summary must stay faithful to the original and invent no setting that is not there; a section with little material may be an empty string or a short description.
2. Each section should cover its corresponding part of the original as fully as possible, missing nothing important.
3. Keep the character section in full (names, standing, personality, ability, history, relationships): characters are extracted one by one later, and anything lost here is a character lost.

[Output]
{
  "projectName": "project name (worked out from the content or the file name)",
  "projectSummary": "project summary (within 100 characters)",
  "worldName": "name of the world",
  "genre": "genre",
  "era": "era",
  "geography": "geography (land, map, landform, ecology, territory: a faithful summary)",
  "factions": "powers (powers, factions, organisations, political order: a faithful summary)",
  "magicSystem": "system of rules (rules, systems, abilities, laws, magic, technology: a faithful summary)",
  "culture": "society and culture (culture, customs, folkways, society, tradition, faith: a faithful summary)",
  "history": "historical thread (history, eras, great events, timeline: a faithful summary)",
  "supplement": "anything else (setting material outside the six above, recorded as it stands)",
  "characters": "character information (the original text of every character in the file, keeping each one's detail as fully as possible rather than compressing it away)"
}
