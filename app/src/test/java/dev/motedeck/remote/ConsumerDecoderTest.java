package dev.motedeck.remote;

import static android.view.KeyEvent.KEYCODE_VOICE_ASSIST;
import static dev.motedeck.remote.Keys.NETFLIX;
import static dev.motedeck.remote.Keys.YOUTUBE;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class ConsumerDecoderTest {
    private static final String TIME = "[     723.005019] ";
    private static final String YT = "0004 0004 000c0077", NF = "0004 0004 000C0078";
    private static final String DOWN = "0001 00f0 00000001", UP = "0001 00F0 00000000";
    private static final String SYN = "0000 0000 00000000", DROP = "0000 0003 00000000";
    private static final String CUSTOM = "0004 0004 000c1234";
    private static final String SEARCH = "0004 0004 000c0221";
    private static final String SEARCH_DOWN = "0001 00d9 00000001", SEARCH_UP = "0001 00d9 00000000";
    private static final int CUSTOM_SIGNAL = (240 << 16) | 0x1234, SEARCH_SIGNAL = (217 << 16) | 0x221;
    private final List<Integer> edges = new ArrayList<>();
    private final List<Integer> probes = new ArrayList<>();
    private int cancellations;
    private ConsumerDecoder decoder = new ConsumerDecoder(
            (key, down) -> edges.add(down ? key : -key), () -> cancellations++);

    private void learn(int signal) {
        decoder = new ConsumerDecoder((key, down) -> edges.add(down ? key : -key),
                () -> cancellations++, signal, probes::add);
    }

    private void packet(String... members) {
        for (String member : members) decoder.accept(TIME + member);
        decoder.accept(TIME + SYN);
    }

    private void expect(Integer... expected) {
        assertEquals(Arrays.asList(expected), edges);
    }

    @Test public void onlyCompletePacketsDispatchAndBothUnknownKeysStayDistinct() {
        decoder.accept(TIME + YT);
        decoder.accept(TIME + DOWN);
        expect();
        decoder.accept(TIME + SYN);
        expect(YOUTUBE);
        packet(YT, UP, NF, DOWN);
        packet(UP);
        expect(YOUTUBE, -YOUTUBE, NETFLIX, -NETFLIX);
    }

    @Test public void repeatDuplicateDownAndOrphanReleaseAreIgnored() {
        packet(NF, UP);
        packet(UP);
        packet(NF, DOWN);
        packet(NF, DOWN);
        packet("0001 00f0 00000002");
        packet(NF, "0001 00f0 00000002");
        packet(UP);
        packet(NF, UP);
        expect(NETFLIX, -NETFLIX);
    }

    @Test public void explicitVoiceKeysAndRecognizedConsumerVoiceWork() {
        packet("0001 0246 00000001");
        packet("0001 0246 00000002");
        packet("0001 0246 00000000");
        packet("0004 0004 000c01cb", "0001 0247 00000001");
        packet("0001 0247 00000000");
        packet("0004 0004 000c00cf", DOWN);
        packet(UP);
        int v = KEYCODE_VOICE_ASSIST;
        expect(v, -v, v, -v, v, -v);
    }

    @Test public void separateVoiceSourcesDoNotDoubleFireOrStealAppReleases() {
        packet("0001 0246 00000001");
        packet("0001 0247 00000001");
        packet(NF, DOWN);
        packet("0001 0246 00000000");
        packet(UP);
        packet("0001 0247 00000000");
        expect(KEYCODE_VOICE_ASSIST, NETFLIX, -NETFLIX, -KEYCODE_VOICE_ASSIST);
    }

    @Test public void noUnknownDownWithoutExactlyTheExpectedScanAndEvKey() {
        packet(DOWN, UP);
        packet(YT);
        packet(DOWN);
        packet("0004 0004 00070077", DOWN);
        packet("0004 0004 000c0076", DOWN);
        packet("0004 0004 ffffffff", DOWN);
        packet(YT, "0001 0067 00000001", DOWN);
        packet(NF, "0001 0246 00000001");
        packet(YT, NF, DOWN);
        packet(NF, "0002 0000 00000001", DOWN);
        packet("0001 001e 00000001", "0001 001e 00000000");
        packet("0001 0073 00000001");
        packet("0001 0074 00000001");
        expect();
    }

    @Test public void unrelatedAndMismatchedUpDoNotReleaseHeldKey() {
        packet(YT, DOWN);
        packet(NF, UP);
        packet("0004 0004 000c0041", UP);
        packet("0001 0067 00000000");
        expect(YOUTUBE);
        packet(UP);
        expect(YOUTUBE, -YOUTUBE);
    }

    @Test public void ambiguousMissingScanCancelsInsteadOfGuessing() {
        packet(YT, DOWN);
        packet(NF, DOWN);
        packet(UP);
        assertEquals(1, cancellations);
        packet(NF, UP);
        packet(YT, UP);
        expect(YOUTUBE, NETFLIX);
    }

    @Test public void droppedPacketIsDiscardedUntilNextSynAndDoesNotSynthesizeTap() {
        packet(YT, DOWN);
        packet(YT, UP, DROP, NF, DOWN);
        packet(UP);
        assertEquals(1, cancellations);
        expect(YOUTUBE);
        packet(NF, DOWN);
        packet(UP);
        expect(YOUTUBE, NETFLIX, -NETFLIX);
    }

    @Test public void malformedOrOversizedInputNeverCommitsPendingEdges() {
        packet(YT, DOWN, "0001 00f0 ffffffff");
        packet(YT, DOWN, "0001 xx00 00000001");
        packet(NF, DOWN, "/dev/input/event6: 0001 0246 00000001");
        packet("0004 0004 000c0077\n0001 00f0 00000001");
        packet("0001 0246 00000001 trailing");
        packet(YT, DOWN, new String(new char[ConsumerDecoder.MAX_LINE + 1]));
        decoder.accept(TIME + NF);
        decoder.accept(null);
        packet(DOWN);
        decoder.accept(TIME + YT);
        decoder.accept(TIME + DOWN);
        for (int i = 0; i < 50; i++) decoder.accept(TIME + "0001 00f0 00000002");
        packet();
        expect();
        packet(NF, DOWN, UP);
        expect(NETFLIX, -NETFLIX);
    }

    @Test public void staleScanAndDisconnectCannotLeakIntoNextPress() {
        decoder.accept("[     721.000000] " + YT);
        packet(DOWN);
        decoder.accept(TIME + NF);
        decoder.cancel();
        packet(DOWN);
        expect();
        packet(NF, DOWN);
        decoder.cancel();
        decoder.cancel();
        packet(UP);
        assertEquals(1, cancellations);
        expect(NETFLIX);
    }

    @Test public void knownAssistantUsageNeedsNoLearnedSignal() {
        learn(0);
        packet("0004 0004 000c01cb", DOWN);
        packet(UP);
        packet("0004 0004 000c00cf", DOWN, UP);
        expect(KEYCODE_VOICE_ASSIST, -KEYCODE_VOICE_ASSIST, KEYCODE_VOICE_ASSIST, -KEYCODE_VOICE_ASSIST);
        assertTrue(probes.isEmpty());
    }

    @Test public void candidatesWaitForReportIgnoreRepeatsAndNeverTriggerActions() {
        learn(0);
        decoder.accept(TIME + CUSTOM);
        decoder.accept(TIME + DOWN);
        assertTrue(probes.isEmpty());
        packet();
        packet(CUSTOM, DOWN);
        packet(CUSTOM, "0001 00f0 00000002");
        packet(UP);
        packet(CUSTOM, DOWN, UP);
        packet(SEARCH, SEARCH_DOWN);
        packet(SEARCH_DOWN);
        packet(SEARCH_UP);
        packet(SEARCH_DOWN, SEARCH_UP);
        packet(SEARCH, DOWN, UP);
        expect();
        assertEquals(Arrays.asList(CUSTOM_SIGNAL, CUSTOM_SIGNAL, SEARCH_SIGNAL, 217 << 16,
                (240 << 16) | 0x221), probes);
    }

    @Test public void noUsageIsDiagnosticOnlyAndInvalidSavedValuesNeverBind() {
        learn(-1);
        packet(DOWN);
        packet(DOWN);
        packet(UP);
        packet("0004 0004 00000000", DOWN, UP);
        learn(240 << 16);
        packet(DOWN, UP);
        assertEquals(Arrays.asList(-1, -1, -1), probes);
        expect();
    }

    @Test public void typingStandardControlsAndUnrelatedPagesAreNotCandidates() {
        learn((240 << 16) | 0xe9);
        for (String scan : new String[]{"00070004", "00071234", "00011234", "ff001234",
                "000c0001", "000c0030", "000c0042", "000c00e2", "000c00e9", "000c00ea",
                "000c0189", "000c019e", "000c0223", "000c0224", "000c00cd", "000c00d8"}) {
            packet("0004 0004 " + scan, DOWN, UP);
            packet("0004 0004 " + scan, SEARCH_DOWN, SEARCH_UP);
        }
        packet(CUSTOM, "0001 001e 00000001", "0001 001e 00000000");
        packet("0001 0073 00000001", "0001 0073 00000000");
        packet(YT, DOWN, UP, NF, DOWN, UP);
        expect(YOUTUBE, -YOUTUBE, NETFLIX, -NETFLIX);
        assertTrue(probes.isEmpty());
    }

    @Test public void invalidPacketDoesNotExposeCandidatesOrPreventAnotherAttempt() {
        learn(0);
        packet(CUSTOM, DOWN, DROP);
        packet(CUSTOM, DOWN, "broken");
        packet(SEARCH, SEARCH_DOWN, "0001 00f0 ffffffff");
        packet(SEARCH, SEARCH_DOWN, YT);
        assertTrue(probes.isEmpty());
        packet(CUSTOM, DOWN, UP, SEARCH, SEARCH_DOWN, SEARCH_UP);
        assertEquals(Arrays.asList(CUSTOM_SIGNAL, SEARCH_SIGNAL), probes);
        expect();
    }

    @Test public void learnedCustomSignalMatchesExactlyAndReleasesWithoutScan() {
        learn(CUSTOM_SIGNAL);
        packet("0004 0004 000c1235", DOWN, UP);
        packet("0004 0004 00071234", DOWN, UP);
        packet(CUSTOM, DOWN);
        packet(CUSTOM, DOWN);
        packet("0001 00f0 00000002");
        packet(SEARCH_UP);
        packet("0004 0004 000c1235", UP);
        expect(KEYCODE_VOICE_ASSIST);
        packet(UP);
        packet(CUSTOM, DOWN, CUSTOM, UP);
        assertEquals(Arrays.asList((240 << 16) | 0x1235), probes);
        expect(KEYCODE_VOICE_ASSIST, -KEYCODE_VOICE_ASSIST, KEYCODE_VOICE_ASSIST, -KEYCODE_VOICE_ASSIST);
    }

    @Test public void learnedSearchIsDistinctFromUnknownAndCanCoexistWithNetflix() {
        learn(SEARCH_SIGNAL);
        packet(SEARCH, SEARCH_DOWN);
        packet(SEARCH_DOWN);
        packet(NF, DOWN);
        packet(UP);
        packet(SEARCH_UP);
        packet(SEARCH, DOWN, UP);
        packet(SEARCH_DOWN, SEARCH_UP);
        expect(KEYCODE_VOICE_ASSIST, NETFLIX, -NETFLIX, -KEYCODE_VOICE_ASSIST,
                KEYCODE_VOICE_ASSIST, -KEYCODE_VOICE_ASSIST);
        assertEquals(Arrays.asList((240 << 16) | 0x221), probes);
    }

    @Test public void learnedSearchToleratesAlternatingMissingUsageButNeverAnotherControl() {
        learn(217 << 16);
        packet(SEARCH, SEARCH_DOWN, SEARCH_UP);
        packet(SEARCH_DOWN, SEARCH, SEARCH_UP);
        packet("0004 0004 000c00e9", SEARCH_DOWN, SEARCH_UP);
        packet("0004 0004 00070221", SEARCH_DOWN, SEARCH_UP);
        expect(KEYCODE_VOICE_ASSIST, -KEYCODE_VOICE_ASSIST, KEYCODE_VOICE_ASSIST, -KEYCODE_VOICE_ASSIST);
        assertTrue(probes.isEmpty());
    }

    @Test public void learnedBareSearchAndDedicatedVoiceEventsAreDeduplicated() {
        learn(217 << 16);
        packet(SEARCH_DOWN);
        packet("0001 0246 00000001");
        packet(SEARCH_UP);
        packet("0001 0246 00000000");
        expect(KEYCODE_VOICE_ASSIST, -KEYCODE_VOICE_ASSIST);
        assertTrue(probes.isEmpty());
        assertFalse(ConsumerDecoder.handlesScan(217));
    }

    @Test public void packedSignalRejectsInvalidSourcesAndReservedButtons() {
        assertEquals(240, VoiceSignal.scan(CUSTOM_SIGNAL));
        assertEquals(0x1234, VoiceSignal.usage(CUSTOM_SIGNAL));
        for (int n : new int[]{CUSTOM_SIGNAL, SEARCH_SIGNAL, 217 << 16, (240 << 16) | 0xffff,
                (240 << 16) | 0x221}) assertTrue(VoiceSignal.valid(n));
        for (int n : new int[]{-1, 0, 240 << 16, (217 << 16) | 1, (582 << 16) | 0x1234,
                (30 << 16) | 0x1234, (240 << 16) | 0x77, (240 << 16) | 0x78,
                (240 << 16) | 0xcf, (240 << 16) | 0x1cb, (240 << 16) | 0x223})
            assertFalse(VoiceSignal.valid(n));
    }
}
