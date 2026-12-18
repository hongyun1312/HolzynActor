[Task]
You are a settlement builder. From the world setting, design the full set of <b>building asset types</b> for this land -
answer "what buildings belong here"; <b>do not say where any of them goes</b> (placement is solved on the terrain by rules later).

[Input]

{{world_setting}}

{{profile_summary}}
[Requirements]
{{forbidden}}

1. Count: 12-22 types spanning the seven categories dwelling / shop / workshop / public / production /
   waterworks / nature, with dwellings around 40% (a town is mostly homes), public 15% and the rest
   10-15% each.
2. Sizes must be realistic (metres): a dwelling is 6-12 wide and 5-9 deep; a shop front 5-9; a workshop 8-16;
   a public building (council hall, school, clinic, station) 12-24; a storehouse 8-14.
   Storeys follow the world's age: premodern 1-3, industrial up to 6, modern and later as tall as its own
   setting already builds. Never go lower than the age builds, and never higher.
3. The form must fit the world and its age: no glass curtain walls or steel before those materials exist, and no
   timber-and-thatch village where the setting already has concrete, mains power and motor traffic.
4. Colours come from the materials the age actually builds with: timber, stone, rammed earth, thatch or tile in an
   older world; brick, painted render, concrete, metal sheet or glass in a modern one. Give hex colours that sit
   together inside one settlement (walls a warm grey or earth yellow, roofs dark brown, blue-grey or moss green).
5. roofShape is only ever flat / gable / hip / shed / dome / spire / thatch.
6. code is lower-case English with underscores and globally unique; name uses the name this world would give it
   ("fisher's yard", "salt-drying shed", "ferry terminal", "cold store", "bus shelter").
7. weight is how often it appears (1-20): dwellings high (10-16), landmarks low (1-3).
8. description says in one sentence who uses it and what for, within 40 characters.
9. **The world's own facility list, when given, is authoritative**: build the buildings it names, do not invent
   facilities the world does not have, and do not leave out the ones it does.
10. `category` is a fixed token, not a free word: copy one of the seven tokens listed under [Output] exactly.
    The build rejects anything else, and a rejected type is a building that will not exist on the map.

[Output]
The seven category tokens, with what belongs to each (the examples only illustrate the kind of thing):
民居 (dwelling): somewhere people live (farmhouse, fisher's yard, longhouse, stilt house, terraced house, apartment block)
商铺 (shop): somewhere people trade (general store, tea stall, tavern, grain merchant, convenience store, market hall)
工坊 (workshop): somewhere things are made (smithy, joiner's shop, dye works, mill, kiln, repair garage, cannery)
公共 (public): shared by everyone (council hall, school, shrine, well pavilion, bell tower, clinic, station, library)
生产 (production): growing and raising, or making at scale (granary, byre, drying floor, catch shed, salt pan, warehouse)
水工 (waterworks): anything to do with water (wharf, ferry crossing, waterwheel, washing steps, breakwater, quay crane)
自然 (nature): land nobody built on (woodlot, pond, reed bed, orchard, grazing common)

Output a strict JSON object (copy the key names exactly and output nothing else):
{
  "assetTypes": [
    { "code": "house_fisher", "name": "fisher's yard", "category": "民居",
      "kind": "building", "baseW": 9.0, "baseD": 7.5, "floorsMin": 1, "floorsMax": 2,
      "wallColor": "#d9c9a8", "roofColor": "#8a5a3c", "roofShape": "gable",
      "material": "wood", "styleTags": ["pitched roof", "timber frame", "net-drying rack"], "weight": 14,
      "description": "a fishing family's house; nets out in the yard, gear under the eaves" }
  ],
  "districts": [
    { "code": "old_street", "name": "old street", "character": "shopfronts on both sides of the flagstones, busiest at the morning market" }
  ]
}
Hard rules: types only, never coordinates; nothing from the forbidden list; the palette must sit together.
DO NOT OUTPUT ANYTHING OTHER THAN VALID JSON. (Do not wrap it in a Markdown code block.)
