# Using Calendar ICS Conflict Lens

## Quick start

Run `java Main calendar.ics`. Supported events need unique UID, DTSTART and DTEND as YYYYMMDDTHHMMSSZ. Events touching at an endpoint do not conflict. Unsupported recurrence/timezone rules fail explicitly.

Use `java Main calendar.ics --min-overlap-minutes 15` to list only overlaps of at least fifteen minutes. The total counts the rows listed.

## Supported workflow

1. Unfolded ICS UTC event parsing.
2. Overlapping interval detection.
3. Explicit rejection of recurrences/timezone rules.

## Validation and troubleshooting

Run the commands in the README. Invalid inputs produce explicit errors rather than silently changing the requested operation. Browser audio requires a user gesture; microphone apps require HTTPS or localhost and permission. For file tools, supply supported input formats and writable output directories.

## Limitations

Explicit UTC DTSTART/DTEND VEVENTs only; recurring, all-day, timezone-local and duration-only events must be normalized first.

Tests use synthetic fixtures. These tests do not certify hardware compatibility, real-world forecast quality, trained-model accuracy, or production suitability for every input.
