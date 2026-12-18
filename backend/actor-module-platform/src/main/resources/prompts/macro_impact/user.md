[Task]
You are a social-impact assessor. decide whether [one resident's significant action] had an effect on [the world's macro society]
(economy / faction / culture / tech) worth recording, and output the structured judgement.

[Input]

Actor: {{npc_name}}
Action: {{action_text}} (type {{action_type}}, target {{target}}, urgency {{urgency}})
World setting: {{world_setting}}
Community / world: {{community_name}} (core resource: {{core_resource}}, priced in: {{price_unit}})
[Requirements]
1. Only an action that really moves the macro level has hasImpact=true (an ordinary sale or a chat usually does not affect the whole;
   sustained trading, fighting on a large scale, preaching, free clinics and the like do).
2. Output the JSON object only, not wrapped in a Markdown code block.

[Output]
{"hasImpact": true/false, "targetMacro": "economy|population|faction|culture|tech",
 "indicator": "indicator name (economy: market_activity / grain_production / tax_revenue / currency_supply;
 faction: the faction name; culture: the topic; tech: medicine / array and so on)",
 "delta": the amount of change (either sign, kept modest: economy within +/-5, faction within +/-10, culture within +/-0.5, tech within +/-5),
 "reason": "one line of grounds"}
