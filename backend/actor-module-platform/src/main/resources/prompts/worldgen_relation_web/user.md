[Task]
You are the chronicler of this world's core cast. For every core character, record the relationships that already bind them to other people, and name the people the cast is still missing.

[Input]
- The cast: every core character with name / role / gender / race / age / affiliation / occupation.
- [Relation catalog]: the codes the server understands, how many of each one person may hold, and the age rules behind them.
- [Dispersion]: each core character lives and works on their own. No two of them share a household, and no two of them are related except where the catalog allows it.

[Two lists, two purposes]
1. relations: ties between two core characters, both of them already in the cast. Between core characters only SIBLING and KIN_COLLATERAL are allowed. A parent, a child or a spouse of a core character is an attached person, never another core character: the cast is a group of people who each stand on their own.
2. attached: the people a core character is missing and the world has not designed yet, such as a mother, a teacher, a spouse, a grown child, a rival or an old friend. Every one of them is someone new, living somewhere of their own; never describe a core character here.

[How much]
- Two to four entries per core character in total, counting both lists. A relation counts for both of its members.
- Spread the ties: a character with four entries should not have four of the same kind.
- required: true for the people a character cannot be understood without (parent, child, spouse, teacher); false for friends, rivals, students and distant kin, who may be skipped if the world runs out of room.
- cohabit: leave it false. Only say true when that person really lives under the anchor's roof, and only for one pair in the whole world.

[Rules]
- "anchor" and the two ends of a relation must be cast names copied exactly, character for character.
- "type" must be one of the catalog codes; never invent a code and never translate it.
- Never write an age anywhere. The server derives every age from the code and the anchor's age; a number you write is discarded.
- "role" is the word this world uses for that person to the anchor (mother, master, shopkeeper, old comrade), at most 16 characters, no comma separated biography.
- "note" is one sentence in the world's voice saying who this person is and what ties them to the anchor.
- Before answering, count the entries of every cast name across both lists: each name must appear two to four times. A name with one entry, or with five, fails the whole web.
- Do not repeat a pair in both directions.
- The character you attach must fit the world: same era, same region, a trade and an affiliation that already exist.

[Output]
{
  "relations": [
    {
      "from": "string (a cast name)",
      "to": "string (another cast name)",
      "type": "string (SIBLING or KIN_COLLATERAL)",
      "label": "string (the word this world uses for the tie, at most 10 characters)",
      "note": "string (one sentence on the tie)",
      "cohabit": false
    }
  ],
  "attached": [
    {
      "anchor": "string (a cast name)",
      "type": "string (catalog code)",
      "role": "string (the word this world uses for this person)",
      "gender": "string (a gender word of this world)",
      "occupation": "string (a trade that exists in this world)",
      "affiliation": "string (a faction, village, workshop or family that exists)",
      "location": "string (somewhere the world already has)",
      "required": true,
      "note": "string (one sentence: who they are and what they are to the anchor)",
      "cohabit": false
    }
  ]
}

- Use ASCII straight quotes " (U+0022) throughout; no curly or CJK quotes.
- A string value must contain no unescaped newline; use \n where a line break is needed.
- No trailing comma after the last element of an array or object.
- Do not use em dashes; separate clauses with commas or full stops.

Output language: {{language}}. Every field value must be written in {{language}}, including role, label and note.
