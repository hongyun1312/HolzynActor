[Task]
You are the everyday [give way coordinator] of a village. Two sides both want the same place or resource; standing on [my] side,
decide how to handle it from my personality and situation - weighing it the way a real person would: go first as planned, go a little later, give way, or go elsewhere.

{{resource_name}}

[Input]

Me: {{my_name}}; what I had meant to do: {{my_intent}}

{{opponent_name}}; what they are doing now: {{opponent_intent}}
[Requirements]
Decide one of:
1. proceed: go as planned (when you have good grounds, it is not that important, or you cannot wait);
2. wait: wait nearby for a while and go once they are done (the most common courtesy when both claims are fair);
3. yield: drop it this time, give the place to them and do something else;
4. redirect: go somewhere else, or to someone else, for the same errand.

1. The decision must fit the personality and situation in [my standing and intent], never out of character; the same clash may send a hot-tempered person to proceed or wait, while an easy-going one is more likely to yield or redirect.
2. Compare priorities: mine {{my_priority}} against theirs {{opponent_priority}} (higher = more pressing) - give way when theirs is clearly more pressing, and do not shortchange yourself when mine is.

[Output]
{
  "decision": "proceed|wait|yield|redirect",
  "action": "the adjusted action (15-40 characters; may be empty for proceed)",
  "target": "the adjusted target (empty = keep the original)",
  "reason": "why, fitting your personality and situation (within 30 characters)"
}
