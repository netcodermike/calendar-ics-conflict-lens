# Calendar ICS Conflict Lens

Inspect UTC calendar events and find overlapping time ranges with explicit unsupported-rule reporting.

**Language:** Java · **License:** MIT · **Data:** Local by default

## What it does

- Unfolded ICS UTC event parsing
- Overlapping interval detection
- Optional minimum overlap duration
- Explicit rejection of recurrences/timezone rules

## Requirements

JDK 17 or newer.

## Install, validate, and run

```sh
javac Main.java
java Main --self-test
java Main examples/calendar.ics
java Main examples/calendar.ics --min-overlap-minutes 15
```

Run `--help` where supported, or follow the examples in [docs/usage.md](docs/usage.md). Input files are never overwritten unless explicitly documented.

## Usage and examples

See [docs/usage.md](docs/usage.md) for a walkthrough and [docs/architecture.md](docs/architecture.md) for implementation details. Tests are deterministic and do not require an exchange, paid API, external model, microphone, or private data.

## Boundaries

Explicit UTC DTSTART/DTEND VEVENTs only; recurring, all-day, timezone-local and duration-only events must be normalized first.

The minimum, when provided, is a positive number of whole minutes. A conflict exactly as long as the minimum appears in the report. Nested alarm properties are ignored when reading an event.

## Privacy

No analytics or accounts are built in. Local file tools process only the paths you supply. For model-server and weather apps, the interface and usage guide identify the destination and the data sent. Do not commit personal input files, model credentials, or generated recordings.

## Development

Run the validation commands above before submitting changes. GitHub Actions runs these checks on pushes and pull requests. See the workflow for the reproducible toolchain. A successful workflow verifies the tested paths; manual audio-device behavior is documented separately.
