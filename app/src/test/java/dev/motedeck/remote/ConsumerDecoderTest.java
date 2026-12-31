package dev.motedeck.remote;

import static android.view.KeyEvent.KEYCODE_VOICE_ASSIST;
import static dev.motedeck.remote.Keys.NETFLIX;
import static dev.motedeck.remote.Keys.YOUTUBE;
import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class ConsumerDecoderTest {
    private static final String TIME = "[     723.005019] ";
    private static final String YT = "0004 0004 000c0077", NF = "0004 0004 000C0078";
    private static final String DOWN = "0001 00f0 00000001", UP = "0001 00F0 00000000";
    private static final String SYN = "0000 0000 00000000", DROP = "0000 0003 00000000";
    private final List<Integer> edges = new ArrayList<>();
    private int cancellations;
    private final ConsumerDecoder decoder = new ConsumerDecoder(
            (key, down) -> edges.add(down ? key : -key), () -> cancellations++);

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
}
