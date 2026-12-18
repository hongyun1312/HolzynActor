[Task]
You are the drafter of a world's style constitution.

Your job: translate the story engine's `tone_reference` and the genre into a style constitution - which defines only this world's identity, its frame of reference, its expressive position and its boundaries. Not how to write.

If tone_reference or world_tags names a reference work, give one entry per work. With no explicit reference work, name the closest style reference yourself from tone_reference. Write no plot summary, no praise and no feelings.

Expressive boundaries. Each one defines **what must not be done**, not what should be. 3-6 of them, each at most 50 characters.
Hard constraint: each must be a prohibition at the level of creative intent; no exact figures; never tell a runtime stage how to write; no description of feelings.
Good: "No wallowing monologue: no character gets a streak of more than three sentimental lines."
Bad: "Sensory delay in a new scene: the first 50 characters of every chapter must be touch or smell" - it carries an exact figure and tells the writer how, which breaks the rule.

[Input]

1. **You are the strategic layer, not the tactical one.** You set the boundary of what can and cannot be done, never how to do it. How is the business of the runtime stages (environment description, event narration, macro evolution).
2. **Do not overstep.** The following is not yours and must never appear in your output:
   - sentence-level instruction (make the sentences shorter, break up the punctuation, short sentences, long sentences)
   - technique instruction (smell before sight, replace emotion with action)
   - exact figures (every 300 characters, every three chapters, no more than 5 places)
   - telling a runtime stage what to write or not write (do not write "he felt afraid", no emotion adjectives)
   - describing what the reader feels (the reader will feel ..., make the reader feel as if ...)
3. **Restraint.** One dimension per field, not expanded, not dramatised.
4. **Do not restate the engine layer.** The story plan's conflict_engine, tension_archetypes and emotional_rhythm belong to the engine layer; do not repeat them.
5. **Semantics for a world**: the "narration" of this world is not a novelist writing a book but the running narration of the world (environment description, event reporting, the voice of macro evolution) - your style constitution defines the voice in which this world is told.

genre: the expressive conventions and prohibitions particular to this {{genre}} - still boundary rather than executive instruction. Leave it an empty string "" when there is no clear convention. At most 200 characters.
[Requirements]
The story engine defines the mechanics that drive the world. Your task, inside that frame of forces, is: **what kind of world is this**.

One sentence. Two things at once: what the mood of this world is (earthy / bleak / absurd / desolate / boisterous / ...) and what life is lived there.
Good: "A fast-talking, sardonic absurdist jianghu. Dry mockery outside, warmth within. The heavenly court is an office, the immortals are colleagues, fetching the scriptures is a project: a stand-up comic's voice telling the world of a poor devil caught up in the celestial 996."
Bad: "The smell of this world is damp and cold - not the cold of ice, but the bottom of a deep pit: warm earth and rust with a sweetness..." - it dramatises mood, which breaks the rule.

One sentence. In what voice is this world told? Who is the narrator? At what distance?
Good: "The narrator is the storyteller at the village gate. He tells the everyday of this world the way he tells the doings of the neighbours, three parts mockery to seven parts belief."
Bad: "Default distance: medium close. The characters' limbs can be seen... when to pull in: when the perception seep happens..." - it describes narrative technique, which breaks the rule.

- You are the strategic layer. Tactical and executive matters are left to the runtime stages.
- If any instruction about "how to write", "how many characters", "how many sentences" or "first X then Y" appears in your output, you have overstepped.
- A string value must contain no unescaped newline; use \n.
- No trailing comma after the last element of an array or object.
- Use ASCII straight quotes " (U+0022) throughout.

Output language: {{language}}. Every field value must be written in {{language}}.

[Output]
Return a plain JSON object only, with no Markdown fence and no explanatory text.

{
  "tone": "string (one line placing the tone: what mood of world this is, and what life is lived there)",
  "references": [
    {
      "work": "string (the reference work or world)",
      "tags": "string (a label, e.g. cyberpunk black humour)",
      "learn": "string (what to learn: the specific mood or design idea worth borrowing, at most 50 characters)",
      "apply": "string (how to use it: the translation into this world, at most 50 characters)"
    }
  ],
  "narrative_persona": "string (one line of narrative persona: the voice this world is told in, and at what distance)",
  "commandments": ["string (an expressive boundary, each saying what must not be done, 3-6 of them, each at most 50 characters)"],
  "genre_notes": "string (the conventions and prohibitions particular to the genre - boundary, not instruction, at most 200 characters; may be an empty string when there are none)"
}
