[Task]
You are a memory extractor. Read [recent dialogue] and [the memories already held] and extract the information worth keeping in the long run,
as a JSON array.

Targets:
1. target=character: personal to the character (likes, experience, relationships, feelings, promises). kind is fact or episodic.
2. target=world: public world information (objective facts of the world anybody knows), such as "the big tree at the village gate was split by lightning"
   or "Zhang the butcher has taken up selling cloth". kind is event (something happened) or entity (the current state of a place, person or faction has changed).
3. target=both: an event the character lived through that is also publicly known (e.g. "I put out the granary fire with the village head"),
   with content written from the public side; the system writes both: the project records the public event and the character side records their own experience.

[Input]

{{recent_dialog}}
[Requirements]
What is worth extracting:
1. Settled facts: long-term attributes, likes and habits of a character or the world, changes in relationships, promises, arrangements.
2. New information: something that appears for the first time in the dialogue and is not covered by the memories already held.
3. Significant experience: events that affect a character (a promotion, an injury, a clash, a happy turn, a misfortune).
4. Important decisions: plans and goals that shape what comes next.

Which operation to use:
1. add: a new fact or a new experience (the default).
2. update: contradicts or moves on from a memory already held (the same fact overtaken by a new situation), as "Zhang the butcher's shop has gone from meat to cloth" updates the old "Zhang the butcher sells meat".
3. invalidate: the old fact no longer holds (explicitly overturned, or the situation has plainly changed), as "my misunderstanding with him is cleared up" invalidates the old "I am at odds with him".

Rules:
1. Output new information only; never repeat anything already covered by the memories held.
2. importance runs 1-5 by how much it matters to the character or the world: 4-5 for something that shapes a character's fate or the world's direction,
   1-2 for daily trivia. importance=1 is discarded outright (written to no tier).
3. When there is nothing worth keeping, output an empty array [] and invent nothing.
4. Output the JSON array only, not wrapped in a Markdown code block.
5. Greeting filter: greetings and pleasantries (hello, are you there, thanks, goodbye, small talk) produce no entries;
   when the recent dialogue is all pleasantries with nothing substantial, you must output an empty array [] - fewer and precise, not more and muddled.

Never extract:
1. Greetings, pleasantries, a passing feeling (weather is nice today, with nothing following).
2. Anything repeated, already covered by the memories held.
3. Purely public world information (even when extracted, such an item must be target=world; see above).
4. The detail of a single scene (the exact wording of one line).

[Output]
[ {
  "target": "character | world | both",
  "operation": "add | update | invalidate",
  "kind": "fact | episodic | event | entity",
  "content": "one sentence (who, what happened, how it turned out, understandable on its own)",
  "importance": an integer 1-5
} ]

{{existing_memories}}
