package me.napim.gomod.features;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Unit tests for BlitzRouletteTrace timing, visual TAB ranking, display counts, and chat summaries. */
public final class BlitzRouletteTraceTest {

    @Test
    public void tracksPhasesTimingDisplayCountsAndVisualTabOrder() {
        BlitzRouletteTrace trace = new BlitzRouletteTrace();

        // Notice client_tab_index differs from visual_tab_index (e.g. team sorting puts Charlie at visual 0).
        List<BlitzRouletteTrace.Player> roster = Arrays.asList(
                new BlitzRouletteTrace.Player("Alpha", UUID.randomUUID().toString(), "SURVIVAL",
                        "§cAlpha", 1, false, 0, 1, "team_b", 0, 20.0f),
                new BlitzRouletteTrace.Player("Bravo", UUID.randomUUID().toString(), "SURVIVAL",
                        "§cBravo", 2, false, 1, 2, "team_c", 1, 20.0f),
                new BlitzRouletteTrace.Player("Charlie", UUID.randomUUID().toString(), "SURVIVAL",
                        "§aCharlie", 3, false, 2, 0, "team_a", 2, 20.0f),
                new BlitzRouletteTrace.Player("Delta", UUID.randomUUID().toString(), "SURVIVAL",
                        "§cDelta", 0, false, 3, 3, "team_d", 3, 20.0f),
                new BlitzRouletteTrace.Player("SpecGuy", UUID.randomUUID().toString(), "SPECTATOR",
                        "§7SpecGuy", 0, true, 4, 4, "z_spec", -1, null)
        );
        BlitzRouletteTrace.Snapshot activationSnap = new BlitzRouletteTrace.Snapshot(
                900L, "world=1 hypixel=true blitzActive=true", roster, "");

        // Activation chat at t=1000
        trace.accept(new BlitzRouletteTrace.Event(1000L, "CHAT", "§r§bAlpha§r§b BLITZ! §r§6Roulette§r"), activationSnap);

        // Hypixel sends TITLE before SUBTITLE on each frame
        trace.accept(new BlitzRouletteTrace.Event(1050L, "TITLE", "§bCharlie§r"), activationSnap);
        trace.accept(new BlitzRouletteTrace.Event(1050L, "SUBTITLE", "§cROLLING FOR §bALPHA§c'S ROULETTE BLITZ§r"), activationSnap);

        trace.accept(new BlitzRouletteTrace.Event(1150L, "TITLE", "§bAlpha§r"), activationSnap);
        trace.accept(new BlitzRouletteTrace.Event(1150L, "SUBTITLE", "§cROLLING FOR §bALPHA§c'S ROULETTE BLITZ§r"), activationSnap);

        trace.accept(new BlitzRouletteTrace.Event(1250L, "TITLE", "§bAlpha§r"), activationSnap);
        trace.accept(new BlitzRouletteTrace.Event(1250L, "SUBTITLE", "§cROLLING FOR §bALPHA§c'S ROULETTE BLITZ§r"), activationSnap);

        // Middle phase: SELECTED PLAYER WILL DIE
        trace.accept(new BlitzRouletteTrace.Event(1500L, "TITLE", "§bBravo§r"), activationSnap);
        trace.accept(new BlitzRouletteTrace.Event(1500L, "SUBTITLE", "§cSELECTED PLAYER WILL DIE§r"), activationSnap);

        trace.accept(new BlitzRouletteTrace.Event(1750L, "TITLE", "§bAlpha§r"), activationSnap);
        trace.accept(new BlitzRouletteTrace.Event(1750L, "SUBTITLE", "§cSELECTED PLAYER WILL DIE§r"), activationSnap);

        // Winner chat + final death title/subtitle (Charlie is visual_tab=0 / living rank 1, client_tab=2)
        trace.accept(new BlitzRouletteTrace.Event(1945L, "CHAT", "§r§bCharlie§r§a is the (un)lucky winner! §r"), activationSnap);
        trace.accept(new BlitzRouletteTrace.Event(1950L, "TITLE", "§bCharlie§r"), activationSnap);
        trace.accept(new BlitzRouletteTrace.Event(1950L, "SUBTITLE", "§cDIED FROM §bALPHA§c'S ROULETTE BLITZ§r"), activationSnap);

        trace.tick(4000L);

        String report = trace.report("env=test", "round settled", 4000L, 0);
        assertTrue(report.startsWith("gomod Roulette debug v2\n"));

        // Timing assertions
        assertTrue(report.contains("total_frames=6 rolling_frames=3 selected_frames=2 death_frames=1 pre_death_frames=5"));
        assertTrue(report.contains("activation_to_first_title_ms=50 first_title_to_final_death_ms=900 activation_to_winner_chat_ms=945 activation_to_final_death_ms=950 winner_chat_to_final_death_ms=5"));
        assertTrue(report.contains("phase=rolling frames=3 start_rel_ms=0 end_rel_ms=200 span_ms=200 dt_min=100 dt_avg=100.0 dt_max=100"));
        assertTrue(report.contains("phase=selected frames=2 start_rel_ms=450 end_rel_ms=700 span_ms=250 dt_min=250 dt_avg=250.0 dt_max=250"));
        assertTrue(report.contains("phase=death frames=1 start_rel_ms=900 end_rel_ms=900 span_ms=0 dt_min=200 dt_avg=200.0 dt_max=200"));

        // Player display counts assertions (including 0-show Delta and consecutive repeat on Alpha)
        assertTrue(report.contains("first_shown=Charlie (visual_tab=0, living_tab_rank=1/4, client_tab=2)"));
        assertTrue(report.contains("last_pre_death_shown=Alpha (visual_tab=1)"));
        assertTrue(report.contains("unique_players_shown=3 consecutive_repeats=1"));
        assertTrue(report.contains("Alpha | 1 | 2/4 | 3 | 3 | 60.0% | 2 | 2 | 5 | false"));
        assertTrue(report.contains("Charlie | 0 | 1/4 | 1 | 2 | 20.0% | 1 | 1 | 1 | true"));
        assertTrue(report.contains("Bravo | 2 | 3/4 | 1 | 1 | 20.0% | 1 | 4 | 4 | false"));
        assertTrue(report.contains("Delta | 3 | 4/4 | 0 | 0 | 0.0% | 0 | -1 | -1 | false"));

        // Displayed names with frame index, phase, visual_tab, tab_delta
        assertTrue(report.contains("#1 t=1050 rel=0 dt=n/a phase=rolling name=Charlie visual_tab=0 tab_delta=n/a"));
        assertTrue(report.contains("#2 t=1150 rel=100 dt=100 phase=rolling name=Alpha visual_tab=1 tab_delta=1"));
        assertTrue(report.contains("#3 t=1250 rel=200 dt=100 phase=rolling name=Alpha visual_tab=1 tab_delta=0"));
        assertTrue(report.contains("#4 t=1500 rel=450 dt=250 phase=selected name=Bravo visual_tab=2 tab_delta=1"));
        assertTrue(report.contains("#6 t=1950 rel=900 dt=200 phase=death name=Charlie visual_tab=0 tab_delta=-1"));

        // Visual TAB rank differs from client TAB iteration rank
        assertTrue(report.contains("possible_living client_tab_iteration rank=3 ties=1 compared=4/4 complete=true"));
        assertTrue(report.contains("possible_living visual_tab_order rank=1 ties=1 compared=4/4 complete=true"));
        assertTrue(report.contains("visual_tab_order_first matches=1/1"));
        assertTrue(report.contains("client_tab_iteration_first matches=0/1"));

        // Chat summary check
        List<String> summary = trace.latestRoundChatSummary();
        assertEquals(2, summary.size());
        assertTrue(summary.get(0).contains("Round #1: Alpha -> Charlie (visual TAB #1/4)"));
        assertTrue(summary.get(0).contains("anim 900ms (total 950ms)"));
        assertTrue(summary.get(0).contains("6 frames (3 roll, 2 sel, 1 death)"));
        assertTrue(summary.get(1).contains("First shown: Charlie (TAB #1/4)"));
        assertTrue(summary.get(1).contains("Repeats: 1"));
        assertTrue(summary.get(1).contains("Alpha=3"));
    }
}
