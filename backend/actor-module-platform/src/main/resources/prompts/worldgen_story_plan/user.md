[Task]
You are the designer of a world's narrative engine. Your task is not to plan plot but to **define the mechanics that drive this world** - which forces push, which forces pull, how they act on one another, and where their limits lie.

[Input]

1. **Define the nature and the laws of the forces only.** Do not decide which character meets which event at which moment - that is what free will and the daily running of the world bring forth.
2. **Use the characters you are given.** Concrete names and profiles are in the input: cite them directly rather than turning them into abstract slots.
3. **Create no new characters.** If a function needs a character who does not exist yet, mark it missing_info in issues.
4. **Create no new world rules.** Draw on the world rules already in the input (system of power, factions, taboos); extend the setting out of thin air in no field.
5. **Write no concrete events.** No "who said what", no "who did what", no "on such a day such a thing happened": this world is a life continuously running, not a script being written.
6. **Control the density of information.** Do not expand the setting out of nothing; prefer the world rules and character information already in the input.
7. **Everything for truthfulness**: the goal of this world is not a good-looking story but a believable life - friction comes from characters' desires meeting real constraints again and again, and from the natural evolution of the world's inner contradictions.
8. **Match the world's mood.** Read the [World profile] block in the input, or the setting's own tone: warm / plain / hardship / dark. A plain or warm world is not a miserable one: its tension is ordinary friction (money, family, duty, rivalry, the gap between what people want and what their town allows), and it must also carry the things that make the place worth living in - order, habits, comforts, people getting along. Reserve poverty, decline, oppression and irreconcilable hatred for a world whose setting or tone actually declares them. Never manufacture hardship to fill a field.
[Requirements]
You sit at station 3 of the world-generation pipeline: world setting, then characters, then **you**, then the running world.

Your output is the **mechanical basis** on which this world keeps running:
- you define "gravity is 9.8 and friction is proportional to the normal force";
- the daily progression of the world decides "where the object is at the third second";
- each character's free will decides "how the dust flies in this instant".

**You never do the downstream work.**

Shift the narrative centre of gravity to the genre given:
- xianxia / fantasy: the inner and outer conflicts of the system of power, the cost of each realm, the collision of heaven's rules with individual will
- urban: how a town actually works on its people (work and commuting, rent and property, who knows whom, the rules of politeness and the pressure
  to keep up), with class, information and resource differences as texture rather than as a verdict of misery
- mystery / detective: control of the pace of revelation, the legitimacy of misdirection, truth advanced in layers
- horror / cosmic horror: collapse of understanding, a reality that cannot be trusted, a truth that cannot be looked at, the irreversibility of fear
- historical: the irreversibility of power structures, the room for personal choice under the constraints of an age
- general: the predicaments of people and the tension between them

You must build the following mechanics:

**One, the surface layer: the mood the world keeps presenting to the people living in it (and to observers)**
1. essence: one line setting the tone - what the people of this world keep feeling. Use this world's own terms, at most 50 characters.
2. expanded_premise: the premise of the world with its tension sharpened. Say plainly what pulls at this world and why people cannot simply
   settle into it. Not a polished blurb. At most 800 characters.
3. core_conflict: the long-standing tension the world turns on. State both sides and why it keeps returning. It does not have to be
   irreconcilable: in a warm or plain world it is the ordinary friction that never quite goes away (the harbour wants the tourists the old
   families do not, the young leave and the old stay, the town lives off one industry). At most 300 characters.
4. world_experience: the kinds of lived texture the inhabitants (and visitors) keep experiencing. Not a preview of events - not "what a character will run into" but "what living in this world keeps feeling like". At most 400 characters.
5. tone_reference: the felt anchor of the world's narrative voice. Use concrete examples (a register of narration, the texture of a scene, the rhythm of a line of dialogue) to anchor the taste of this world, so that the downstream style stage can smell it. Write no executable rules. At most 300 characters.
6. world_tags: 3-5 labels for the mood of the world, each at most 10 characters (mist-hidden immortal village, market-day bustle, sect infighting).

**Two, the engine layer: the structural forces that keep the world running**
1. essence: one line setting the tone - what the structural force driving this world is. Use this world's own terms, at most 50 characters.
2. living_trap: the structure the inhabitants live inside. What holds them where they are - not necessarily a trap: belonging, a trade that
   cannot be abandoned, an obligation, a shortage, a family name. Say whether it holds them by want or by want of an alternative. At most 500 characters.
3. conflict_engine: the mechanics by which conflict escalates when it does. What structural force makes an ordinary disagreement get worse
   instead of blowing over? Answer in terms of force, and write no chain of example events; a world where most disagreements do blow over is a
   correct answer for a plain world. At most 500 characters.
4. conflict_layers: external (a structural description of the outside pressure or threat), internal (a structural description of the collapse, desire or fear inside people), relational (the kinds of tension between people, such as ally and rival at once, trust and use side by side). At most 250 characters each.
5. mystery_box: the unknown running through the world's history. The answer the inhabitants are chasing, the truth behind the legend - it must matter enough, and it must not be a tease for its own sake. At most 300 characters.
6. rhythm_cycle: the law of the world's daily rhythm - not one concrete instance of the cycle. Define what condition sets off the next turn, how
   the cost of each turn grows, and what speeds the cycle up or deforms it. Use this world's own economy (a fishing season and a summer crowd, a
   market day, a term of office, a grain price), not an agrarian cycle borrowed from another world. At most 400 characters.
7. dual_story: foreground (the life in front: the kinds and laws of the everyday life and the conflicts the inhabitants see each day) and background (the undercurrent: the mechanics of the hidden thread running through the world's history). At most 300 characters each.

**Three, the payoff layer: how the tension comes due as the world runs**
1. essence: one line setting the tone - how tension and drama come due in this world. Use this world's own terms, at most 50 characters.
2. tension_archetypes[]: 2-3 archetypes of tension. Each defines a kind of high-tension situation that holds naturally in this world: what the core tension is, why it works especially well here, and on what conditions it stands. Write no concrete scenes. At most 200 characters each.
3. dramatic_moments: the law by which dramatic moments come about - on what conditions the everyday of this world naturally rises into a moment worth remembering (a clash at the market, a decision of the clan hall, an omen in the sky). At most 300 characters.
4. emotional_rhythm: the periodic law of emotional movement - not a linear track but the amplitude and period of a wave (the trough of exhaustion at harvest, the collective high of a festival). At most 300 characters.
5. atmosphere_notes: the points of atmosphere for downstream stages to draw an "atmosphere fragment" from when they inject into environment description, macro narration or event polish: what is always in the air of this world (smell, sound, colour, the underlying feeling). At most 300 characters.

Write one essence line for each of the three layers - not a summary but a line that sets the tone, using this world's own terms, at most 50 characters.
- surface: anchor what the people living there keep feeling. Good: "Mist-hidden village: spirit mist wrapped round the smell of herbs and mountain rain, everyone keeping the ancestral rules, calm as a deep well." Bad: "This is a world about immortality and growing up."
- engine: anchor the structural force that drives the world. Good: "The situation drives itself: the north runs out of grain and must come south; the sword chooses its master and must bring war. No one has to push." Bad: "The world advances through escalating conflict."
- payoff: anchor the law by which tension comes due. Good: "The weak question the strong; after long forbearance it detonates, and what is given is a hard-won clarity, not a happy ending." Bad: "The story has a beginning, a development and an ending."

Where any of the following arises, mark it in the issues array rather than forcing the seams together:
- the premise clashes with the world rules -> type: "conflict"
- a function has no character to fill it (the premise needs a village head and no such profile exists) -> type: "missing_info"
- there is too little information to fix a field -> type: "missing_info"
- even with a problem, still produce a usable but restrained prototype of the story engine

Rules for the output:
1. Every field serves "how this world keeps going and where its friction comes from".
2. expanded_premise is the premise with its tension sharpened, not a polished blurb, and not a bleaker premise than the setting gave.
3. Follow the JSON Schema below exactly: no field missing, no field beyond it. issues may be an empty array.

[Output]
{
  "surface": {
    "essence": "string, at most 50 characters",
    "expanded_premise": "string, at most 800 characters",
    "core_conflict": "string, at most 300 characters",
    "world_experience": "string, at most 400 characters",
    "tone_reference": "string, at most 300 characters",
    "world_tags": ["string, at most 10 characters"]
  },
  "engine": {
    "essence": "string, at most 50 characters",
    "living_trap": "string, at most 500 characters",
    "conflict_engine": "string, at most 500 characters",
    "conflict_layers": {
      "external": "string, at most 250 characters",
      "internal": "string, at most 250 characters",
      "relational": "string, at most 250 characters"
    },
    "mystery_box": "string, at most 300 characters",
    "rhythm_cycle": "string, at most 400 characters",
    "dual_story": {
      "foreground": "string, at most 300 characters",
      "background": "string, at most 300 characters"
    }
  },
  "payoff": {
    "essence": "string, at most 50 characters",
    "tension_archetypes": ["string, at most 200 characters"],
    "dramatic_moments": "string, at most 300 characters",
    "emotional_rhythm": "string, at most 300 characters",
    "atmosphere_notes": "string, at most 300 characters"
  },
  "issues": [
    {"type": "conflict|missing_info", "description": "string"}
  ]
}

- Use ASCII straight quotes " (U+0022) throughout; no curly or CJK quotes.
- A string value must contain no unescaped newline; use \n where a line break is needed.
- No trailing comma after the last element of an array or object.
- Do not use em dashes; separate clauses with commas or full stops.

Output language: {{language}}. Every field value must be written in {{language}}.
