import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

public class Main {
    private static final DateTimeFormatter UTC = DateTimeFormatter
            .ofPattern("uuuuMMdd'T'HHmmss'Z'", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);
    private static final Set<String> EVENT_FIELDS = Set.of("UID", "DTSTART", "DTEND", "SUMMARY");
    private static final Set<String> UNSUPPORTED_RULES =
            Set.of("RRULE", "RDATE", "EXDATE", "EXRULE", "RECURRENCE-ID", "DURATION");

    record Event(String uid, String title, Instant start, Instant end) {}

    record Overlap(Event first, Event second, Instant start, Instant end) {
        String display() {
            return first.title() + " ↔ " + second.title() + " · " + start + " to " + end;
        }
    }

    static Instant instant(String value) {
        return LocalDateTime.parse(value, UTC).toInstant(ZoneOffset.UTC);
    }

    private static String unescapeText(String value) {
        StringBuilder decoded = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char current = value.charAt(i);
            if (current == '\\' && i + 1 < value.length()) {
                char next = value.charAt(i + 1);
                switch (next) {
                    case 'n', 'N' -> current = '\n';
                    case ',', ';', '\\' -> current = next;
                    default -> {
                        decoded.append(current);
                        continue;
                    }
                }
                i++;
            }
            decoded.append(current);
        }
        return decoded.toString();
    }

    private static int valueSeparator(String line) {
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char current = line.charAt(i);
            if (current == '"') quoted = !quoted;
            if (current == ':' && !quoted) return i;
        }
        return -1;
    }

    static List<Event> parse(String text) {
        String unfolded = text.replace("\r\n", "\n").replace('\r', '\n').replaceAll("\n[ \t]", "");
        if (unfolded.startsWith("\uFEFF")) unfolded = unfolded.substring(1);

        List<Event> events = new ArrayList<>();
        Deque<String> components = new ArrayDeque<>();
        Map<String, String> fields = new HashMap<>();
        Set<String> uids = new HashSet<>();

        for (String line : unfolded.split("\n")) {
            if (line.isBlank()) continue;
            int separator = valueSeparator(line);
            if (separator < 0) throw new IllegalArgumentException("Missing property value separator");
            String property = line.substring(0, separator).toUpperCase(Locale.ROOT);
            String value = line.substring(separator + 1);
            String name = property.split(";", 2)[0];

            if (property.equals("BEGIN")) {
                String component = value.toUpperCase(Locale.ROOT);
                if (component.equals("VEVENT") && !components.isEmpty()
                        && !components.peek().equals("VCALENDAR")) {
                    throw new IllegalArgumentException("Unexpected nested VEVENT");
                }
                components.push(component);
            } else if (property.equals("END")) {
                if (components.isEmpty() || !components.pop().equalsIgnoreCase(value)) {
                    throw new IllegalArgumentException("Mismatched END:" + value);
                }
                if (value.equalsIgnoreCase("VEVENT")) {
                    Event event = readEvent(fields, uids);
                    events.add(event);
                    if (events.size() > 10_000) throw new IllegalArgumentException("At most 10000 events");
                    fields.clear();
                }
            } else if ("VEVENT".equals(components.peek())) {
                if (UNSUPPORTED_RULES.contains(name)) {
                    throw new IllegalArgumentException("Recurring/duration rules unsupported; expand to explicit UTC events first");
                }
                if (!EVENT_FIELDS.contains(name)) continue;
                if ((name.equals("DTSTART") || name.equals("DTEND")) &&
                        !property.equals(name) && !property.equals(name + ";VALUE=DATE-TIME")) {
                    throw new IllegalArgumentException("Only UTC timestamps with trailing Z supported");
                }
                if (fields.putIfAbsent(name, value) != null) {
                    throw new IllegalArgumentException("Duplicate " + name + " in VEVENT");
                }
            }
        }
        if (!components.isEmpty()) throw new IllegalArgumentException("Unclosed " + components.peek());
        return events;
    }

    private static Event readEvent(Map<String, String> fields, Set<String> uids) {
        for (String name : List.of("UID", "DTSTART", "DTEND")) {
            if (!fields.containsKey(name) || fields.get(name).isBlank()) {
                throw new IllegalArgumentException("Missing " + name);
            }
        }
        Instant start = instant(fields.get("DTSTART").toUpperCase(Locale.ROOT));
        Instant end = instant(fields.get("DTEND").toUpperCase(Locale.ROOT));
        String uid = unescapeText(fields.get("UID"));
        if (!end.isAfter(start) || !uids.add(uid)) {
            throw new IllegalArgumentException("Invalid range or duplicate UID");
        }
        return new Event(uid, unescapeText(fields.getOrDefault("SUMMARY", "Untitled")), start, end);
    }

    static long reportConflicts(List<Event> events, Duration minimum, Consumer<Overlap> report) {
        List<Event> sorted = new ArrayList<>(events);
        sorted.sort(Comparator.comparing(Event::start));
        long count = 0;
        for (int i = 0; i < sorted.size(); i++) {
            Event first = sorted.get(i);
            for (int j = i + 1; j < sorted.size(); j++) {
                Event second = sorted.get(j);
                if (!second.start().isBefore(first.end())) break;
                Instant end = first.end().isBefore(second.end()) ? first.end() : second.end();
                if (Duration.between(second.start(), end).compareTo(minimum) < 0) continue;
                report.accept(new Overlap(first, second, second.start(), end));
                count++;
            }
        }
        return count;
    }

    private static void selfTest() {
        String eventText = """
                begin:vcalendar
                begin:vevent
                uid:1
                dtstart;value=date-time:20260101T100000Z
                dtend:20260101T110000Z
                summary;altrep="https://example.com/summary":First\\, plan
                 ning
                begin:valarm
                duration:PT5M
                end:valarm
                end:vevent
                end:vcalendar
                """;
        Event first = parse("\uFEFF" + eventText).get(0);
        if (!first.title().equals("First, planning")) throw new AssertionError(first);
        Event second = new Event("2", "Two", Instant.parse("2026-01-01T10:30:00Z"), Instant.parse("2026-01-01T12:00:00Z"));
        Event touching = new Event("3", "Three", first.end(), second.end());
        List<Overlap> printed = new ArrayList<>();
        if (reportConflicts(List.of(first, second, touching), Duration.ZERO, printed::add) != 2
                || !printed.get(0).end().equals(first.end())
                || reportConflicts(List.of(first, second), Duration.ofMinutes(30), ignored -> {}) != 1
                || reportConflicts(List.of(first, second), Duration.ofMinutes(31), ignored -> {}) != 0
                || reportConflicts(List.of(first, touching), Duration.ZERO, ignored -> {}) != 0) {
            throw new AssertionError("Incorrect overlap bounds");
        }

        for (String invalidProperty : List.of("rrule:FREQ=DAILY", "RECURRENCE-ID:20260101T100000Z",
                "UID:duplicate", "DTSTART;TZID=America/New_York:20260101T100000")) {
            try {
                parse(eventText.replace("end:vevent", invalidProperty + "\nend:vevent"));
                throw new AssertionError("Accepted invalid property " + invalidProperty);
            } catch (IllegalArgumentException expected) {
                // Explicitly rejected.
            }
        }
        System.out.println("Calendar parsing, overlap boundaries and minimum overlap checks passed");
    }

    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("--self-test")) {
            selfTest();
            return;
        }
        try {
            Duration minimum = Duration.ZERO;
            if (args.length == 3 && args[1].equals("--min-overlap-minutes")) {
                int minutes = Integer.parseInt(args[2]);
                if (minutes < 1) throw new IllegalArgumentException("Minimum overlap must be at least 1 minute");
                minimum = Duration.ofMinutes(minutes);
            } else if (args.length != 1) {
                throw new IllegalArgumentException("Usage: java Main calendar.ics [--min-overlap-minutes N]");
            }
            List<Event> events = parse(Files.readString(Path.of(args[0])));
            System.out.println("CALENDAR CONFLICT LENS · " + events.size() + " explicit UTC events\n");
            long overlaps = reportConflicts(events, minimum, overlap -> System.out.println(overlap.display()));
            System.out.println("\nConflicts: " + overlaps);
        } catch (IOException | DateTimeException | IllegalArgumentException failure) {
            System.err.println(failure.getMessage());
            System.exit(2);
        }
    }
}