package me.napim.gomod.features;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Bounded, client-independent interpretation of raw Roulette packet observations. */
public final class BlitzRouletteTrace {
    private static final Pattern IGN = Pattern.compile("[A-Za-z0-9_]{3,16}");
    private static final Pattern USE = Pattern.compile("^(?:Picking a random future dead-player\\s+)?([A-Za-z0-9_]{3,16})(?: BLITZ!|! BLITZ STAR!) Roulette!?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern ROLL = Pattern.compile("^ROLLING FOR ([A-Za-z0-9_]{3,16})['\u2019]S ROULETTE BLITZ$", Pattern.CASE_INSENSITIVE);
    private static final Pattern DEATH = Pattern.compile("^DIED FROM ([A-Za-z0-9_]{3,16})['\u2019]S ROULETTE BLITZ$", Pattern.CASE_INSENSITIVE);
    private static final Pattern WINNER = Pattern.compile("^([A-Za-z0-9_]{3,16}) is the (?:\\(un\\)|un)?lucky winner!$", Pattern.CASE_INSENSITIVE);
    private static final Pattern SELF = Pattern.compile("^The fool ([A-Za-z0-9_]{3,16}) killed himself!$", Pattern.CASE_INSENSITIVE);
    private static final int MAX_EVENTS = 4096, MAX_CHARS = 600000, MAX_ROUNDS = 16;
    private final List<Event> events = new ArrayList<Event>();
    private final List<Round> rounds = new ArrayList<Round>();
    private Round active;
    private Event lastTitle;
    private int chars;
    public boolean full;

    public static final class Event {
        public final long ms;
        public final String kind, raw;
        public Event(long ms, String kind, String raw) {
            this.ms = ms; this.kind = safe(kind, 32); this.raw = safe(raw, "TAB".equals(kind) ? 8192 : 768);
        }
    }

    public static final class Player {
        public final String name, uuid, mode, team, teamName;
        public final Integer kills;
        public final boolean deadHint;
        public final int tabIndex, visualTabIndex, entityIndex;
        public final Float health;
        public Player(String name, String uuid, String mode, String team, Integer kills,
                      boolean deadHint, int tabIndex, int entityIndex, Float health) {
            this(name, uuid, mode, team, kills, deadHint, tabIndex, tabIndex, "", entityIndex, health);
        }
        public Player(String name, String uuid, String mode, String team, Integer kills,
                      boolean deadHint, int tabIndex, int visualTabIndex, String teamName,
                      int entityIndex, Float health) {
            this.name = safe(name, 32); this.uuid = safe(uuid, 40); this.mode = safe(mode, 24);
            this.team = safe(team, 128); this.teamName = safe(teamName, 64); this.kills = kills;
            this.deadHint = deadHint; this.tabIndex = tabIndex; this.visualTabIndex = visualTabIndex;
            this.entityIndex = entityIndex; this.health = health;
        }
        boolean possibleLiving() { return !deadHint && !"SPECTATOR".equalsIgnoreCase(mode); }
    }

    private static final class Frame {
        final Event event;
        String phase;
        Frame(Event event, String phase) { this.event = event; this.phase = phase; }
    }

    public static final class Snapshot {
        public final long ms;
        public final String context, issue;
        public final List<Player> players;
        public Snapshot(long ms, String context, List<Player> players, String issue) {
            this.ms = ms; this.context = safe(context, 1024); this.issue = safe(issue, 256);
            this.players = Collections.unmodifiableList(new ArrayList<Player>(players.subList(0, Math.min(128, players.size()))));
        }
    }

    private static final class Round {
        final int id;
        final long start;
        final List<Frame> names = new ArrayList<Frame>();
        Snapshot activation, result, firstObservation;
        final String startSignal;
        String activator = "unknown", phase = "rolling", winner, finalTitle, end;
        boolean startObserved, selfKill;
        long resultAt, finalTitleAt = -1L;
        Round(int id, long start, Snapshot snapshot, boolean startObserved, String startSignal) {
            this.id = id; this.start = start; this.firstObservation = snapshot;
            this.activation = startObserved ? snapshot : null; this.startObserved = startObserved; this.startSignal = startSignal;
        }
    }

    public static boolean isRelevantChat(String raw) {
        String text = plain(raw);
        return text.equalsIgnoreCase("Picking a random future dead-player") || USE.matcher(text).matches()
                || WINNER.matcher(text).matches() || SELF.matcher(text).matches();
    }

    public void accept(Event event, Snapshot priorObservation) {
        if (full) return;
        if (events.size() >= MAX_EVENTS || chars + event.raw.length() > MAX_CHARS) { full = true; return; }
        events.add(event); chars += event.raw.length();
        String text = plain(event.raw);
        if ("CLEAR".equals(event.kind) || "RESET".equals(event.kind)) {
            lastTitle = null;
            if (active != null) active.phase = "hud-cleared";
        } else if ("TITLE".equals(event.kind)) {
            lastTitle = event;
            recordName(active, event);
        } else if ("SUBTITLE".equals(event.kind)) {
            Matcher roll = ROLL.matcher(text), death = DEATH.matcher(text);
            if (roll.matches()) {
                Round round = active != null && active.end == null && active.winner != null
                        ? active : begin(event, priorObservation, roll.group(1), true);
                if (round != null) { round.phase = "rolling"; attachPreviousTitle(round, event.ms); }
            } else if (text.equalsIgnoreCase("SELECTED PLAYER WILL DIE")) {
                Round round = begin(event, priorObservation, null, false);
                if (round != null) { round.phase = "selected"; attachPreviousTitle(round, event.ms); }
            } else if (death.matches()) {
                Round round = begin(event, priorObservation, death.group(1), false);
                if (round != null) {
                    round.phase = "death";
                    attachPreviousTitle(round, event.ms);
                    if (lastTitle != null && event.ms - lastTitle.ms <= 2000 && IGN.matcher(plain(lastTitle.raw)).matches()) {
                        round.finalTitle = plain(lastTitle.raw);
                        round.finalTitleAt = event.ms;
                    }
                }
            } else if (!text.isEmpty() && active != null) {
                active.phase = "unrelated-subtitle";
            }
        } else if ("CHAT".equals(event.kind)) {
            Matcher use = USE.matcher(text), winner = WINNER.matcher(text), self = SELF.matcher(text);
            if (text.equalsIgnoreCase("Picking a random future dead-player")) {
                begin(event, priorObservation, null, true);
            } else if (use.matches()) {
                begin(event, priorObservation, use.group(1), true);
            } else if (winner.matches()) {
                Round round = active;
                if (round != null && round.winner != null && round.winner.equalsIgnoreCase(winner.group(1))
                        && event.ms - round.resultAt < 5000) return;
                if (round == null || round.end != null) round = begin(event, null, null, false);
                if (round != null) {
                    round.winner = winner.group(1); round.resultAt = event.ms; round.result = priorObservation;
                }
            } else if (self.matches() && active != null && active.end == null) {
                active.selfKill = true;
                if ("unknown".equals(active.activator)) active.activator = self.group(1);
            }
        }
    }

    private Round begin(Event event, Snapshot snapshot, String activator, boolean observedStart) {
        if (active != null && active.end == null && active.winner == null
                && (activator == null || "unknown".equals(active.activator) || active.activator.equalsIgnoreCase(activator))) {
            if (activator != null && "unknown".equals(active.activator)) active.activator = activator;
            return active;
        }
        if (active != null && active.end == null && active.winner != null && !observedStart) return active;
        if (active != null && active.end == null) active.end = active.winner == null ? "another activation" : "confirmed winner";
        if (rounds.size() >= MAX_ROUNDS) { full = true; return null; }
        // A rolling subtitle may be the first packet we saw after joining mid-roll.
        // Only a use/prelude chat signal supplies an activation observation for rule comparisons.
        active = new Round(rounds.size() + 1, event.ms, snapshot,
                observedStart && "CHAT".equals(event.kind), event.kind);
        if (activator != null) active.activator = activator;
        rounds.add(active);
        return active;
    }

    private void attachPreviousTitle(Round round, long now) {
        if (lastTitle != null && now - lastTitle.ms >= 0 && now - lastTitle.ms <= 1500) recordName(round, lastTitle);
    }

    private void recordName(Round round, Event event) {
        if (round == null || round.end != null || "hud-cleared".equals(round.phase)
                || "unrelated-subtitle".equals(round.phase) || !IGN.matcher(plain(event.raw)).matches()) return;
        if (round.names.isEmpty() || round.names.get(round.names.size() - 1).event != event) {
            round.names.add(new Frame(event, round.phase));
        } else {
            round.names.get(round.names.size() - 1).phase = round.phase;
        }
        if ("death".equals(round.phase)) {
            round.finalTitle = plain(event.raw);
            round.finalTitleAt = event.ms;
        }
    }

    public void tick(long now) {
        if (active == null || active.end != null) return;
        if (active.winner != null && now - active.resultAt >= 2000) active.end = "confirmed winner";
        else if (active.winner == null && now - active.start >= 45000) active.end = "45s without a winner announcement";
    }

    public void worldChanged(long now, String world) {
        accept(new Event(now, "WORLD", world), null);
        if (active != null && active.end == null) active.end = active.winner == null ? "world changed; incomplete" : "world changed after winner";
        active = null; lastTitle = null;
    }

    public boolean isRolling() { return active != null && active.end == null; }
    public int roundCount() { return rounds.size(); }
    public int finishedCount() { int n = 0; for (Round round : rounds) if (round.end != null) n++; return n; }
    public int winnerCount() { int n = 0; for (Round round : rounds) if (round.winner != null) n++; return n; }

    public List<String> latestRoundChatSummary() {
        if (rounds.isEmpty()) return Collections.singletonList("No Roulette round observed yet.");
        Round round = rounds.get(rounds.size() - 1);
        RoundAnalysis analysis = new RoundAnalysis(round);
        String winner = round.winner != null ? round.winner : (round.finalTitle != null ? round.finalTitle : "pending");
        Player winnerRef = analysis.refByName.get(winner);
        Integer winnerLivingRank = analysis.livingRankByName.get(winner);
        StringBuilder winnerTab = new StringBuilder();
        if (winnerLivingRank != null) winnerTab.append("visual TAB #").append(winnerLivingRank).append('/').append(analysis.livingPoolSize);
        else if (winnerRef != null && winnerRef.visualTabIndex >= 0) winnerTab.append("visual TAB idx ").append(winnerRef.visualTabIndex);
        else winnerTab.append("visual TAB ?");

        String line1 = "Round #" + round.id + ": " + round.activator + " -> " + winner + " (" + winnerTab + ") | anim "
                + (analysis.animDurationMs >= 0 ? analysis.animDurationMs + "ms" : "n/a")
                + " (total " + (analysis.totalDurationMs >= 0 ? analysis.totalDurationMs + "ms" : "n/a") + ") | "
                + analysis.totalFrames + " frames (" + analysis.rollingFrames + " roll, "
                + analysis.selectedFrames + " sel, " + analysis.deathFrames + " death)";

        StringBuilder line2 = new StringBuilder();
        if (analysis.firstShownName == null) {
            line2.append("First shown: none | Repeats: 0 | Shows: none");
        } else {
            Integer firstRank = analysis.livingRankByName.get(analysis.firstShownName);
            Player firstRef = analysis.refByName.get(analysis.firstShownName);
            String firstTab = firstRank != null ? "#" + firstRank + "/" + analysis.livingPoolSize
                    : (firstRef != null && firstRef.visualTabIndex >= 0 ? "idx " + firstRef.visualTabIndex : "?");
            line2.append("First shown: ").append(analysis.firstShownName).append(" (TAB ").append(firstTab)
                    .append(") | Repeats: ").append(analysis.consecutiveRepeats).append(" | Shows: ");
            int shownEntries = 0;
            int totalShownPlayers = 0;
            for (DisplayStat stat : analysis.stats) if (stat.totalShows > 0) totalShownPlayers++;
            if (totalShownPlayers == 0) {
                line2.append("none");
            } else {
                for (DisplayStat stat : analysis.stats) {
                    if (stat.totalShows <= 0) continue;
                    if (shownEntries >= 8) {
                        line2.append(", +").append(totalShownPlayers - shownEntries).append(" more");
                        break;
                    }
                    if (shownEntries > 0) line2.append(", ");
                    line2.append(stat.name).append('=').append(stat.preDeathShows);
                    shownEntries++;
                }
            }
        }
        List<String> lines = new ArrayList<String>(2);
        lines.add(line1);
        lines.add(line2.toString());
        return Collections.unmodifiableList(lines);
    }

    public String report(String environment, String reason, long now, int dropped) {
        StringBuilder out = new StringBuilder(8192);
        out.append("gomod Roulette debug v2\n").append(environment).append("\nreason=").append(reason)
                .append(" elapsed_ms=").append(now).append(" rounds=").append(rounds.size())
                .append(" confirmed_winners=").append(winnerCount()).append(" dropped_events=").append(dropped)
                .append(" buffer_full=").append(full).append('\n');
        out.append("Evidence: raw inbound packet text captured before gomod's shared display/disguise handlers.\n")
                .append("Server RNG, seed, internal eligible set and selection time are unavailable. A random choice made before animation is still random.\n")
                .append("TAB and loaded-entity orders are client observations, not the server's internal list. UUIDs may be Hypixel nick UUIDs.\n")
                .append("Kills are client-tracked match kills, never lifetime kills; unknown values remain unknown. Alive/dead filtering is a hint.\n")
                .append("Coincidences or a repeating animation do not establish a targeting rule. Several independently observed rounds are needed.\n\n");
        Map<String, int[]> aggregate = new LinkedHashMap<String, int[]>();
        for (Round round : rounds) {
            RoundAnalysis analysis = new RoundAnalysis(round);
            out.append("ROUND ").append(round.id).append(" start_ms=").append(round.start)
                    .append(" start_signal=").append(round.startSignal)
                    .append(" activation_observed=").append(round.startObserved).append(" activator=").append(round.activator)
                    .append(" winner_chat=").append(round.winner == null ? "not observed" : round.winner)
                    .append(" final_death_title=").append(round.finalTitle == null ? "not observed" : round.finalTitle)
                    .append(" self_kill_line=").append(round.selfKill).append(" end=").append(round.end == null ? "recording" : round.end).append('\n');
            if (round.winner != null && round.finalTitle != null) out.append("winner_vs_final_title=")
                    .append(round.winner.equalsIgnoreCase(round.finalTitle) ? "agree" : "DIFFER (inspect raw timeline)").append('\n');
            snapshot(out, "activation_observation", round.activation, round.start);
            if (round.activation == null && round.firstObservation != null) snapshot(out, "first_signal_observation", round.firstObservation, round.start);
            snapshot(out, "result_observation", round.result, round.resultAt);
            analyse(out, round, aggregate);
            appendTiming(out, round, analysis);
            appendPlayerDisplayCounts(out, analysis);
            out.append("displayed_names (server packet times; dt includes network delay):\n");
            long previous = -1;
            int prevVisualTab = -1;
            List<String> changed = new ArrayList<String>();
            for (int i = 0; i < round.names.size(); i++) {
                Frame frame = round.names.get(i);
                String plain = plain(frame.event.raw);
                Player refPlayer = analysis.refByName.get(plain);
                int visualTab = refPlayer == null ? -1 : refPlayer.visualTabIndex;
                String tabDelta = visualTab >= 0 && prevVisualTab >= 0 ? String.valueOf(visualTab - prevVisualTab) : "n/a";
                out.append("  #").append(i + 1).append(" t=").append(frame.event.ms)
                        .append(" rel=").append(frame.event.ms - analysis.firstTitleMs)
                        .append(" dt=").append(previous < 0 ? "n/a" : frame.event.ms - previous)
                        .append(" phase=").append(frame.phase)
                        .append(" name=").append(plain)
                        .append(" visual_tab=").append(visualTab < 0 ? "?" : visualTab)
                        .append(" tab_delta=").append(tabDelta).append('\n');
                previous = frame.event.ms;
                if (visualTab >= 0) prevVisualTab = visualTab;
                if (changed.isEmpty() || !changed.get(changed.size() - 1).equalsIgnoreCase(plain)) changed.add(plain);
            }
            out.append("animation_exact_repeat_period=").append(period(changed)).append(" (0=no exact repeat; not a winner predictor)\n\n");
        }
        out.append("HYPOTHESIS COUNTS (fully observed comparisons only; ties count as matches):\n");
        for (Map.Entry<String, int[]> entry : aggregate.entrySet()) out.append("  ").append(entry.getKey()).append(" matches=")
                .append(entry.getValue()[0]).append('/').append(entry.getValue()[1]).append('\n');
        out.append("No probability or fairness conclusion is made from these counts.\n\nRAW TIMELINE:\n");
        for (Event event : events) out.append("t=").append(event.ms).append(" ").append(event.kind).append(' ').append(event.raw).append('\n');
        return out.toString();
    }

    private static void appendTiming(StringBuilder out, Round round, RoundAnalysis analysis) {
        out.append("animation_timing:\n");
        out.append("  total_frames=").append(analysis.totalFrames)
                .append(" rolling_frames=").append(analysis.rollingFrames)
                .append(" selected_frames=").append(analysis.selectedFrames)
                .append(" death_frames=").append(analysis.deathFrames)
                .append(" pre_death_frames=").append(analysis.preDeathFrames).append('\n');
        out.append("  activation_to_first_title_ms=").append(analysis.activationToFirstTitleMs >= 0 ? analysis.activationToFirstTitleMs : "n/a")
                .append(" first_title_to_final_death_ms=").append(analysis.animDurationMs >= 0 ? analysis.animDurationMs : "n/a")
                .append(" activation_to_winner_chat_ms=").append(analysis.activationToWinnerChatMs >= 0 ? analysis.activationToWinnerChatMs : "n/a")
                .append(" activation_to_final_death_ms=").append(analysis.activationToFinalDeathMs >= 0 ? analysis.activationToFinalDeathMs : "n/a")
                .append(" winner_chat_to_final_death_ms=").append(analysis.winnerChatToFinalDeathMs >= 0 ? analysis.winnerChatToFinalDeathMs : "n/a")
                .append('\n');
        String[] phases = {"rolling", "selected", "death"};
        for (String phase : phases) {
            int count = 0;
            long firstMs = -1L, lastMs = -1L;
            long dtMin = Long.MAX_VALUE, dtMax = Long.MIN_VALUE, dtSum = 0L;
            int dtCount = 0;
            for (int i = 0; i < round.names.size(); i++) {
                Frame frame = round.names.get(i);
                if (!phase.equals(frame.phase)) continue;
                count++;
                if (firstMs < 0) firstMs = frame.event.ms;
                lastMs = frame.event.ms;
                if (i > 0) {
                    long dt = frame.event.ms - round.names.get(i - 1).event.ms;
                    if (dt < dtMin) dtMin = dt;
                    if (dt > dtMax) dtMax = dt;
                    dtSum += dt;
                    dtCount++;
                }
            }
            if (count > 0) {
                out.append("  phase=").append(phase).append(" frames=").append(count)
                        .append(" start_rel_ms=").append(firstMs - analysis.firstTitleMs)
                        .append(" end_rel_ms=").append(lastMs - analysis.firstTitleMs)
                        .append(" span_ms=").append(lastMs - firstMs)
                        .append(" dt_min=").append(dtCount > 0 ? dtMin : "n/a")
                        .append(" dt_avg=").append(dtCount > 0 ? String.format(Locale.US, "%.1f", dtSum / (double) dtCount) : "n/a")
                        .append(" dt_max=").append(dtCount > 0 ? dtMax : "n/a").append('\n');
            }
        }
    }

    private static void appendPlayerDisplayCounts(StringBuilder out, RoundAnalysis analysis) {
        out.append("player_display_counts:\n");
        if (analysis.firstShownName == null) {
            out.append("  first_shown=none last_pre_death_shown=none unique_players_shown=0 consecutive_repeats=0\n");
            return;
        }
        Player firstPlayer = analysis.refByName.get(analysis.firstShownName);
        Integer firstRank = analysis.livingRankByName.get(analysis.firstShownName);
        out.append("  first_shown=").append(analysis.firstShownName)
                .append(" (visual_tab=").append(firstPlayer != null && firstPlayer.visualTabIndex >= 0 ? firstPlayer.visualTabIndex : "?")
                .append(", living_tab_rank=").append(firstRank != null ? firstRank + "/" + analysis.livingPoolSize : "?/" + analysis.livingPoolSize)
                .append(", client_tab=").append(firstPlayer != null ? firstPlayer.tabIndex : "?")
                .append(")\n");
        if (analysis.lastPreDeathName != null) {
            Player lastPre = analysis.refByName.get(analysis.lastPreDeathName);
            out.append("  last_pre_death_shown=").append(analysis.lastPreDeathName)
                    .append(" (visual_tab=").append(lastPre != null && lastPre.visualTabIndex >= 0 ? lastPre.visualTabIndex : "?")
                    .append(")\n");
        } else {
            out.append("  last_pre_death_shown=none\n");
        }
        out.append("  unique_players_shown=").append(analysis.uniquePlayersShown)
                .append(" consecutive_repeats=").append(analysis.consecutiveRepeats).append('\n');
        out.append("  name | visual_tab | living_tab_rank | pre_death_shows | total_shows | share_pct | max_streak | first_frame | last_pre_death_frame | winner\n");
        for (DisplayStat stat : analysis.stats) {
            String share = analysis.preDeathFrames == 0 ? "0.0%"
                    : String.format(Locale.US, "%.1f%%", stat.preDeathShows * 100.0 / analysis.preDeathFrames);
            out.append("  ").append(stat.name)
                    .append(" | ").append(stat.visualTabIndex < 0 ? "unknown" : stat.visualTabIndex)
                    .append(" | ").append(stat.livingTabRank > 0 ? stat.livingTabRank + "/" + analysis.livingPoolSize : "n/a")
                    .append(" | ").append(stat.preDeathShows)
                    .append(" | ").append(stat.totalShows)
                    .append(" | ").append(share)
                    .append(" | ").append(stat.maxStreak)
                    .append(" | ").append(stat.firstFrame)
                    .append(" | ").append(stat.lastPreDeathFrame)
                    .append(" | ").append(stat.isWinner).append('\n');
        }
    }

    private static final class DisplayStat {
        final String name;
        final int visualTabIndex;
        final int livingTabRank;
        final boolean isWinner;
        int preDeathShows, totalShows, maxStreak, currentStreak, firstFrame = -1, lastPreDeathFrame = -1;
        DisplayStat(String name, int visualTabIndex, int livingTabRank, boolean isWinner) {
            this.name = name; this.visualTabIndex = visualTabIndex;
            this.livingTabRank = livingTabRank; this.isWinner = isWinner;
        }
    }

    private static final class RoundAnalysis {
        final Map<String, Player> refByName = new TreeMap<String, Player>(String.CASE_INSENSITIVE_ORDER);
        final Map<String, Integer> livingRankByName = new TreeMap<String, Integer>(String.CASE_INSENSITIVE_ORDER);
        final int livingPoolSize;
        final int totalFrames, rollingFrames, selectedFrames, deathFrames, preDeathFrames;
        final long firstTitleMs, lastFrameMs, endDeathMs;
        final long activationToFirstTitleMs, animDurationMs, activationToWinnerChatMs, activationToFinalDeathMs, winnerChatToFinalDeathMs, totalDurationMs;
        final String firstShownName, lastPreDeathName;
        final int uniquePlayersShown, consecutiveRepeats;
        final List<DisplayStat> stats = new ArrayList<DisplayStat>();

        RoundAnalysis(Round round) {
            Snapshot ref = round.activation != null ? round.activation : round.firstObservation;
            List<Player> living = new ArrayList<Player>();
            if (ref != null) {
                for (Player p : ref.players) {
                    if (!refByName.containsKey(p.name)) refByName.put(p.name, p);
                    if (p.possibleLiving()) living.add(p);
                }
            }
            Collections.sort(living, (a, b) -> {
                int va = a.visualTabIndex >= 0 ? a.visualTabIndex : Integer.MAX_VALUE;
                int vb = b.visualTabIndex >= 0 ? b.visualTabIndex : Integer.MAX_VALUE;
                int c = Integer.compare(va, vb);
                if (c != 0) return c;
                c = Integer.compare(a.tabIndex, b.tabIndex);
                return c != 0 ? c : a.name.compareToIgnoreCase(b.name);
            });
            livingPoolSize = living.size();
            for (int i = 0; i < living.size(); i++) {
                if (!livingRankByName.containsKey(living.get(i).name)) livingRankByName.put(living.get(i).name, i + 1);
            }

            totalFrames = round.names.size();
            int roll = 0, sel = 0, death = 0;
            for (Frame frame : round.names) {
                if ("rolling".equals(frame.phase)) roll++;
                else if ("selected".equals(frame.phase)) sel++;
                else if ("death".equals(frame.phase)) death++;
            }
            rollingFrames = roll;
            selectedFrames = sel;
            deathFrames = death;
            preDeathFrames = totalFrames - death;

            firstTitleMs = round.names.isEmpty() ? -1L : round.names.get(0).event.ms;
            lastFrameMs = round.names.isEmpty() ? -1L : round.names.get(round.names.size() - 1).event.ms;
            endDeathMs = round.finalTitleAt >= 0 ? round.finalTitleAt : lastFrameMs;
            activationToFirstTitleMs = round.startObserved && firstTitleMs >= 0 ? firstTitleMs - round.start : -1L;
            animDurationMs = firstTitleMs >= 0 && endDeathMs >= firstTitleMs ? endDeathMs - firstTitleMs : -1L;
            activationToWinnerChatMs = round.startObserved && round.winner != null ? round.resultAt - round.start : -1L;
            activationToFinalDeathMs = round.startObserved && round.finalTitleAt >= 0 ? round.finalTitleAt - round.start : -1L;
            winnerChatToFinalDeathMs = round.winner != null && round.finalTitleAt >= 0 ? round.finalTitleAt - round.resultAt : -1L;
            if (round.startObserved && endDeathMs >= round.start) totalDurationMs = endDeathMs - round.start;
            else if (round.startObserved && round.winner != null) totalDurationMs = round.resultAt - round.start;
            else totalDurationMs = animDurationMs;

            Map<String, DisplayStat> statMap = new TreeMap<String, DisplayStat>(String.CASE_INSENSITIVE_ORDER);
            String winnerName = round.winner != null ? round.winner : round.finalTitle;
            if (ref != null) {
                for (Player p : ref.players) {
                    if (!statMap.containsKey(p.name)) {
                        Integer rank = livingRankByName.get(p.name);
                        statMap.put(p.name, new DisplayStat(p.name, p.visualTabIndex, rank == null ? -1 : rank,
                                winnerName != null && p.name.equalsIgnoreCase(winnerName)));
                    }
                }
            }

            String firstName = null, lastPre = null, prevPre = null;
            int repeats = 0;
            for (int i = 0; i < round.names.size(); i++) {
                Frame frame = round.names.get(i);
                String plainName = plain(frame.event.raw);
                if (firstName == null) firstName = plainName;
                DisplayStat stat = statMap.get(plainName);
                if (stat == null) {
                    Player refP = refByName.get(plainName);
                    Integer rank = livingRankByName.get(plainName);
                    stat = new DisplayStat(plainName, refP == null ? -1 : refP.visualTabIndex,
                            rank == null ? -1 : rank, winnerName != null && plainName.equalsIgnoreCase(winnerName));
                    statMap.put(plainName, stat);
                }
                stat.totalShows++;
                if (stat.firstFrame < 0) stat.firstFrame = i + 1;
                if (!"death".equals(frame.phase)) {
                    stat.preDeathShows++;
                    stat.lastPreDeathFrame = i + 1;
                    lastPre = plainName;
                    if (prevPre != null && prevPre.equalsIgnoreCase(plainName)) repeats++;
                    for (DisplayStat other : statMap.values()) {
                        if (other == stat) {
                            other.currentStreak++;
                            if (other.currentStreak > other.maxStreak) other.maxStreak = other.currentStreak;
                        } else {
                            other.currentStreak = 0;
                        }
                    }
                    prevPre = plainName;
                }
            }
            firstShownName = firstName;
            lastPreDeathName = lastPre;
            consecutiveRepeats = repeats;

            int uniqueCount = 0;
            for (DisplayStat stat : statMap.values()) {
                if (stat.totalShows > 0) uniqueCount++;
                stats.add(stat);
            }
            uniquePlayersShown = uniqueCount;
            Collections.sort(stats, (a, b) -> {
                int c = Integer.compare(b.preDeathShows, a.preDeathShows);
                if (c != 0) return c;
                int va = a.visualTabIndex >= 0 ? a.visualTabIndex : Integer.MAX_VALUE;
                int vb = b.visualTabIndex >= 0 ? b.visualTabIndex : Integer.MAX_VALUE;
                c = Integer.compare(va, vb);
                return c != 0 ? c : a.name.compareToIgnoreCase(b.name);
            });
        }
    }

    private static void snapshot(StringBuilder out, String label, Snapshot snapshot, long at) {
        if (snapshot == null) { out.append(label).append("=unavailable (activation/result was not observed)\n"); return; }
        out.append(label).append(" t=").append(snapshot.ms).append(" age_ms=").append(at - snapshot.ms)
                .append(" context=").append(snapshot.context).append(" issue=").append(snapshot.issue).append('\n');
        out.append("  name | uuid | mode | dead_hint | tracked_match_kills | visual_tab_index | client_tab_index | loaded_entity_index | health | team_name | client_team_text\n");
        for (Player p : snapshot.players) out.append("  ").append(p.name).append(" | ").append(p.uuid).append(" | ").append(p.mode)
                .append(" | ").append(p.deadHint).append(" | ").append(p.kills == null ? "unknown" : p.kills)
                .append(" | ").append(p.visualTabIndex < 0 ? "unknown" : p.visualTabIndex)
                .append(" | ").append(p.tabIndex).append(" | ").append(p.entityIndex < 0 ? "not loaded" : p.entityIndex)
                .append(" | ").append(p.health == null ? "unknown" : p.health)
                .append(" | ").append(p.teamName).append(" | ").append(p.team).append('\n');
    }

    private static void analyse(StringBuilder out, Round round, Map<String, int[]> aggregate) {
        if (round.winner == null || round.activation == null) { out.append("rank_comparisons=unavailable; need activation roster and winner chat\n"); return; }
        List<Player> possible = new ArrayList<Player>();
        for (Player p : round.activation.players) if (p.possibleLiving()) possible.add(p);
        out.append("possible_living_pool=").append(possible.size()).append(" (inferred, not a server eligibility guarantee)\n");
        boolean usable = round.activation.issue.isEmpty() && round.start - round.activation.ms <= 1000
                && possible.size() > 1 && unique(possible);
        out.append("aggregate_usable=").append(usable).append(" (requires a recent, complete observation and at least two distinct possible players)\n");
        ranks(out, "possible_living", possible, round.winner, aggregate, usable);
        ranks(out, "all_tab", round.activation.players, round.winner, new LinkedHashMap<String, int[]>(), false);
    }

    private static void ranks(StringBuilder out, String poolName, List<Player> pool, String winner,
                              Map<String, int[]> aggregate, boolean usable) {
        Player target = null;
        for (Player p : pool) if (p.name.equalsIgnoreCase(winner)) {
            if (target != null) { out.append(poolName).append(" ambiguous_duplicate_IGN; no ranks calculated\n"); return; }
            target = p;
        }
        if (target == null) { out.append(poolName).append(" winner_not_in_observed_pool\n"); return; }
        String[] labels = {"name_ascending", "uuid_lexical", "uuid_java_signed", "tracked_kills_descending", "client_tab_iteration", "loaded_entity_order", "visual_tab_order"};
        for (int metric = 0; metric < labels.length; metric++) {
            final int m = metric;
            String label = labels[metric];
            List<Player> known = new ArrayList<Player>();
            for (Player p : pool) if (known(p, metric)) known.add(p);
            if (!known(target, metric)) { out.append("  ").append(poolName).append(' ').append(label).append(" winner_value_unknown\n"); continue; }
            Comparator<Player> comparator = (a, b) -> compare(a, b, m);
            int before = 0, tied = 0;
            for (Player p : known) { int order = comparator.compare(p, target); if (order < 0) before++; if (order == 0) tied++; }
            boolean complete = known.size() == pool.size();
            out.append("  ").append(poolName).append(' ').append(label).append(" rank=").append(before + 1)
                    .append(" ties=").append(tied).append(" compared=").append(known.size()).append('/').append(pool.size())
                    .append(" complete=").append(complete).append('\n');
            if (complete && usable) {
                tally(aggregate, label + "_first", before == 0);
                tally(aggregate, label + "_last", before + tied == known.size());
            }
        }
    }

    private static boolean known(Player p, int metric) {
        if (metric == 1 || metric == 2) { try { UUID.fromString(p.uuid); return true; } catch (Exception ignored) { return false; } }
        if (metric == 3) return p.kills != null;
        if (metric == 5) return p.entityIndex >= 0;
        if (metric == 6) return p.visualTabIndex >= 0;
        return true;
    }
    private static boolean unique(List<Player> players) {
        java.util.Set<String> names = new java.util.TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        java.util.Set<UUID> ids = new java.util.HashSet<UUID>();
        for (Player p : players) {
            if (!names.add(p.name)) return false;
            try { if (!ids.add(UUID.fromString(p.uuid))) return false; } catch (IllegalArgumentException ignored) { }
        }
        return true;
    }
    private static int compare(Player a, Player b, int metric) {
        switch (metric) {
            case 1: return a.uuid.compareToIgnoreCase(b.uuid);
            case 2: return UUID.fromString(a.uuid).compareTo(UUID.fromString(b.uuid));
            case 3: return Integer.compare(b.kills, a.kills);
            case 4: return Integer.compare(a.tabIndex, b.tabIndex);
            case 5: return Integer.compare(a.entityIndex, b.entityIndex);
            case 6: return Integer.compare(a.visualTabIndex, b.visualTabIndex);
            default: return a.name.compareToIgnoreCase(b.name);
        }
    }
    private static void tally(Map<String, int[]> counts, String rule, boolean hit) {
        int[] count = counts.get(rule); if (count == null) { count = new int[2]; counts.put(rule, count); }
        count[1]++; if (hit) count[0]++;
    }
    private static int period(List<String> names) {
        for (int p = 1; p <= names.size() / 2; p++) {
            boolean same = true;
            for (int i = p; i < names.size(); i++) if (!names.get(i).equalsIgnoreCase(names.get(i % p))) { same = false; break; }
            if (same) return p;
        }
        return 0;
    }
    public static String plain(String text) { return safe(text, 8192).replaceAll("\u00a7.", "").replaceAll("\\s+", " ").trim(); }
    private static String safe(String text, int limit) {
        if (text == null) return "";
        text = text.replace('\r', ' ').replace('\n', ' ').replace('\t', ' ');
        return text.length() <= limit ? text : text.substring(0, limit) + "[truncated]";
    }
}
