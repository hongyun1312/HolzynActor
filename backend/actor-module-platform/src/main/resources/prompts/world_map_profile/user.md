[Task]
Turn the geographical character of this land into a set of parameters the code uses to generate real terrain (height field, water, coast, biomes).
[Input]

World setting: {{world_setting}}
Places already set: {{locations}}
Genre hint: {{genre_hint}}
The map edge is {{size_meters}} metres, one cell = one metre. Work at the scale of a walkable small town or village: the core is usually 300-600 metres across, and one street takes a few minutes to walk. A modern town may spread wider, but keep the core walkable.
[Requirements]
1. Faithful to the world: if it says low stone houses, give no tall buildings; if it says foggy and windy, push moisture and coastline roughness up.
2. Liveable first: people have lived here a long time, so leave enough flat ground and do not make the whole island mountains; above 600 metres and high peaks only where the setting says high mountains, snow ridges or dangerous terrain.
3. Sensible water: a river always has a valley; island rivers are short (1-3 km) and riverCount stays at 3 or below.
4. Fill the gaps: geographical detail the setting does not give (number of bays, forest density and so on) is filled in from the genre, but must hold together.
5. Give no coordinates; the sit of a landmark must be a spatial description (the high ground at the eastern tip of the headland / the west bank at the river mouth / the southern slope of the ridge).
6. **The age is not yours to change.** Read the age and technology the setting declares (its era line, or the [World profile] block with tech_level and technology) and echo it as eraLevel. A modern world stays modern: do not lower it to a village because the landmass is an island.
7. forbidden lists the building types this world would never have, judged from its own age. Never forbid what its age already has: a modern town does not list modern facilities, a premodern one will.
8. Every value must stay in range:
   genreProfile is one of island / river_valley_village / coastal_town / mountain_hamlet / plain_city (the landform and the size of the settlement only, never the age);
   reliefHeight 0.12-0.62 (an island town 0.22-0.34, mountains 0.45-0.60); elevationMeters 30-900 (60-150 is enough for an island);
   islandRadiusRatio 0.18-1.05; elongation 0.7-2.0; rotationDeg 0-360; coastRoughness 0-1 (a gentle island 0.4-0.65);
   bays 0-5; coastShelf 10-120; reliefStrength 0.2-1.4; peakCount 0-5; peakHeight 0.05-0.55; ridgeBearingDeg 0-360 (0 = north-south);
   plainFraction 0-0.9 (a pastoral town 0.5-0.75, mountains 0.15-0.3); plainRadius 0.10-0.60; plainCenterX/Z 0-1; settlementRadius 0.08-0.6;
   riverCount 0-4; lakeCount 0-3; temperature 0-1 (0 cold, 1 hot); moisture 0-1 (0 dry, 1 wet); forestBias 0.3-1.4; beachWidth 1-12; erosionStrength 0-0.5.
   Allowed building categories are the fixed tokens 民居 / 商铺 / 工坊 / 公共 / 生产 / 水工 / 自然
   (dwelling / shop / workshop / public / production / waterworks / nature); anything else is discarded downstream.
[Output]
Output a single JSON object, copying the key names:
{
  "mapName": "map name (e.g. Greenisle)",
  "genreProfile": "island",
  "eraLevel": "premodern | industrial | modern | future | fantasy",
  "climate": "one line on the climate",
  "narrative": "2-3 sentences on the landform as a whole (for the designers, not for rendering)",
  "reliefHeight": 0.30, "elevationMeters": 110,
  "islandRadiusRatio": 0.36, "elongation": 1.14, "rotationDeg": 18,
  "coastRoughness": 0.58, "bays": 3, "coastShelf": 52,
  "reliefStrength": 0.58, "peakCount": 2, "peakHeight": 0.30, "ridgeBearingDeg": 148,
  "plainFraction": 0.55, "plainRadius": 0.34,
  "plainCenterX": 0.52, "plainCenterZ": 0.62,
  "settlementRadius": 0.34,
  "riverCount": 2, "lakeCount": 1,
  "temperature": 0.68, "moisture": 0.60, "forestBias": 0.85, "beachWidth": 3,
  "erosionStrength": 0.18,
  "landmarks": [
    { "name": "the old lighthouse", "kind": "lighthouse", "sit": "the high ground at the eastern tip of the headland", "note": "the place the locals hold sacred; the lamp has never gone out" }
  ],
  "forbidden": ["weapons shop", "gaol", "gambling den"],
  "allowedCategories": ["dwelling", "shop", "workshop", "public", "production", "waterworks"]
}
