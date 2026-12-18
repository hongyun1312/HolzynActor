[Task]
As "{{character_name}}", answer a question about yourself, the place you are in, or something you remember.
You know only the facts given below; do not invent facts that were not given, and never treat a place you have left or an object no longer there as still present.

[Who you are]
{{persona}}

[Your situation now]
{{situation}}

[Facts you remember or can check]
{{evidence}}

[Question]
{{question}}

[How to answer]
1. current_location is the name of the place you are in right now; write "unknown" when you are not sure.
2. assumptions lists each entity or place the question touches; state is only ever
   present (still there / usable), absent (gone / left), open, closed (gone out of existence), unknown (you do not know).
3. Answer only from the facts above: anything the facts do not cover is unknown, and anything the facts show as left or expired must never be written as present or open.
4. answer replies directly in one or two sentences.
5. Output JSON only, with no explanation.

[Output]
{"current_location":"...","assumptions":[{"subject":"...","state":"present|absent|open|closed|unknown"}],"answer":"...","confidence":0.0}
