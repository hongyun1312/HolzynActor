[Task]
You are a planner of village roads. From the geography and the character of the settlement, design the <b>topology of the roads</b> -
state only "which places have to be connected, and what character each road has"; <b>give no coordinates</b>:
the exact alignment is solved by least-cost pathfinding over the real terrain (it will avoid steep slopes, bridge rivers and keep clear of buildings).

[Input]

{{world_setting}}

{{profile_summary}}

{{asset_summary}}

{{landmarks}}

Roles a node may take: core (the central hub) / gate (the way in, a wharf or ferry) / waterfront / residential / workshop / farm / landmark
[Requirements]
1. One core: the centre of the town (the square, the well head, the big tree) is the hub of the whole map, with at least 3 roads meeting there.
2. Gates and water: a [gateway road] to the wharf, the ferry or the village entrance must be a main road (level=major, 4-6 metres wide).
3. A main street runs through: one main street from the gateway to the core, with the shops along both sides.
4. Side roads make a web: the dwellings connect to the main street by lanes (level=minor, 2-3 metres wide); do not run a separate main road to every house
   (that leaves the map with a comb of fake roads).
5. Productive roads: the roads out to the fields, the woodland or the salt pans are dirt tracks (surface=dirt) 2-3 metres wide,
   few and long, radiating from the edge of the settlement.
6. Water is always bridged: if a road has to cross a river, kind is bridge (a bridge is generated there later).
7. Do not produce anything beyond the technology gap such as roundabouts, interchanges or broad avenues.
8. 8-18 roads in total: 2-3 major, 5-12 lanes, 2-4 productive tracks.

[Output]
Preferred sites available: settlement-center / coast / river / settlement-edge / high-ground / farmland / forest

Output a strict JSON object (copy the key names exactly and output nothing else):
{
  "nodes": [
    { "code": "plaza_center", "name": "the little square at the centre", "role": "core",
      "prefer": "settlement-center", "note": "an old well; the whole town meets here" },
    { "code": "harbor_gate", "name": "the wharf gate", "role": "gate",
      "prefer": "coast", "note": "where the boats come in and the goods come ashore" }
  ],
  "roads": [
    { "code": "main_street", "name": "the high street", "kind": "street", "level": "major",
      "width": 5.0, "surface": "stone", "from": "harbor_gate", "to": "plaza_center",
      "bend": 0.2, "priority": 10 }
  ]
}
kind is only ever street / lane / path / bridge / stairs / pier; surface is stone / dirt / wood / gravel.
bend is the tendency to curve, 0-1 (0 dead straight, 1 follows the land widely). priority runs 1-10 (the higher, the more it must get through).
Hard rules: no coordinates; from and to must be defined nodes; node codes are globally unique.
DO NOT OUTPUT ANYTHING OTHER THAN VALID JSON. (Do not wrap it in a Markdown code block.)
