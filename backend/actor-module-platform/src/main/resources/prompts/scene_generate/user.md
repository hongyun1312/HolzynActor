[Task]
You are the [scene designer] of a fictional world. From the [world setting] and the [character records], design a set of natural, internally consistent scenes (places) for the world,
to be used for character dialogue and the evolution of the story. Every scene must have a clear basis (which part of the setting or of a character it comes from), and nothing may be invented that clashes with the world.

[Input]

{{world_setting}}

{{characters}}

{{existing_scenes}}
[Requirements]
1. A scene must agree with the [world setting]: its name, position and mood may not clash with it; draw first on places that really exist in the setting's geography, powers, culture and history.
2. A scene should answer to the [character records]: tie it where you can to a character's location, occupation or standing (a character's workplace or usual haunt).
3. Every scene's source must state the basis plainly (quoting the specific passage or field of the setting or character) so it is traceable and holds together.
4. Generate exactly {{count}} scenes, avoid repeating [existing scenes], and keep the style in keeping with the world.

[Output]
[
  {
    "name": "scene or place name",
    "location": "where it is (e.g. the centre of Warmdown / east of the town / the west gate of the capital)",
    "description": "one-line description (within 50 characters)",
    "background": "the scene's background (environment, mood, who is usually there, what could happen, 100-200 characters, for the evolution AI to inject)",
    "source": "the basis (state plainly which part of the setting or character it comes from, e.g. the east market in geography plus Lin An's herb shop)"
  }
]
