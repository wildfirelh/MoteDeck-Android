package dev.motedeck.remote;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import org.junit.Test;

import static org.junit.Assert.*;

public class BluetoothNodeTest {
    private static final String TARGET = "0123456789abcdef0123456789abcdef01234567";
    private static final String OTHER = "123456789abcdef0123456789abcdef012345678";
    private static final String PATH = "/dev/input/event13";
    private static final String BEGIN = "Input Manager State:\nEvent Hub State:\n"
            + "  BuiltInKeyboardId: -2\n  Devices:\n";
    private static final String DEVICE = "    8: Chromecast Remote\n"
            + "      Classes: KEYBOARD | DPAD | EXTERNAL\n"
            + "      Path: " + PATH + "\n"
            + "      Enabled: true\n"
            + "      Descriptor: " + TARGET + "\n"
            + "      Identifier: bus=0x0005, vendor=0x1234, product=0x4567, version=0xabcd\n";
    private static final String END = "  Unattached video devices:\n    <none>\n\nInput Reader State:\n";

    private static String resolve(String entries) throws IOException {
        return BluetoothNode.resolve(new BufferedReader(new StringReader(BEGIN + entries + END)), TARGET);
    }

    @Test public void requiresOneExactDescriptorAmongSeveralEntries() throws IOException {
        String other = DEVICE.replace(TARGET, OTHER).replace("8: ", "9: ").replace("event13", "event9");
        assertEquals(PATH, resolve(other + DEVICE));
        assertEquals(PATH, resolve(DEVICE + other));
        assertNull(resolve(other));
        assertNull(resolve(DEVICE + other.replace(OTHER, TARGET)));
        assertNull(resolve(other.replace(OTHER, TARGET).replace("0x0005", "0x0003") + DEVICE));
        assertNull(resolve(DEVICE + other.replace("event9", "event13")));
    }

    @Test public void supportsNumericClassesAndModernBluetoothAddressSuffix() throws IOException {
        String flags = "KEYBOARD | DPAD | EXTERNAL";
        assertEquals(PATH, resolve(DEVICE.replace(flags, "0x80000001")));
        assertEquals(PATH, resolve(DEVICE.replace(flags, "0x80000021")
                .replace("0xabcd", "0xabcd, bluetoothAddress=<not set>")));
        for (String classes : new String[]{"0x00000001", "0xc0000001", "0x80000002",
                "0x180000001", "KEYBOARD", "DPAD | EXTERNAL", "KEYBOARD | EXTERNAL | VIRTUAL",
                "NOT_KEYBOARD | EXTERNAL", "KEYBOARD | EXTERNAL_STYLUS"}) {
            assertNull(classes, resolve(DEVICE.replace(flags, classes)));
        }
    }

    @Test public void rejectsUntrustedPathsAndIneligibleOrAmbiguousMetadata() throws IOException {
        for (String path : new String[]{"/dev/input/event", "/dev/input/event-1", "/dev/input/event1 ",
                "/dev/input/event1;id", "/dev/input/event1/../event2", "event3", "/dev/input/event３"}) {
            assertNull(path, resolve(DEVICE.replace(PATH, path)));
        }
        assertNull(resolve(DEVICE.replace("0x0005", "0x0003")));
        assertNull(resolve(DEVICE.replace("0x0005", "0x00050")));
        assertNull(resolve(DEVICE.replace("Enabled: true", "Enabled: false")));
        assertNull(resolve(DEVICE.replace("      Enabled: true\n", "")));
        assertNull(resolve(DEVICE.replace("8: ", "-1: ")));
        assertNull(resolve(DEVICE + "      Path: /dev/input/event14\n"));
        assertNull(resolve(DEVICE + "      Descriptor: " + OTHER + "\n"));
        assertNull(resolve(DEVICE.replace("      Path: ", "    9: Other\n      Path: ")));
    }

    @Test public void malformedDescriptorsAreRejectedBeforeReading() throws IOException {
        for (String descriptor : new String[]{null, "", TARGET.substring(1), TARGET + "0",
                TARGET + "\n", "g" + TARGET.substring(1), TARGET + " "}) {
            BufferedReader reader = new BufferedReader(new StringReader(BEGIN + DEVICE + END));
            assertNull(BluetoothNode.resolve(reader, descriptor));
            assertEquals("Input Manager State:", reader.readLine());
        }
    }

    @Test public void stopsAtReaderHeadingIncludingDeviceCountAndLeavesRestUnread() throws IOException {
        for (String heading : new String[]{"Input Reader State:", "Input Reader State (Nums of device: 14):",
                "Input Processor State:"}) {
            String dump = BEGIN + DEVICE + END.replace("Input Reader State:", heading) + "after\n" + DEVICE;
            BufferedReader reader = new BufferedReader(new StringReader(dump.replace("\n", "\r\n")));
            assertEquals(PATH, BluetoothNode.resolve(reader, TARGET));
            assertEquals("after", reader.readLine());
        }
        assertEquals(PATH, BluetoothNode.resolve(
                new BufferedReader(new StringReader(BEGIN + DEVICE + "Input Reader State:")), TARGET));
    }

    @Test public void failsClosedOnMissingOrIncompleteSectionsAndExcessData() throws IOException {
        for (String dump : new String[]{DEVICE + END, BEGIN + DEVICE, BEGIN + DEVICE + BEGIN + DEVICE + END,
                BEGIN + END + DEVICE, BEGIN + DEVICE + " ".repeat(4097) + "\n" + END,
                BEGIN + DEVICE + "      comment\n".repeat(22000) + END}) {
            assertNull(BluetoothNode.resolve(new BufferedReader(new StringReader(dump)), TARGET));
        }
    }
}
