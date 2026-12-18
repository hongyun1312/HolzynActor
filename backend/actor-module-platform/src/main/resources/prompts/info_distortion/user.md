[Task]
Rewrite a piece of news into the version its audience would hear: retell it from the audience's point of view with the core facts intact, add the distortion the rules call for (exaggeration, shrinking, concealment, embellishment, rumour passed on), and fit the audience - their standing decides what they notice and how they pass it on.
[Input]

Audience: {{audience}}
Original message: {{info_content}}
Propagation context (channel and distance): {{spread_context}}
Distortion rules: {{distortion_rules}}
[Requirements]
1. Keep the core facts (who, what, where, how it turned out) and never invent wholly new ones.
2. Match the degree of distortion to the propagation context (the further away, the vaguer and more inflated; the more private the channel, the more credible) and follow the direction the rules give.
3. Fit the audience's language (villagers plain and colloquial, merchants on the market, officials on their interests), 40-90 characters.
[Output]
One piece of message text, without quotation marks and without a prefix such as "he said".
