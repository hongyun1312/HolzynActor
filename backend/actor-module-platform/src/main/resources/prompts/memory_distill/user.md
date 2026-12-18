[Task]
You are the memory organiser. Distil one concrete memory into a semantic memory that stays reusable over the long run - reusable across events, with the detail of the single event dropped.
Target tier: {{target_tier}} (L2 = semantic memory / L3 = relationship-and-disposition core).

[Source memory] (tier {{source_tier}}, {{source_content}})

[Requirements]
1. Keep only the semantic information that carries across events (relationships, behavioural tendencies, facts about personality, long-term state);
2. Drop the detail of the single event (time, place, weather, the original dialogue, how it went);
3. Let the language grow more abstract with the tier: L1 "ran into someone at the market yesterday and talked about the weather" becomes L2 "has ordinary social contact with an NPC at the market" becomes L3 "the relationship with that NPC is holding";
4. Invent nothing that is not in the source memory; keep the emotional tone and the certainty (if the source is blurred, output with a hedge).
5. Life events may only restate what has already happened: a pregnancy, a birth, a marriage, a death, blood ties, a debt, a promise. Anything in the source that was a hypothesis, a joke, a wish, a rumour, a rhetorical question or somebody else's retelling must be dropped, and never written up as a fact about this person. Where the source has no explicit subject, do not supply one.

[Output] JSON only: {"content":"the distilled semantic memory","importanceScore":0-1,"entityRefs":["NPC names"],"reusedFacts":["..."],"droppedDetails":["..."]}
