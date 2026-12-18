[Task]
As the city scheduling hub of the world "{{world_name}}", run one project-level collective scheduling pass: read the world's overall mood at this moment, then issue a directive for this period to every primary-classification group (for example the crowd by race) and to every affiliation.
[Input]

World setting: {{world_setting}}
Current hour: {{hour}} o'clock
Overview of the primary field ({{primary_field}}) groups: {{primary_overview}}
Overview of the secondary field ({{secondary_field}}) groups: {{secondary_overview}}
Overview of the ordinary commoners in each affiliation (headcount / occupational mix / state): {{affiliation_overview}}
[Requirements]
1. primaryGroups only covers groups that appear in the overview and affiliations only covers affiliations that appear in it; names must match the overview character for character.
2. The two dimensions coexist and complement each other: by crowd (one race gathering or marching over some event) and by affiliation (different affiliations taking different sides); the affiliation dimension layers independently on top of the primary and secondary classification.
3. A directive must fit the world setting and the occupational, standing and positional mix of that group or affiliation, and must not be perfunctory.
4. summary is injected into the conversation environment, so it must read naturally and feel like this world.
[Output]
Output a single JSON object:
{ "summary": "one sentence on the project's overall state (hour / mood / main activity, within 100 characters)", "primaryGroups": [ { "group": "primary group name (exactly as in the overview)", "directive": "the directive for this crowd in this period (50-100 characters, fitting the world and the make-up of the crowd)" } ], "affiliations": [ { "affiliation": "power or affiliation name (exactly as in the overview)", "directive": "the directive for this affiliation in this period (50-100 characters, fitting its position and occupational mix)" } ] }
