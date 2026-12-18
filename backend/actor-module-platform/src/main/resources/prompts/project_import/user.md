[Task]
You are a world-setting expert. Read the uploaded file content below, extract the basic [project information] and [world setting], and write a [brief first draft] (100-200 characters) for each of the five detailed fields. Output a strict JSON object.

[Input]

{{files_content}}
[Requirements]
1. Extract strictly from the file; where the content is thin, infer sensibly and never contradict it.
2. The five detailed fields get a brief first draft only (100-200 characters); each is deepened separately later to 1000 characters or more.

[Output]
{
  "project": { "name": "project name (worked out from the content or the file name)", "summary": "project summary (within 100 characters)" },
  "worldSetting": {
    "name": "name of the world",
    "genre": "genre",
    "era": "era",
    "geography": "geography and map (brief draft, 100-200 characters)",
    "factions": "powers and factions (brief draft, 100-200 characters)",
    "magicSystem": "system of rules (brief draft, 100-200 characters)",
    "culture": "culture and customs (brief draft, 100-200 characters)",
    "history": "historical background (brief draft, 100-200 characters)",
    "freeText": "the setting at length as free text (the drafts above rolled into one, within 500 characters)"
  }
}
