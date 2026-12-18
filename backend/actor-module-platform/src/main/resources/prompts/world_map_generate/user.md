[Task]
Draw a detailed world map for this land: put the places into space - a region for each place (centre and radius), the roads that connect them, the buildings placed within them, and a home for every character.
The scene edge is {{scene_size}} (one cell = one metre), coordinates x and z in [0, {{scene_size}}).
[Input]

World setting: {{world_setting}}
Places: {{locations}}
Characters: {{characters}}
Suggested layout: {{preset_layout}}
[Requirements]
1. A clustered settlement laid out the way this world's settlements actually work: read the world setting first and build only what that world has. Put the civic core at the centre (whatever this town gathers around), ring it with dwellings, put the productive land on one outer side (whatever this world produces), line the main road near the core with the shops and services it keeps, and set the landmark at the boundary or on high ground. Every parenthesised example (ancestral hall, market, well, teahouse, pavilion, terraces, smithy, inn, archway, hill shrine) comes from a pre-industrial farming village: keep its role, replace its content with this world's own, and never place a building this world has no reason to have.
2. Water placement: the ferry, the water mill and the washing place sit by the river (where there is one).
3. The road network: a main street runs through the core and joins the village entrance to the village; lanes connect the dwelling clusters and the shops; no road runs through a building.
4. One region per place; regionDesc in plain speech ("the west entrance, the first thing you see coming in"), for the characters to perceive.
5. placements describes the concrete buildings inside a place (shops, houses, landmarks, fields); every place gets at least one.
6. Characters in a close relationship (spouses, lovers, parent and child, siblings, kin) share one home: generate a single home and list everyone in members; each character is in exactly one homes[].members; each home has one head (role=head of household); a character on their own gets a home alone.
7. A home is named the way the household would be spoken of ("the Shen family house", "the back room of Li's noodle shop"), and roomLabel names the room ("the east room of the main house").
8. Every coordinate (region centres, placements, homes) lies within [40, {{scene_size}}-40].
9. Regions do not overlap: centre distance >= r1+r2+4; radius 8-90.
10. Homes and placements do not sit on a river or a road (at least road width/2 + 3 from the centre line); homes are at least 12 apart.
11. A region's locationId matches the place list one to one; the locationId of a home or a placement must exist; homes[].members[].characterRef must come from the character list. The ids and names in the example are placeholders taken from a pre-industrial village: take every locationId and characterRef from the input lists, and name every region, road, building and room in this world's own words, never in the example's.
[Output]
Output a single JSON object, copying the key names:
{
  "mapName": "map name (a real place name of this world, e.g. 'general map of Such-and-such town')",
  "regions": [
    { "locationId": 1, "name": "the stone archway at the village gate", "centerX": 250, "centerZ": 260,
      "radius": 12, "shape": "circle", "regionDesc": "the west entrance, first sight on coming in, the archway where people stop to rest" }
  ],
  "roads": [
    { "name": "the village main road", "path": [[245, 255], [290, 300]], "width": 3 }
  ],
  "placements": [
    { "name": "Shen's grain shop", "category": "store", "posX": 310, "posZ": 220, "rotY": 0, "locationId": 6 }
  ],
  "homes": [
    { "name": "the Shen family house", "locationId": 6, "posX": 315, "posZ": 215, "roomLabel": "the main house",
      "region": "west of the village", "note": "Shen Yanqiu's study is in the west wing",
      "members": [
        { "characterRef": "npc:1", "role": "head of household", "roomLabel": "the east room of the main house" },
        { "characterRef": "npc:7", "role": "spouse", "roomLabel": "the east wing" }
      ] }
  ]
}
