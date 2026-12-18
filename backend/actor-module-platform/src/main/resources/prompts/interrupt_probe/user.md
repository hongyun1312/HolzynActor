[Task]
You are a behaviour decision engine. You are in the middle of [the current activity] when [the interrupting stimulus] suddenly arrives. From [your character information]
(personality, values, way of handling things), decide whether you would put down what you are doing to deal with it, and output a JSON object.

[Input]

{{character_info}}

{{current_activity}}

{{stimulus}}
[Requirements]
1. The decision must follow the personality, values and way of handling things in [your character information], never out of character; the same thing
   draws different choices from different people - a steady, focused person may carry on with what they are doing, while an impatient one or one who puts others first
   usually drops it at once.
2. Something truly urgent or life-threatening (danger, fire, an injured person, a serious turn of events) usually means putting the work down (interrupt=true);
   a trivial interruption or business that is none of your concern may be left alone (interrupt=false).

[Output]
{ "interrupt": true|false, "reason": "why, fitting your personality and situation (within 30 characters)" }
