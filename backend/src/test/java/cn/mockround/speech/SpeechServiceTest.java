package cn.mockround.speech;

import org.junit.jupiter.api.Test;
import java.nio.*;
import static org.assertj.core.api.Assertions.*;

class SpeechServiceTest {
    @Test
    void onlyDownloadsFromVendorStorageOverTls() {
        var url = "http://dashscope-result-bj.oss-cn-beijing.aliyuncs.com/example.wav?a=b";
        assertThat(SpeechService.trustedAudio(url).getScheme()).isEqualTo("https");
        assertThatThrownBy(() -> SpeechService.trustedAudio("https://example.org/file.wav"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsInvalidOrOversizePcm() {
        var b = ByteBuffer.allocate(3244).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF....WAVE".getBytes()).putShort(20,(short)1).putShort(22,(short)1)
                .putInt(24,16000).putShort(34,(short)16).putInt(40,3200);
        assertThat(SpeechService.validRecording(b.array())).isTrue();
        b.putInt(24,8000);
        assertThat(SpeechService.validRecording(b.array())).isFalse();
        assertThat(SpeechService.validRecording(new byte[0])).isFalse();
    }
}
