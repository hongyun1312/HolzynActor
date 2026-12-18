[Task]
As the scheduler of "{{affiliation}}" in the world "{{world_name}}", use the project-level scheduling directive and the list of residents belonging to it to settle each resident's state and action for this time of day.
[Input]

Directive for this affiliation: {{directive}}
Directives for related crowds: {{group_directives}}
Current hour: {{hour}} o'clock
Residents: {{members}}
[Requirements]
1. One entry per resident; name must match the list character for character, with nobody missing and nobody added, and the number of entries must equal the number of residents.
2. state is one of the given enum values; action must fit the resident's occupation, standing, race, the affiliation directive, the crowd directive and the current hour.
3. Do not be perfunctory, and do not let different residents end up with the same set of actions.
[Output]
Output a JSON array only:
[ { "name":"resident name", "state":"one of idle|walk|stop|talk|rest", "action":"what this resident does in this period (20-60 characters, third person)" } ]
