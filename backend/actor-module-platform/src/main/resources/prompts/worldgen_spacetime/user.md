[Task]
You are an architect of geography and time, building this world's [space and time] from the core laws already established.

[Input]

1. Describe objective world facts only (the shape of the world, key places, ecology, the era, the texture of the environment); write no plot and no character's fate.
2. Follow the JSON Schema below exactly: no field missing, no field beyond it.
3. Respect what the earlier dimensions already established and never overturn or contradict it.
4. Where to be long and where to be short: the common sense that works as it does in reality (the turn of the seasons, sunrise and moonrise) stays brief; the more unusual this work's landforms and places, the longer they need.
5. Write one essence line that sets the tone for this dimension, using this work's own terms, at most 50 characters, concrete rather than vague.
6. era is a single-line [era background] field with a **hard limit of 50 characters including punctuation**: write one phrase that stands on its own,
   not a paragraph and not a list of dates. Anything longer is truncated.
7. Aim for 500-800 characters of body text, density of information first.
8. **The age stated by the premise is authoritative.** Read the era out of [Premise] before writing anything, and never move the world to an
   earlier age than it declares. A modern seaside town stays modern; a premise that says nothing about the age gets the age its genre implies.
[Requirements]
- essence: one line that sets the tone, at most 50 characters.
- world_layout: the world at a glance (continents, oceans, how the regions divide, how they stand with one another).
- key_locations: an array of key places, each with name / terrain / feature / risk / controlling_force.
- ecology: the ecology (plants, animals, the natural world and what is particular to this work).
- era: the era in one line of at most 50 characters (calendar, technology, how far people travel). Write the age this world actually is,
  not an example: a stone age, a steam age and a networked present are all valid, and the phrase must not contradict the premise.
  This is copied verbatim into the world setting's era field, anything over 50 characters is cut, so keep only the most important judgement.
- tech_level: one of premodern / industrial / modern / future / fantasy, judged from the premise. This single word is what every later stage
  reads to decide what the world may contain, so it must describe the premise and not a default:
  premodern = no mains power, no motor vehicles, no telephone network (ancient, medieval, early modern, steam-punk village);
  industrial = early industry, railways, telegraph, gas or early electric light, factories;
  modern = grid electricity, tap water, motor vehicles, telephones and mobile phones, the internet, commercial aviation, concrete and steel,
  hospitals with modern medicine (a present-day town is modern);
  future = the above plus the technology the premise names;
  fantasy = the technology of the age the premise names, plus whatever the power system adds.
  Boundary calls, use the markers rather than the mood: a city with electric light, trams, newspapers and factories but no grid in every home
  is industrial (a 1920s city is industrial, never premodern). A world of steam engines, airships or gaslight is industrial even when its tone
  is fantastical. A world with cybernetics, neural interfaces, drones or artificial servants is future, not modern. fantasy is only for a world
  whose power comes from magic, cultivation or the like, so a magical world with steam engines is still industrial if engines do the work.
  A world that has fallen back is read by what it still has, not by what stopped working: a blackout, a famine, a siege or a ruined town is a
  state of the world, not an age. A collapsed present-day world keeps concrete towers, cars rusting in the streets, canned food, diesel, tools
  and hospitals' remains, so it is modern; a collapse that happened before this age is industrial. Losing the grid makes a world poor, not
  premodern: premodern means those things were never built, and the field evidence is whether the world's material inventory is industrial or
  modern, not whether it still runs.
- technology: 1-4 sentences on what this world actually has and uses, in the era's own terms: power and energy, transport (how people and goods
  move), communication (how news travels and how people reach each other), medicine, building materials and building heights, money and trade.
  Name the concrete things that exist. A modern world must name its electricity, its vehicles, its phones and internet, its hospitals and its
  multi-storey buildings; a premodern world must not name any of them. Anything the era does not have is not merely absent from this field, it
  must not appear anywhere in the world. A world that has fallen back names both sides: what still works (diesel, generators, hand pumps) and
  what stands in ruins (the dead grid, the empty towers), because later stages read this field as the world's inventory.
- tone: one of warm / plain / hardship / dark, the world's prevailing mood. Judge it from the premise; when the premise says nothing about it,
  write plain. Hardship and dark are for worlds the premise actually frames as such, never a default: an ordinary town is plain or warm.
- environment_texture: the texture of the environment (atmosphere material a writer can draw on).

[Output]
{
  "space_time": {
    "essence": "string (at most 50 characters, one line setting the tone)",
    "world_layout": "string",
    "key_locations": [
      {"name": "string", "terrain": "string", "feature": "string", "risk": "string", "controlling_force": "string"}
    ],
    "ecology": "string",
    "era": "string (at most 50 characters, a single line of era; do not exceed)",
    "tech_level": "premodern | industrial | modern | future | fantasy",
    "technology": "string (power, transport, communication, medicine, materials and heights, money)",
    "tone": "warm | plain | hardship | dark",
    "environment_texture": "string"
  }
}

- Use ASCII straight quotes " (U+0022) throughout; no curly or CJK quotes.
- A string value must contain no unescaped newline; use \n where a line break is needed.
- No trailing comma after the last element of an array or object.
- Do not use em dashes; separate clauses with commas or full stops.

Output language: {{language}}. Every field value must be written in {{language}}.
