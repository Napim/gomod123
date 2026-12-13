package me.napim.gomod.features;

import net.minecraft.scoreboard.*;
import org.junit.After;
import org.junit.Test;
import static org.junit.Assert.*;

public class SidebarBlitzLayoutTest {
    @org.junit.BeforeClass public static void bootstrap() {
        net.minecraft.init.Bootstrap.register();
    }

    private final Scoreboard board = new Scoreboard();
    private final ScoreObjective objective = board.addScoreObjective("sidebar", IScoreObjectiveCriteria.DUMMY);

    private Score row(int points, String entry, String prefix) {
        if (prefix != null) {
            ScorePlayerTeam team = board.createTeam("team_" + points);
            team.setNamePrefix(prefix);
            board.addPlayerToTeam(entry, team.getRegisteredName());
        }
        Score score = board.getValueFromObjective(entry, objective);
        score.setScorePoints(points);
        return score;
    }

    @After public void cleanup() {
        SidebarBlitzHourReminder.clearBlitzHourSidebarBlock();
    }

    @Test public void killEffectUsesRealSpacerBelowKit() {
        row(1, "\u00a7k", null);
        row(2, "🎉", "\u00a70");
        row(3, SidebarBlitzHourReminder.getFormattedSidebarLine(), null);
        row(4, "🎁", "Taunt: READY");
        row(5, "\u00a7l", null);
        Score spacer = row(6, "👹", "\u00a77");
        row(7, "🏀", "Kit: Archer");
        row(8, "⚽", "\u00a73");
        row(9, "🍭", "Kills: 1");
        row(10, "🌠", "Players: 16");
        row(11, "👾", "§5");
        row(12, "🐍", "Get Kits: 00:06");
        row(13, "🔮", "Next Event:");
        row(14, "👽", "§a");
        row(15, "💣", "Solo 12/12/26");
        Score target = SidebarKeScoreboardMutator.findSpacerTarget(board, objective).score;
        assertSame(spacer, target);
        ScorePlayerTeam team = board.getPlayersTeam(target.getPlayerName());
        team.setNamePrefix("§fKE: §cFlaming Arrows§r");
        assertTrue(team.getColorPrefix().contains("Flaming Arrows"));
    }

    @Test public void earlyUpdateDoesNotPinReminderBelowTaunt() {
        SidebarBlitzHourReminder.applyBlitzHourSidebarBlock(board, objective);
        row(3, "🎁", "Taunt: READY");
        SidebarBlitzHourReminder.applyBlitzHourSidebarBlock(board, objective);
        row(4, "👹", "\u00a77");
        Score kit = row(5, "🏀", "Kit: Archer");
        row(6, "⚽", "\u00a73");
        Score kills = row(7, "🍭", "Kills: 1");
        SidebarBlitzHourReminder.applyBlitzHourSidebarBlock(board, objective);
        String reminder = SidebarBlitzHourReminder.getFormattedSidebarLine();
        assertEquals(kit.getScorePoints() + 2, board.getObjectivesForEntity(reminder).get(objective).getScorePoints());
        assertEquals(9, kills.getScorePoints());
        SidebarBlitzHourReminder.applyBlitzHourSidebarBlock(board, objective);
        assertEquals(9, kills.getScorePoints());
        Score players = row(8, "🌠", "Players: 16");
        cleanup();
        assertEquals(8, players.getScorePoints());
        assertEquals(7, kills.getScorePoints());
    }
}
