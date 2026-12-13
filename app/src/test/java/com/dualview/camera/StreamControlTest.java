package com.dualview.camera;

import org.junit.Test;
import java.io.*;
import static org.junit.Assert.*;

public class StreamControlTest {
    @Test public void legacyCameraStatusHasUnknownCapability() throws Exception {
        StreamControl.Status result = StreamControl.readStatus(StreamControl.status(1, "Front"));
        assertEquals(1, result.mode); assertEquals("Front", result.text); assertNull(result.bothSupported);
    }
    @Test public void capabilityExtensionPreservesLegacyStatusAndBothValues() throws Exception {
        for (boolean supported : new boolean[] {true, false}) {
            byte[] bytes = StreamControl.status(0, "Rear", supported);
            DataInputStream oldReader = new DataInputStream(new ByteArrayInputStream(bytes));
            assertEquals(0x53, oldReader.readUnsignedByte()); assertEquals(0, oldReader.readUnsignedByte()); assertEquals("Rear", oldReader.readUTF());
            assertEquals(supported, StreamControl.readStatus(bytes).bothSupported);
        }
    }
    @Test(expected = IOException.class) public void malformedCapabilityRejected() throws Exception {
        byte[] bytes = StreamControl.status(0, "Rear", true); bytes[bytes.length - 1] = 2; StreamControl.readStatus(bytes);
    }
    @Test public void allCameraChoicesRoundTrip() throws Exception {
        for (int mode = 0; mode < 3; mode++) assertEquals(mode, StreamControl.readSelection(StreamControl.selection(mode)));
    }
    @Test(expected = IOException.class) public void invalidCameraChoiceRejected() throws Exception {
        StreamControl.readSelection(new byte[] {0x43, 3});
    }
    @Test(expected = IOException.class) public void malformedCommandRejected() throws Exception {
        StreamControl.readSelection(new byte[] {0x43, 1, 9});
    }
    @Test public void statusCarriesActualModeAndExplanation() throws Exception {
        DataInputStream input = new DataInputStream(new ByteArrayInputStream(StreamControl.status(0, "Single camera only")));
        assertEquals(0x53, input.readUnsignedByte()); assertEquals(0, input.readUnsignedByte()); assertEquals("Single camera only", input.readUTF());
    }
    @Test public void controlAndVideoAreIndependentlyEncrypted() throws Exception {
        byte[] key = SecureFrames.random(32);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(); DataOutputStream out = new DataOutputStream(bytes);
        SecureFrames.write(out, key, StreamControl.selection(2));
        SecureFrames.write(out, key, FrameProtocol.encode(1, 90, new byte[] {1, 2, 3}));
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()));
        assertEquals(2, StreamControl.readSelection(SecureFrames.readPayload(in, key)));
        assertEquals(1, SecureFrames.read(in, key).camera);
    }
    @Test public void separateDevicesUseSeparateKeysAndSelections() throws Exception {
        byte[] first = SecureFrames.random(32), second = SecureFrames.random(32);
        ByteArrayOutputStream a = new ByteArrayOutputStream(), b = new ByteArrayOutputStream();
        SecureFrames.write(new DataOutputStream(a), first, StreamControl.selection(0));
        SecureFrames.write(new DataOutputStream(b), second, StreamControl.selection(2));
        assertEquals(0, StreamControl.readSelection(SecureFrames.readPayload(new DataInputStream(new ByteArrayInputStream(a.toByteArray())), first)));
        assertEquals(2, StreamControl.readSelection(SecureFrames.readPayload(new DataInputStream(new ByteArrayInputStream(b.toByteArray())), second)));
    }
}
