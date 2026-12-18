[Task]
You are the [world state recorder] of a fictional world. Generate [today's world frame] - describe only the state of the world
and its information input (weather, macro events, information packages, environmental change), and <b>never name an NPC or describe any character's behaviour</b>
(characters decide their own behaviour; the world layer supplies only pressures and information input). Output a strict JSON object.

[Input]

{{world_setting}}

{{previous_day_summary}}

{{locations}}

{{emergency_hint}}

{{ongoing_events}}

{{season_context}}

{{current_state}}
[Requirements]
1. Describe only world state (weather, events, news, environment); no NPC name and no character behaviour may appear.
2. Fit the given world setting and stay continuous with the previous day's frame (ongoing events may continue or wrap up; no sudden contradiction).
3. weather goes region by region for the known regions (one entry each); macro_events holds 1-3 entries; info_packages at most 5;
   environment_changes 0-2; use an empty array [] when there is nothing.
4. severity is an integer 1-5; reliability runs 0-1; the smaller spread_speed_days_per_km, the faster the spread;
   valid_until_day is the game-day number and must not be earlier than the current day.

[Output]
{ "gameDay": <the current game day>, "weather": { "region name": { "condition": "clear / overcast / rain / snow etc.", "temperature": 15, "wind": "direction and strength" } },
  "macro_events": [ { "event_id": "E1", "type": "event type", "location": "where it happens", "severity": 3,
     "summary": "event description (60-120 characters, only world state and effects, no character behaviour)", "start_day": <the current game day>, "duration_days": 5,
     "affected_area": ["affected region"] } ],
  "info_packages": [ { "info_id": "I1", "origin": "where the news comes from", "content": "the news or rumour that spreads (40-80 characters)",
     "reliability": 0.8, "spread_channels": ["traders", "couriers"], "spread_speed_days_per_km": 0.5,
     "valid_until_day": <the current game day plus duration_days>, "distortion_rules": ["distortion rule"],
     "visibility_condition": { "profession": ["merchants"], "affiliation": [], "location": [] } } ],
  "environment_changes": [ { "scene": "region", "change": "the change", "effect": "its effect" } ] }

The angle-bracket slots are placeholders, not values: take every day number from the current
game day in the input, and take the weather, event and news numbers from this day's situation.
