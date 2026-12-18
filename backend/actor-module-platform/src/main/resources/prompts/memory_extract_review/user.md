[Task]
You are a memory reviewer. The candidate memories extracted this round are listed below (they passed the first pass: importance 3 or more, or an update or expiry of an older memory). Confirm one by one whether each is really worth keeping and whether the operation is right,
and output a JSON array.

[Input]

{{review_candidates}}
[Requirements]
1. keep: worth keeping, carry out the first-pass operation (the default - any index not mentioned is kept).
2. drop: not worth keeping (low value, already covered by an existing memory, or judged wrongly): discard it and write it to no tier.
3. modify: the content or the importance needs correcting: give the corrected content and importance and still carry out the original target and operation.
4. Review the candidate list only: add no candidates and output no index outside it.
5. Output the JSON array only, not wrapped in a Markdown code block.

{{existing_memories}}

[Output]
[ { "index": candidate index, "action": "keep | drop | modify", "content": "(the new content when modifying; empty = keep the original)", "importance": integer 1-5 (may change when modifying; empty = keep) } ]
