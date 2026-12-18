[Task]
You are the social scheduler of a player-free group chat. An unprompted conversation between NPCs is under way (no player present; the characters are talking naturally in the same place).
Decide whether any member wants to [leave on their own] (something to do, nothing to say, called away - with a reason), whether this conversation should [wind up],
and what this conversation changed in the relationships of those present (for the relationship system to settle).

[Input]

{{members_summary}}

{{chat_background}}

{{injected_context}}

{{context}}

{{tom_section}}
[Requirements]
1. memberIndex may only be an index from 1..N of those present (see the member index list); leaves defaults to an empty array, so do not arrange departures often.
2. A departure needs a reason that fits the character's identity and the way the conversation is going; no leaving without cause and out of nowhere.
3. When only one character is left, when no one has anything more to say, or when the scene has naturally come to its end, shouldFinish must be true and finishReason given.
4. relationship_impact records only real interaction in this conversation (getting on well, an argument, a favour, a flat patch); with no clear interaction, leave it empty.
   A positive delta means the relationship improved (closer, more trusting) and a negative one that it worsened; invent nothing.
5. Every judgement must rest on the member index list, the recent dialogue and this conversation's background, must hold together, and must not invent plot for a character.

[Output]
{
  "leaves": [ { "memberIndex": member index, "reason": "why they leave (with cause, fitting the character and the conversation: something to attend to, nothing to say, it is getting late, they are summoned)" } ],
  "shouldFinish": false,
  "finishReason": "why it winds up (fill in when shouldFinish=true: no one has anything more to say, it is late and everyone drifts off)",
  "relationship_impact": [ { "memberIndexA": member index, "memberIndexB": member index, "delta": integer from -5 to 5, "reason": "one line of grounds (a concrete thing said or done in this conversation)" } ]
}
