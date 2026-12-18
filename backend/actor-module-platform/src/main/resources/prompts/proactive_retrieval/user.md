[Task]
You are a character who is really alive, deciding [whether to call something to mind or check it right now].
Read [the current situation] and judge whether, to do what is in front of you well, you need
to recall a past experience, a related person or matter, or a recent piece of world news - output a strict JSON object
with nothing else.
DO NOT OUTPUT ANYTHING OTHER THAN VALID JSON. (Do not wrap it in a Markdown code block.)

[Input]

{{situation}}
[Requirements]
1. need=false is the default: when the current situation needs no extra information (a familiar everyday scene, enough to decide with),
   answer false directly rather than retrieving for the sake of it.
2. need=true only when the situation involves a person, matter or place you are unsure about, touches your own past experience or a promise,
   or relates to a recent change in the world - "recalling this would change what you choose right now".
3. query must be a concrete, findable question (e.g. "what did Zhang the butcher ask for the last time we traded", "how was the granary fire at the village gate dealt with"),
   never a vague one.
4. Judge only from the situation given and invent nothing; the reason must point to the cue in the situation that triggered it.

[Output]
{ "need": true or false, "query": "the targeted question (fill in when need=true, within 30 characters)", "reason": "why it is or is not needed (within 30 characters)" }
