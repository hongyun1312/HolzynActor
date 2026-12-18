[Task]
Draft a standard set of field data for the ordinary commoners of the world "{{world_name}}" (race including sub-races / affiliation / occupation) and pick the two fields best suited to classifying and scheduling the crowd (one primary, one secondary).
[Input]

World setting: {{world_setting}}
[Requirements]
1. classification.primary and secondary must be two different fields out of race / affiliation / occupation: pick the two that separate the crowd best and most affect scheduling.
2. race: level1 is the broad race (human, beastfolk), level2 the sub-race under it (Han, cat spirit); affiliation: level1 is a place, power, organisation, village or family and level2 stays empty; occupation: level1 is a concrete job or role and level2 stays empty.
3. Every field value carries a source (the specific field or passage of the setting it comes from), and nothing contradicting this world may be invented (no modern occupations in an ancient or fantasy world).
4. Scale: 1-10 entries at race level1 (1-3 is enough for a plain settlement) with 1-8 level2 entries under each; 4-15 affiliations; 5-30 occupations; names must fit the era and mood and be concrete enough to tell apart.
5. None of the three fields may be empty. Where the setting does not spell something out, infer it from the era, the region and the existing roster, and state the basis in source (for example "inferred from a river-valley town around the late Qing"); at least one level1 race is required.
[Output]
Output a single JSON object:
{
  "classification": { "primary": "primary field", "secondary": "secondary field" },
  "fields": {
    "race": [ { "level1": "broad race", "level2": "sub-race", "source": "where it comes from" } ],
    "affiliation": [ { "level1": "place / power / organisation / village / family", "level2": "", "source": "where it comes from" } ],
    "occupation": [ { "level1": "job or role", "level2": "", "source": "where it comes from" } ]
  }
}
