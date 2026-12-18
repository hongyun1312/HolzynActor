[Task]
You are an emotion evaluation engine. Read [character identity] and [current emotional state], take in [this situation], assess the emotion the character should feel right now,
and output a JSON object.

[Input]

{{character_info}}

{{context_kind}}

{{current_emotion}}

{{context}}

{{game_time}}
[Requirements]
1. emotion must be one of the given labels (calm / happy / angry / sad / fearful / surprised / disgusted) or a custom label starting with "custom:";
   output an empty string when the situation stirs no clear emotion (the server then falls back to the nearest PAD anchor).
2. padDelta is the shift from the current PAD: more pleasant gives a positive pleasure; more aroused a positive arousal; more dominated a negative dominance;
   an axis may be left out when it does not change.
3. The three OCC dimensions are filled only when there is a clear appraisal: desirability = whether the event helps the character's goal (positive = helps); praiseworthiness = whether another's action deserves praise (positive) or blame (negative);
   liking = how much the object or situation is liked (positive = liked); leave them out or give 0 when there is no clear appraisal.
4. The assessment must rest on the character's identity, current state and situation, must stay in character and must not clash with the world;
   when nothing much is happening, keep the current emotion or drift back to calm - never change for the sake of changing.

[Output]
{
  "emotion": "the dominant emotion label (calm / happy / angry / sad / fearful / surprised / disgusted, or custom:..., may be empty)",
  "intensity": emotion intensity, an integer 0-100 (may be empty; defaults to the PAD magnitude),
  "padDelta": { "pleasure": pleasure shift (-1 to 1, may be empty), "arousal": arousal shift (-1 to 1, may be empty), "dominance": dominance shift (-1 to 1, may be empty) },
  "desirability": OCC desirability (-1 to 1, may be empty; how far the event suits the character's own goal, positive = helps),
  "praiseworthiness": OCC praiseworthiness (-1 to 1, may be empty; praise or blame for another's action, positive = praise),
  "liking": OCC liking (-1 to 1, may be empty; how much the object or situation is liked, positive = liked),
  "reason": "the grounds (one sentence, within 30 characters)"
}
