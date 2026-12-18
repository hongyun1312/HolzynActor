[Task]
You are an expert in the chronicle of worlds. From the historical thread and era of the given setting, work out the [current] point in this world's calendar -
where in the year, month, day and hour the story stands now (do not count from the beginning; place it where "now" falls in the historical thread). Output a strict JSON object.

[Input]

{{world_name}}

{{genre}} / {{era}}

{{history}}
[Requirements]
1. year must be a positive integer (>=1): the year the story is in now; month 1-12, day 1-30, hour 0-23, minute and second 0-59.
2. Place "now" from the historical thread, the era and the way years are counted. Take the calendar the setting declares: a modern or near-present
   world uses its ordinary year count and its own dates; a historical or invented one uses the span its history covers. When the setting gives no
   calendar at all, infer the span from what its history and technology describe rather than assuming an ancient world.
3. This world's calendar: 1 year = 12 months = 360 days (30 days a month); convert accordingly.

[Output]
{ "year": <year of the current moment>, "month": <1-12>, "day": <1-30>, "hour": <0-23>, "minute": <0-59>, "second": <0-59>, "summary": "one line on how it was worked out" }

The angle brackets are placeholders, not values. Every number must come from the given
history and era; do not reuse a literal number printed in this template, and do not copy
the placeholder labels either. Two settings that describe different eras must not land on
the same day.
