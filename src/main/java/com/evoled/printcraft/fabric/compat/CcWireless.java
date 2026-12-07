package com.evoled.printcraft.fabric.compat;

import com.evoled.printcraft.common.SideTerminal;
import com.evoled.printcraft.common.block.PrinterBlockEntity;
import com.evoled.printcraft.compat.cc.PrinterPeripheral;
import dan200.computercraft.api.ComputerCraftAPI;
import dan200.computercraft.api.network.Packet;
import dan200.computercraft.api.network.PacketNetwork;
import dan200.computercraft.api.network.PacketReceiver;
import dan200.computercraft.api.network.PacketSender;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * A CC:Tweaked wireless (or ender) modem fitted to a Gantry Monitor. The monitor joins the wireless
 * network and listens on its channel (7310 unless changed). Computers send it tables:
 * <pre>
 *   {printcraft = "screen", op = "write", args = {"Hello"}}           -- draw on the side screen
 *   {printcraft = "control", op = "status"}                           -- reply: the printer's status
 *   {printcraft = "control", op = "pause"}                             -- start / pause / resume / cancel
 * </pre>
 * Add {@code target = "<printer name>"} to talk to one printer when several share a channel. The
 * {@code printcraft.screen} module wraps all this so you can {@code term.redirect} onto the side screen.
 */
public final class CcWireless implements PrinterBlockEntity.WirelessHook {
    private static final double RANGE = 64;
    private final Map<PrinterBlockEntity, Link> links = new WeakHashMap<>();

    public static void register() {
        PrinterBlockEntity.wirelessHook = new CcWireless();
    }

    @Override
    public void tick(PrinterBlockEntity printer) {
        Level level = printer.getLevel();
        if (level == null || level.getServer() == null) {
            return;
        }
        Link link = links.computeIfAbsent(printer, Link::new);
        boolean ender = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(printer.antenna().getItem()).getPath()
                .equals("wireless_modem_advanced");
        if (!link.joined) {
            link.network = ComputerCraftAPI.getWirelessNetwork(level.getServer());
            link.network.addReceiver(link);
            link.joined = true;
        }
        link.ender = ender;
        Packet p;
        int handled = 0;
        while ((p = link.inbox.poll()) != null && handled++ < 64) {
            handle(printer, link, p);
        }
    }

    @Override
    public void leave(PrinterBlockEntity printer) {
        Link link = links.remove(printer);
        if (link != null && link.joined && link.network != null) {
            link.network.removeReceiver(link);
            link.joined = false;
        }
    }

    private static void handle(PrinterBlockEntity printer, Link link, Packet packet) {
        if (!(packet.payload() instanceof Map<?, ?> msg)) {
            return;
        }
        Object kind = msg.get("printcraft");
        Object target = msg.get("target");
        if (target instanceof String t && !t.isEmpty() && !t.equalsIgnoreCase(printer.device().name())
                && !t.equalsIgnoreCase(printer.device().mac())) {
            return; // for another printer
        }
        String op = msg.get("op") instanceof String o ? o : "";
        List<Object> args = args(msg.get("args"));
        if ("screen".equals(kind)) {
            screen(printer, op, args);
            Object ops = msg.get("ops");
            if (ops instanceof Map<?, ?> batch) {
                // several drawing steps in one message: {ops = {{op=..., args={...}}, ...}}
                for (int i = 1; i <= batch.size(); i++) {
                    if (batch.get((double) i) instanceof Map<?, ?> one && one.get("op") instanceof String o2) {
                        screen(printer, o2, args(one.get("args")));
                    }
                }
            }
        } else if ("control".equals(kind)) {
            Map<String, Object> reply = new HashMap<>();
            reply.put("printcraft", "status");
            reply.put("name", printer.device().name());
            boolean ok = switch (op) {
                case "start", "resume" -> printer.start();
                case "pause" -> printer.pause();
                case "cancel" -> printer.cancel();
                case "setSpeed" -> {
                    try {
                        printer.setSpeedMode(com.evoled.printcraft.common.SpeedMode.valueOf(
                                String.valueOf(args.isEmpty() ? "" : args.get(0)).toUpperCase(Locale.ROOT)));
                        yield true;
                    } catch (IllegalArgumentException ex) {
                        yield false;
                    }
                }
                default -> true; // "status" and anything else: just report
            };
            reply.put("ok", ok);
            reply.put("status", new PrinterPeripheral(printer).getStatus());
            link.send(packet.replyChannel(), printer.wirelessChannel(), reply);
        }
    }

    private static List<Object> args(Object raw) {
        List<Object> out = new java.util.ArrayList<>();
        if (raw instanceof Map<?, ?> m) {
            for (int i = 1; i <= m.size(); i++) {
                out.add(m.get((double) i));
            }
        }
        return out;
    }

    private static void screen(PrinterBlockEntity printer, String op, List<Object> a) {
        SideTerminal t = printer.sideTerm;
        if (op.isEmpty()) {
            return;
        }
        if (op.equals("reset")) {
            printer.resetSideTerm();
            return;
        }
        printer.markSideTermUsed();
        switch (op) {
            case "write" -> t.write(str(a, 0));
            case "blit" -> t.blit(str(a, 0), str(a, 1), str(a, 2));
            case "clear" -> t.clear();
            case "clearLine" -> t.clearLine();
            case "setCursorPos" -> t.setCursorPos(num(a, 0) - 1, num(a, 1) - 1);
            case "setTextColour", "setTextColor" -> t.setTextColour(colourIndex(num(a, 0)));
            case "setBackgroundColour", "setBackgroundColor" -> t.setBackgroundColour(colourIndex(num(a, 0)));
            case "scroll" -> t.scroll(num(a, 0));
            default -> {
            }
        }
    }

    private static String str(List<Object> a, int i) {
        return i < a.size() && a.get(i) != null ? String.valueOf(a.get(i)) : "";
    }

    private static int num(List<Object> a, int i) {
        return i < a.size() && a.get(i) instanceof Number n ? n.intValue() : 0;
    }

    /** CC colours are bits (colours.red = 16384): which of the 16 is it. */
    private static int colourIndex(int bits) {
        return bits <= 0 ? 0 : Math.min(15, Integer.numberOfTrailingZeros(bits));
    }

    /** One monitor's place on the wireless network. */
    private static final class Link implements PacketReceiver, PacketSender {
        private final PrinterBlockEntity printer;
        final ConcurrentLinkedQueue<Packet> inbox = new ConcurrentLinkedQueue<>();
        PacketNetwork network;
        boolean joined, ender;

        Link(PrinterBlockEntity printer) {
            this.printer = printer;
        }

        @Override
        public Level getLevel() {
            return printer.getLevel();
        }

        @Override
        public Vec3 getPosition() {
            return printer.getBlockPos().above().getCenter();
        }

        @Override
        public double getRange() {
            return ender ? Double.MAX_VALUE : RANGE;
        }

        @Override
        public boolean isInterdimensional() {
            return ender;
        }

        @Override
        public String getSenderID() {
            return "printcraft:" + printer.device().name();
        }

        // modems send from the computer thread: queue it for the next server tick
        @Override
        public void receiveSameDimension(Packet packet, double distance) {
            if (packet.channel() == printer.wirelessChannel() && packet.sender() != this) {
                inbox.add(packet);
            }
        }

        @Override
        public void receiveDifferentDimension(Packet packet) {
            if (ender && packet.channel() == printer.wirelessChannel() && packet.sender() != this) {
                inbox.add(packet);
            }
        }

        void send(int channel, int replyChannel, Object payload) {
            if (network == null) {
                return;
            }
            Packet p = new Packet(channel, replyChannel, payload, this);
            if (ender) {
                network.transmitInterdimensional(p);
            } else {
                network.transmitSameDimension(p, RANGE);
            }
        }
    }
}
