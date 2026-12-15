package app.arbplay.odds.web;

import app.arbplay.odds.config.PropLineProperties;
import app.arbplay.odds.model.ArbResult;
import app.arbplay.odds.model.MatchOdds;
import app.arbplay.odds.service.ArbitrageCalculator;
import app.arbplay.odds.service.OddsService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Controller
public class OddsController {

    private final OddsService oddsService;
    private final ArbitrageCalculator calculator;
    private final PropLineProperties props;

    public OddsController(OddsService oddsService, ArbitrageCalculator calculator, PropLineProperties props) {
        this.oddsService = oddsService;
        this.calculator = calculator;
        this.props = props;
    }

    @GetMapping("/")
    public String index(@RequestParam(required = false) Double stake,
                        @RequestParam(required = false) String bookmakers,
                        @RequestParam(required = false) List<String> bk,
                        @RequestParam(defaultValue = "false") boolean bkSel,
                        @RequestParam(defaultValue = "") String sport,
                        @RequestParam(defaultValue = "false") boolean onlyArbs,
                        @RequestParam(defaultValue = "date") String sort,
                        @RequestParam(defaultValue = "false") boolean includeLive,
                        @RequestParam(required = false) Integer maxAge,
                        @RequestParam(defaultValue = "false") boolean refresh,
                        Model model) {
        double totalStake = stake != null && stake > 0 ? stake : props.defaultStake();
        OddsService.Snapshot snapshot = oddsService.get(refresh);
        // key -> display name of every bookmaker in the loaded odds, sorted by name.
        Map<String, String> availableBookmakers = snapshot.odds().stream()
                .collect(Collectors.toMap(MatchOdds::bookmaker, MatchOdds::bookmakerTitle, (a, b) -> a, TreeMap::new))
                .entrySet().stream()
                .sorted(Map.Entry.comparingByValue(String.CASE_INSENSITIVE_ORDER))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, LinkedHashMap::new));
        String bookmakerText = bkSel
                ? checkedBookmakers(bk, availableBookmakers.keySet())
                : bookmakerText(bookmakers);
        Set<String> selected = allowed(bookmakerText);

        List<MatchOdds> filtered = filter(snapshot.odds().stream(), bookmakerText, maxAge)
                .filter(o -> sport.isEmpty() || sport.equals(o.sport()))
                .filter(o -> includeLive || !o.live())
                .toList();

        List<ArbResult> results = calculator.calculate(filtered, totalStake, props.groupByBookmaker()).stream()
                .filter(r -> !onlyArbs || r.isArbitrage())
                .sorted("profit".equals(sort) ? (a, b) -> 0 : BY_START_TIME) // calculator already sorts by S
                .toList();

        addCommon(model, snapshot, bookmakerText, maxAge, includeLive);
        model.addAttribute("results", results);
        model.addAttribute("oddsCount", filtered.size());
        model.addAttribute("arbCount", results.stream().filter(ArbResult::isArbitrage).count());
        Set<String> greek = props.bookmakers().stream()
                .map(k -> k.trim().toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        Map<String, String> greekBookmakers = new LinkedHashMap<>();
        Map<String, String> otherBookmakers = new LinkedHashMap<>();
        availableBookmakers.forEach((k, title) -> (greek.contains(k) ? greekBookmakers : otherBookmakers).put(k, title));
        model.addAttribute("availableBookmakers", availableBookmakers);
        model.addAttribute("greekBookmakers", greekBookmakers);
        model.addAttribute("otherBookmakers", otherBookmakers);
        model.addAttribute("missingGreekBookmakers",
                greek.stream().filter(k -> !availableBookmakers.containsKey(k)).sorted().toList());
        model.addAttribute("selectedBookmakers", selected.isEmpty() ? availableBookmakers.keySet() : selected);
        model.addAttribute("sports", props.sports());
        model.addAttribute("groups", props.groups());
        model.addAttribute("sport", sport);
        model.addAttribute("stake", totalStake);
        model.addAttribute("onlyArbs", onlyArbs);
        model.addAttribute("sort", sort);
        return "index";
    }

    /**
     * One match with all its odds. Uses the already loaded odds (no API call); the free bet
     * calculator runs in the browser on the odds embedded in the page, so it sends no requests.
     */
    @GetMapping("/match")
    public String match(@RequestParam String id,
                        @RequestParam(required = false) String bookmakers,
                        @RequestParam(defaultValue = "false") boolean includeLive,
                        @RequestParam(required = false) Integer maxAge,
                        Model model) {
        String bookmakerText = bookmakerText(bookmakers);
        OddsService.Snapshot snapshot = oddsService.cachedOnly();
        List<MatchOdds> event = filter(snapshot.odds().stream().filter(o -> o.eventId().equals(id)), bookmakerText, maxAge)
                .sorted(Comparator.comparing(MatchOdds::bookmakerTitle, String.CASE_INSENSITIVE_ORDER))
                .toList();

        Map<String, String> groups = props.groupByBookmaker();
        ArbResult best = event.isEmpty() ? null
                : calculator.calculate(event, 100, groups).stream().findFirst().orElse(null);
        Set<String> bestKeys = best == null ? Set.of()
                : best.bets().stream().map(b -> b.bookmaker() + "|" + b.outcome()).collect(Collectors.toSet());
        List<String> outcomes = Stream.of("1", "X", "2")
                .filter(o -> event.stream().anyMatch(m -> m.outcomes().containsKey(o)))
                .toList();

        // Data for the in-browser free bet calculator.
        List<Map<String, Object>> oddsData = event.stream().map(o -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("bk", o.bookmaker());
            row.put("title", o.bookmakerTitle());
            row.put("group", groups.get(o.bookmaker()));
            row.put("age", o.ageText());
            row.put("stale", o.ageSeconds() > 180);
            row.put("prices", o.outcomes());
            return row;
        }).toList();

        addCommon(model, snapshot, bookmakerText, maxAge, includeLive);
        model.addAttribute("id", id);
        model.addAttribute("event", event);
        model.addAttribute("first", event.isEmpty() ? null : event.get(0));
        model.addAttribute("outcomes", outcomes);
        model.addAttribute("best", best);
        model.addAttribute("bestKeys", bestKeys);
        model.addAttribute("groupByBookmaker", groups);
        model.addAttribute("calcData", Map.of("outcomes", outcomes, "odds", oddsData));
        return "match";
    }

    private void addCommon(Model model, OddsService.Snapshot snapshot, String bookmakerText,
                           Integer maxAge, boolean includeLive) {
        model.addAttribute("errors", snapshot.errors());
        model.addAttribute("fetchedAt", snapshot.fetchedAt());
        model.addAttribute("dailyRemaining", snapshot.dailyRemaining());
        model.addAttribute("bookmakers", bookmakerText);
        model.addAttribute("maxAge", maxAge);
        model.addAttribute("includeLive", includeLive);
    }

    /** Soonest match first, then most profitable; matches without a start time last. */
    private static final Comparator<ArbResult> BY_START_TIME = Comparator
            .comparing(ArbResult::startTime, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparingDouble(ArbResult::inverseSum);

    /** Sentinel for "no bookmaker checked": matches no bookmaker key. */
    private static final String NONE = "-";

    /** null = the Greek bookmakers from config, "" = all bookmakers. */
    private String bookmakerText(String bookmakers) {
        return bookmakers != null ? bookmakers : String.join(",", props.bookmakers());
    }

    /** The checkboxes of the front page: all checked = "" (all, also any bookmaker that appears later). */
    private static String checkedBookmakers(List<String> checked, Set<String> available) {
        if (checked == null || checked.isEmpty()) {
            return NONE;
        }
        Set<String> keys = checked.stream().map(s -> s.trim().toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        return keys.containsAll(available) ? "" : String.join(",", new TreeSet<>(keys));
    }

    /** Empty set = all bookmakers. */
    private static Set<String> allowed(String bookmakerText) {
        return Arrays.stream(bookmakerText.split(","))
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
    }

    private static Stream<MatchOdds> filter(Stream<MatchOdds> odds, String bookmakerText, Integer maxAgeMinutes) {
        Set<String> allowed = allowed(bookmakerText);
        return odds
                .filter(o -> allowed.isEmpty() || allowed.contains(o.bookmaker()))
                .filter(o -> maxAgeMinutes == null || maxAgeMinutes <= 0 || o.ageSeconds() <= maxAgeMinutes * 60L);
    }
}
