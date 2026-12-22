package cn.mockround.speech;

import org.junit.jupiter.api.Test;
import java.nio.*;
import static org.assertj.core.api.Assertions.*;

class SpeechServiceTest {
    @Test
    void interviewerSelectsPresetVoiceAndKeepsLegacyDefault() {
        assertThat(SpeechService.voiceFor(null)).isEqualTo("Cherry");
        assertThat(SpeechService.voiceFor("lin")).isEqualTo("Cherry");
        assertThat(SpeechService.voiceFor("zhou")).isEqualTo("Kai");
        assertThat(SpeechService.voiceFor("chen")).isEqualTo("Serena");
        assertThat(SpeechService.voiceFor("gu")).isEqualTo("Andre");
        assertThat(SpeechService.voiceFor("xu")).isEqualTo("Maia");
        assertThat(SpeechService.voiceFor("cheng")).isEqualTo("Ethan");
        assertThatThrownBy(() -> SpeechService.voiceFor("unknown"))
                .isInstanceOf(cn.mockround.common.ApiException.class);
    }

    @Test
    void completeSpeechUsesActualPcmSizeWithoutChangingOtherChunks() {
        var b = ByteBuffer.allocate(3244).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF....WAVEfmt ".getBytes()).putInt(16).putShort((short)1);
        b.position(36).put("data".getBytes()).putInt(0x7fffff9b);
        b.putInt(4, 0x7fffffbf);
        SpeechService.finalizePcmHeader(b.array());
        assertThat(b.getInt(4)).isEqualTo(3236);
        assertThat(b.getInt(40)).isEqualTo(3200);
        b.putInt(40, 3152);
        SpeechService.finalizePcmHeader(b.array());
        assertThat(b.getInt(40)).isEqualTo(3152);
        b.position(36).put("LIST".getBytes()).putInt(0x7fffff9b);
        SpeechService.finalizePcmHeader(b.array());
        assertThat(b.getInt(40)).isEqualTo(0x7fffff9b);
    }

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
