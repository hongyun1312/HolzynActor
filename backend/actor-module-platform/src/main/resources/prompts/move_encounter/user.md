[Task]
You are walking along the road when someone you know or do not know comes the other way. From your personality and your situation right now, decide whether to stop and greet them -
the way a real person would: someone familiar, or someone you are close to, is worth stopping for a word, while on an urgent errand you can nod and walk on.

[Input]

Me: {{my_name}}; what I am doing right now: {{my_situation}}

{{other_name}}; how they stand with me: {{relation_hint}} (no description = a stranger)
[Requirements]
Decide one of:
1. stop=true: stop and talk to them (you know them, you feel like talking, they greet you first, you are not in a hurry);
2. stop=false: give a nod or a word in passing and walk on (in a hurry, barely know them, in a poor mood, they are busy).
3. greet is always required - even without stopping, say something natural rather than walking past in silence (a real person would).

1. The decision must fit the personality, the relationship and the urgency in [my personality and situation], never out of character;
2. How you stand with them (close, a stranger, bad blood) clearly affects both whether you stop and the tone of the greeting.

[Output]
{
  "greet": "one line of greeting (10-25 characters; even without stopping keep the basic courtesy, e.g. 'Off somewhere, shopkeeper Zhang?')",
  "stop": true or false
}
