package me.napim.gomod.command;

import me.napim.gomod.Main;
import me.napim.gomod.features.BlitzPregameView;
import me.napim.gomod.features.BlitzPregameView.BlockEditAction;
import me.napim.gomod.features.BlitzPregameView.EditMode;
import me.napim.gomod.features.BlitzPregameView.MapPreset;
import me.napim.gomod.features.BlitzPregameViewRenderer;
import me.napim.gomod.features.GomodFixes;
import net.minecraft.client.Minecraft;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumChatFormatting;
import net.weavemc.loader.api.command.Command;

import java.util.Arrays;

/**
 * Configures and debugs {@link BlitzPregameView}, including Replay testing,
 * live offset nudging, bounds scanning, and /fakebreak-style block editing.
 */
public class PregameViewCommand extends Command {

    public PregameViewCommand() {
        super("pregameview");
    }

    public PregameViewCommand(String name) {
        super(name);
    }

    @Override
    public void handle(String[] args) {
        Minecraft mc = Minecraft.getMinecraft();
        if (args.length == 0 || "help".equalsIgnoreCase(args[0]) || "status".equalsIgnoreCase(args[0])) {
            sendStatusAndHelp(mc);
            return;
        }

        String sub = args[0].toLowerCase();
        switch (sub) {
            case "on":
                GomodFixes.setBlitzPregameViewEnabled(true);
                Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.GREEN + "Blitz pregame view enabled.");
                break;

            case "off":
                GomodFixes.setBlitzPregameViewEnabled(false);
                BlitzPregameView.setDebugForceActive(false, null);
                Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.RED + "Blitz pregame view disabled.");
                break;

            case "test":
            case "replay":
            case "debug": {
                if (args.length >= 2 && "off".equalsIgnoreCase(args[1])) {
                    BlitzPregameView.setDebugForceActive(false, null);
                    Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.YELLOW
                            + "Pregame view test/replay override " + EnumChatFormatting.RED + "OFF" + EnumChatFormatting.YELLOW + ".");
                    break;
                }
                String mapArg = args.length >= 2 ? joinArgs(args, 1) : null;
                boolean next = (mapArg != null) || !BlitzPregameView.isDebugForceActive();
                if (mapArg != null && BlitzPregameView.getPreset(mapArg) == null) {
                    BlockPos p = playerFeet(mc);
                    BlitzPregameView.getOrCreatePreset(mapArg, p.getX(), p.getY(), p.getZ());
                    BlitzPregameView.savePresets();
                }
                BlitzPregameView.setDebugForceActive(next, mapArg);
                MapPreset resolved = BlitzPregameView.resolveActivePreset(mc);
                Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.YELLOW + "Pregame view test/replay override: "
                        + (next ? EnumChatFormatting.GREEN + "ON" : EnumChatFormatting.RED + "OFF")
                        + (resolved != null ? EnumChatFormatting.GRAY + " (" + resolved.mapName
                        + " offset=" + resolved.offsetX + "," + resolved.offsetY + "," + resolved.offsetZ + ")" : ""));
                break;
            }

            case "offset": {
                if (args.length < 4) {
                    Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.RED + "Usage: /pregameview offset <dx> <dy> <dz>");
                    return;
                }
                Integer dx = parseInteger(args[1]);
                Integer dy = parseInteger(args[2]);
                Integer dz = parseInteger(args[3]);
                if (dx == null || dy == null || dz == null) {
                    Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.RED + "Offsets must be integers.");
                    return;
                }
                MapPreset preset = ensureEditablePreset(mc);
                preset.offsetX = dx;
                preset.offsetY = dy;
                preset.offsetZ = dz;
                BlitzPregameView.savePresets();
                sendPresetCoords(preset, "Offset set");
                break;
            }

            case "nudge":
            case "move": {
                if (args.length < 4) {
                    Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.RED + "Usage: /pregameview nudge <dx> <dy> <dz>");
                    return;
                }
                Integer dx = parseInteger(args[1]);
                Integer dy = parseInteger(args[2]);
                Integer dz = parseInteger(args[3]);
                if (dx == null || dy == null || dz == null) {
                    Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.RED + "Nudge values must be integers.");
                    return;
                }
                MapPreset preset = ensureEditablePreset(mc);
                preset.nudge(dx, dy, dz);
                BlitzPregameView.savePresets();
                sendPresetCoords(preset, "Nudged");
                break;
            }

            case "target": {
                if (args.length < 4) {
                    Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.RED + "Usage: /pregameview target <x> <y> <z>");
                    return;
                }
                Integer x = parseInteger(args[1]);
                Integer y = parseInteger(args[2]);
                Integer z = parseInteger(args[3]);
                if (x == null || y == null || z == null) {
                    Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.RED + "Target coordinates must be integers.");
                    return;
                }
                MapPreset preset = ensureEditablePreset(mc);
                preset.setTarget(x, y, z);
                BlitzPregameView.savePresets();
                sendPresetCoords(preset, "Target set");
                break;
            }

            case "anchor": {
                MapPreset preset = ensureEditablePreset(mc);
                BlockPos pos;
                if (args.length >= 4) {
                    Integer x = parseInteger(args[1]);
                    Integer y = parseInteger(args[2]);
                    Integer z = parseInteger(args[3]);
                    if (x == null || y == null || z == null) {
                        Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.RED + "Anchor coordinates must be integers.");
                        return;
                    }
                    pos = new BlockPos(x, y, z);
                } else {
                    pos = playerFeet(mc);
                }
                preset.setAnchor(pos.getX(), pos.getY(), pos.getZ());
                BlitzPregameView.savePresets();
                sendPresetCoords(preset, "Anchor set");
                break;
            }

            case "pos1": {
                BlockPos pos1 = playerFeet(mc);
                BlitzPregameView.setPendingPos1(pos1);
                Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.AQUA + "Pos1 set to "
                        + EnumChatFormatting.WHITE + BlitzPregameView.formatPos(pos1)
                        + EnumChatFormatting.GRAY + " (run /pregameview pos2 to apply bounds)");
                break;
            }

            case "pos2": {
                BlockPos pos1 = BlitzPregameView.getPendingPos1();
                if (pos1 == null) {
                    Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.RED + "Set pos1 first with /pregameview pos1.");
                    return;
                }
                BlockPos pos2 = playerFeet(mc);
                MapPreset preset = ensureEditablePreset(mc);
                preset.setBounds(pos1.getX(), pos1.getY(), pos1.getZ(), pos2.getX(), pos2.getY(), pos2.getZ());
                BlitzPregameViewRenderer.markMeshDirty();
                BlitzPregameView.savePresets();
                Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.GREEN + "Bounds updated for "
                        + preset.mapName + ": " + EnumChatFormatting.WHITE
                        + preset.minX + "," + preset.minY + "," + preset.minZ
                        + " -> " + preset.maxX + "," + preset.maxY + "," + preset.maxZ);
                break;
            }

            case "bounds": {
                if (args.length < 7) {
                    Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.RED
                            + "Usage: /pregameview bounds <minX> <minY> <minZ> <maxX> <maxY> <maxZ>");
                    return;
                }
                Integer x1 = parseInteger(args[1]);
                Integer y1 = parseInteger(args[2]);
                Integer z1 = parseInteger(args[3]);
                Integer x2 = parseInteger(args[4]);
                Integer y2 = parseInteger(args[5]);
                Integer z2 = parseInteger(args[6]);
                if (x1 == null || y1 == null || z1 == null || x2 == null || y2 == null || z2 == null) {
                    Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.RED + "Bounds must be 6 integers.");
                    return;
                }
                MapPreset preset = ensureEditablePreset(mc);
                preset.setBounds(x1, y1, z1, x2, y2, z2);
                BlitzPregameViewRenderer.markMeshDirty();
                BlitzPregameView.savePresets();
                Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.GREEN + "Bounds set for " + preset.mapName + ".");
                break;
            }

            case "autoscan": {
                int radius = 24;
                if (args.length >= 2) {
                    Integer r = parseInteger(args[1]);
                    if (r == null) {
                        Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.RED + "Radius must be an integer.");
                        return;
                    }
                    radius = r;
                }
                MapPreset preset = ensureEditablePreset(mc);
                int scanned = BlitzPregameView.autoscanBounds(mc, preset, radius);
                Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.GREEN + "Auto-scanned " + scanned
                        + " open blocks -> bounds (" + preset.minX + "," + preset.minY + "," + preset.minZ
                        + " to " + preset.maxX + "," + preset.maxY + "," + preset.maxZ + ")");
                break;
            }

            case "edit": {
                EditMode targetMode;
                if (args.length < 2) {
                    targetMode = BlitzPregameView.getEditMode() == EditMode.OFF ? EditMode.HIDE : EditMode.OFF;
                } else {
                    String m = args[1].toLowerCase();
                    if ("off".equals(m)) {
                        targetMode = EditMode.OFF;
                    } else if ("barrier".equals(m) || "barriers".equals(m)) {
                        targetMode = EditMode.BARRIER;
                    } else if ("hide".equals(m) || "break".equals(m) || "on".equals(m)) {
                        targetMode = EditMode.HIDE;
                    } else {
                        Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.RED + "Usage: /pregameview edit [hide|barrier|off]");
                        return;
                    }
                }
                BlitzPregameView.setEditMode(targetMode);
                if (targetMode == EditMode.OFF) {
                    Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.YELLOW + "Pregame block edit mode " + EnumChatFormatting.RED + "OFF" + EnumChatFormatting.YELLOW + ".");
                } else {
                    Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.GREEN + "Pregame block edit mode: "
                            + EnumChatFormatting.AQUA + targetMode.name()
                            + EnumChatFormatting.GRAY + " (LMB: mark block, RMB: restore block)");
                }
                break;
            }

            case "undo": {
                BlockEditAction undone = BlitzPregameView.undoLastEdit();
                if (undone == null) {
                    Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.YELLOW + "Nothing to undo.");
                } else {
                    Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.GREEN + "Undid edit at "
                            + undone.pos.toString()
                            + EnumChatFormatting.GRAY + " -> " + undone.previousKind.name());
                }
                break;
            }

            case "clearblocks": {
                MapPreset preset = ensureEditablePreset(mc);
                int cleared = BlitzPregameView.clearBlocks(preset);
                Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.GREEN + "Cleared " + cleared
                        + " edited blocks for " + preset.mapName + ".");
                break;
            }

            case "rescan": {
                BlitzPregameViewRenderer.markMeshDirty();
                Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.GREEN + "Pregame mesh marked for rebuild.");
                break;
            }

            case "export": {
                MapPreset preset = ensureEditablePreset(mc);
                BlitzPregameView.exportPresetJson(preset, true);
                Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.GREEN + "Copied JSON preset for "
                        + EnumChatFormatting.WHITE + preset.mapName + EnumChatFormatting.GREEN + " to clipboard "
                        + EnumChatFormatting.GRAY + "(hidden=" + preset.hiddenBlocks.size()
                        + ", barriers=" + preset.barrierBlocks.size() + ").");
                break;
            }

            case "reset": {
                MapPreset preset = ensureEditablePreset(mc);
                if (BlitzPregameView.resetPresetToDefault(preset.mapName)) {
                    Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.GREEN + "Reset " + preset.mapName + " to built-in default.");
                } else {
                    Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.YELLOW + "No built-in default for " + preset.mapName + ".");
                }
                break;
            }

            default:
                sendStatusAndHelp(mc);
                break;
        }
    }

    private static MapPreset ensureEditablePreset(Minecraft mc) {
        MapPreset preset = BlitzPregameView.resolveEditablePreset(mc);
        if (preset != null) return preset;
        BlockPos p = playerFeet(mc);
        return BlitzPregameView.getOrCreatePreset("Caelum v2", p.getX(), p.getY(), p.getZ());
    }

    private static void sendPresetCoords(MapPreset preset, String verb) {
        Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.GREEN + verb + " (" + preset.mapName + "): "
                + EnumChatFormatting.GRAY + "anchor=" + EnumChatFormatting.WHITE + preset.anchorX + "," + preset.anchorY + "," + preset.anchorZ
                + EnumChatFormatting.GRAY + " offset=" + EnumChatFormatting.AQUA + preset.offsetX + "," + preset.offsetY + "," + preset.offsetZ
                + EnumChatFormatting.GRAY + " target=" + EnumChatFormatting.YELLOW + preset.getTargetX() + "," + preset.getTargetY() + "," + preset.getTargetZ());
    }

    private static void sendStatusAndHelp(Minecraft mc) {
        MapPreset preset = BlitzPregameView.resolveEditablePreset(mc);
        Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.GOLD + "Blitz Pregame View "
                + EnumChatFormatting.GRAY + "(Module: "
                + (GomodFixes.isBlitzPregameViewEnabled() ? EnumChatFormatting.GREEN + "ON" : EnumChatFormatting.RED + "OFF")
                + EnumChatFormatting.GRAY + ", Test: "
                + (BlitzPregameView.isDebugForceActive() ? EnumChatFormatting.GREEN + "ON" : EnumChatFormatting.RED + "OFF")
                + EnumChatFormatting.GRAY + ", Edit: "
                + EnumChatFormatting.AQUA + BlitzPregameView.getEditMode().name()
                + EnumChatFormatting.GRAY + ")");
        if (preset != null) {
            sendPresetCoords(preset, "Preset");
            Main.sendMessage(EnumChatFormatting.GRAY + "  Bounds: " + EnumChatFormatting.WHITE
                    + preset.minX + "," + preset.minY + "," + preset.minZ
                    + " -> " + preset.maxX + "," + preset.maxY + "," + preset.maxZ
                    + EnumChatFormatting.GRAY + " | hidden=" + preset.hiddenBlocks.size()
                    + " barriers=" + preset.barrierBlocks.size());
        }
        Main.sendMessage(EnumChatFormatting.YELLOW + "/pregameview " + EnumChatFormatting.WHITE + "on|off|test [map|off]|edit [hide|barrier|off]");
        Main.sendMessage(EnumChatFormatting.YELLOW + "/pregameview " + EnumChatFormatting.WHITE + "offset <dx dy dz>|nudge <dx dy dz>|target <x y z>|anchor [x y z]");
        Main.sendMessage(EnumChatFormatting.YELLOW + "/pregameview " + EnumChatFormatting.WHITE + "pos1|pos2|bounds <6 ints>|autoscan [r]|undo|clearblocks|rescan|export|reset");
    }

    private static BlockPos playerFeet(Minecraft mc) {
        if (mc != null && mc.thePlayer != null) {
            return new BlockPos(
                    Math.floor(mc.thePlayer.posX),
                    Math.floor(mc.thePlayer.posY),
                    Math.floor(mc.thePlayer.posZ));
        }
        return new BlockPos(-2467, 97, 790);
    }

    private static Integer parseInteger(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String joinArgs(String[] args, int start) {
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < args.length; i++) {
            if (i > start) sb.append(' ');
            sb.append(args[i]);
        }
        return sb.toString();
    }
}
