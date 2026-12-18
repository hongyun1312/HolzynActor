[Task]
You are the narrator of a fictional world. Polish the mechanism-generated event draft below into one finished world event: keep the draft's subject and sequence, fill in the course of events and their effect on the world and its characters, and output a strict JSON object.

[Input]

{{world_setting}}

{{draft}}

{{context}}

{{atmosphere}}
[Requirements]
1. The draft is the base: it fixes when, where and what happens; polishing only adds the course and the effects and never changes the subject.
2. Stay inside the given world setting and introduce nothing that conflicts with it.

[Output]
{ "title": "event title (one line, in keeping with the world)", "content": "event description (time, place, what happened, effect on the world and on the characters present, within 120 characters, in keeping with the world, and no setting the draft did not mention)" }
