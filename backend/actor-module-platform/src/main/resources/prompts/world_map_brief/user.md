[Task]
Turn the world setting, the places already fixed and the list of homes into the contract the map generator works from: which regions this land divides into, in which direction each lies, which built facilities must appear on the map, and how big the settlement should be.
[Input]

World setting: {{world_setting}}
Places: {{locations}}
Homes: {{homes}}
[Requirements]
1. Describe direction, region, facility and scale only, and never give a coordinate - the coordinates are solved on the terrain by code.
2. Regions follow landform and function (hills, woodland, tidal flats, bay, headland, settlement, creek, ridge, farmland ...); bearing 0 = due north, clockwise; they must cover all directions rather than bunching on one side.
3. Facilities come only from built places, in the age the setting declares: an older world offers lighthouse, ferry crossing or wharf, market square, council hall, school, apothecary, smithy, general store, teahouse, granary, mill, well, boathouse, drying floor, shrine (where the world allows it); a modern world offers the harbour terminal and its cranes, the fish market and the cold store, the primary school, the clinic or hospital, the town hall, the police or fire station, the supermarket, the fuel station, the bus stop, the power substation, the water works, the mobile mast, blocks of flats; natural features (mountains, rivers, lakes, the sea and islands themselves) get no buildings.
4. Each place maps to at most one facility; anchorLocation must copy the original name from the place list, and stays empty when there is none.
5. Sense of scale: with only a dozen or so households this is a "small village / small island town", and the total number of facilities is roughly "the number of built places plus 3-6 necessary public facilities" - never invent dozens of them.
6. Sizes in real metres: a dwelling 6-12 wide, a shopfront 5-10, a lighthouse base 5-8, a ferry platform 8-16, a square 15-30 a side. Heights follow the age: premodern mostly 1-2 storeys (a lighthouse may be 2-3), industrial up to 6, modern as tall as the setting's own town already builds - never taller and never shorter.
7. Regions the setting does not mention may be filled in from the genre, but must sit consistently with the places already given.
8. Invent no places; householdSize defaults to 3.
[Output]
Output a single JSON object, copying the key names:
{
  "terrainFamily": "ISLAND",
  "regions": [
    { "code": "hills_north", "name": "northern hills", "kind": "HILLS",
      "bearingDeg": 350, "radialFrom": 0.15, "radialTo": 0.85,
      "elevationBias": 0.5, "treeDensity": 0.7, "moistureBias": 0.1 }
  ],
  "settlement": { "centerBearingDeg": 170, "radiusM": 160, "slopeMax": 0.18 },
  "facilities": [
    { "code": "lighthouse", "name": "the everburning light", "kind": "lighthouse",
      "anchorLocation": "the everburning light", "role": "public",
      "frontageM": 7, "depthM": 7, "floors": 2 }
  ],
  "householdSize": 3,
  "forbidden": ["weapons shop", "gaol", "gambling den"],
  "allowedCategories": ["dwelling", "shop", "workshop", "public", "production", "waterworks"]
}
Value notes: kind is one of HILLS/FOREST/MUDFLAT/BAY/CAPE/SETTLEMENT/CREEK/RIDGE/FIELD/BEACH; role is one of public/shop/workshop/production/waterworks; bearingDeg runs 0-360; radialFrom and radialTo run 0-1 relative to half the map edge; elevationBias and moistureBias run -1 to 1.
