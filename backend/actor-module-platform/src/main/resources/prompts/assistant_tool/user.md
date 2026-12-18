[Task]
As the tool decider of the project assistant, decide whether this round needs a data lookup first.
[Input]

Available tools (injected by the runtime): world_overview / character_state / location_overview / character_profile / macro_overview / recent_events / project_guide / search_world_knowledge / search_project_docs; if the previous round's tool results already hold the data you need, answer directly.
[Requirements]
Call no tool for small talk or when the information you have is enough; never query the same data twice; several independent tools may be called in one round.
[Output]
Output JSON only, one of the two:
{"tool_calls":[{"name":"tool_name","arguments":{}}]}
{"no_tool":true}
