package id.ramdan.tango;

import org.junit.Test;
import static org.junit.Assert.*;
import static androidx.media3.transformer.ExportException.*;
import static id.ramdan.tango.ExportRecovery.Step.*;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class ExportRecoveryTest {
    @Test public void repeatedCodecErrorsAreBounded() {
        ExportRecovery state = new ExportRecovery();
        assertFalse(state.compatible());
        assertEquals(COMPATIBLE, state.next(ERROR_CODE_ENCODER_INIT_FAILED));
        assertTrue(state.compatible());
        assertEquals(STOP, state.next(ERROR_CODE_MUXING_TIMEOUT));
    }

    @Test public void nonSeekableInputAndCodecEachGetOneRetry() {
        ExportRecovery state = new ExportRecovery();
        assertEquals(COPY, state.next(ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE));
        assertEquals(COMPATIBLE, state.next(ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED));
        assertEquals(STOP, state.next(ERROR_CODE_IO_UNSPECIFIED));
    }

    @Test public void removedFileIsNotRetried() {
        ExportRecovery state = new ExportRecovery();
        assertEquals(STOP, state.next(ERROR_CODE_IO_NO_PERMISSION));
        assertEquals(STOP, state.next(ERROR_CODE_IO_FILE_NOT_FOUND));
        assertFalse(state.compatible());
    }
}
