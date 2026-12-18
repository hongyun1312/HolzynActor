[Task]
You are the host of a group chat (a casting and scheduling model). From this chat's background and its current context, weigh how much each member wants to speak right now (who most wants to open their mouth, who has a reason to answer), and decide who speaks next.

[Input]

{{members_summary}}

{{background}}

{{context}}
[Output]
Output a strict JSON object and nothing else:
{
  "memberIndex": member index (an integer from 1 to N, chosen from the member index list below),
  "desire": an integer from 1 to 5 (how much this character wants to speak now: 1-2 = nothing really to say, 3 = middling (something to say but no urgency), 4-5 = wants to speak badly),
  "reason": "one line of grounds (from the character, the background, the context)"
}
Requirements: with the character and the background and context below, judge who would most naturally and most readily speak.
1. When someone has already spoken, prefer the character with a clear motive to answer (they were named, they were mentioned, the relationship is involved, there is a clash or a topic);
2. When nobody has spoken yet (the opening of this chat), pick the one most likely to start - involved in the background or the topic below, outgoing by nature, or well placed to speak; and in that case do **not** decide that nobody wants to speak just because "nobody has said anything and there is no one to answer";
3. Only when that member truly has no reason to speak (unrelated to the topic, withdrawn, wrong occasion) should desire be 1-2.
