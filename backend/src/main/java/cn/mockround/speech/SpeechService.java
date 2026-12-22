package cn.mockround.speech;

import cn.mockround.ai.TaskLog;
import cn.mockround.common.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Duration;
import java.util.*;

@Service
public class SpeechService {
    private static final int AUDIO_LIMIT = 8 * 1024 * 1024;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private final ObjectMapper json;
    private final String base;
    private final String key;
    private final TaskLog log;

    public SpeechService(@Value("${mockround.speech.base-url}") String base, @Value("${mockround.speech.key:}") String key,
                         ObjectMapper json, TaskLog log) {
        this.base = base.replaceFirst("/$","");
        this.key = key;
        this.json = json;
        this.log = log;
    }

    public boolean configured() { return !key.isBlank(); }

    static String voiceFor(String interviewer) {
        // Older clients and guided practice omit the interviewer.
        return switch (Objects.toString(interviewer, "lin")) {
            case "lin" -> "Cherry";
            case "zhou" -> "Kai";
            case "chen" -> "Serena";
            case "gu" -> "Andre";
            case "xu" -> "Maia";
            case "cheng" -> "Ethan";
            default -> throw ApiException.bad("请选择可用的面试官");
        };
    }

    public byte[] speak(String text, String interviewer) {
        if (text == null || text.isBlank() || text.length() > 600) throw ApiException.bad("单段播报限 1 至 600 字");
        String voice = voiceFor(interviewer);
        return measured("语音合成", () -> {
            var out = post("/api/v1/services/aigc/multimodal-generation/generation",
                    Map.of("model","qwen3-tts-flash","input",Map.of("voice",voice,"language_type","Chinese","text",text)));
            var audio = out.path("output").path("audio");
            String raw = audio.path("data").asText("");
            byte[] wav;
            if (!raw.isBlank()) wav = Base64.getDecoder().decode(raw);
            else {
                URI uri = trustedAudio(audio.path("url").asText());
                var download = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(16)).GET().build();
                wav = send(download, AUDIO_LIMIT);
            }
            if (!wave(wav)) throw new IOException("audio");
            finalizePcmHeader(wav);
            return wav;
        });
    }

    // Some complete TTS responses still carry streaming length placeholders. Only
    // normalize the canonical PCM layout. Other WAVs may have additional chunks.
    static void finalizePcmHeader(byte[] wav) {
        if (!wave(wav)) return;
        var bytes = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
        if (wav[12]!='f' || wav[13]!='m' || wav[14]!='t' || wav[15]!=' ' || bytes.getInt(16)!=16
                || bytes.getShort(20)!=1 || wav[36]!='d' || wav[37]!='a' || wav[38]!='t' || wav[39]!='a') return;
        if (Integer.toUnsignedLong(bytes.getInt(40)) > wav.length - 44) {
            bytes.putInt(4, wav.length - 8);
            bytes.putInt(40, wav.length - 44);
        }
    }

    static URI trustedAudio(String url) {
        URI value = URI.create(url);
        if (value.getHost() == null || value.getUserInfo()!=null || value.getPort() != -1
                || !value.getHost().matches("dashscope-result-[a-z0-9-]+\\.oss-[a-z0-9-]+\\.aliyuncs\\.com")
                || !Set.of("http","https").contains(value.getScheme())) throw new IllegalArgumentException();
        return URI.create("https" + url.substring(url.indexOf(':')));
    }

    public String transcribe(byte[] audio) {
        if (!validRecording(audio)) throw ApiException.bad("请提交 16 kHz 单声道的 WAV 录音，时长不超过 3 分钟");
        return measured("语音识别", () -> {
            String data = "data:audio/wav;base64," + Base64.getEncoder().encodeToString(audio);
            var content = Map.of("type","input_audio","input_audio",Map.of("data",data));
            var msg = Map.of("role","user","content",List.of(content));
            var result = post("/compatible-mode/v1/chat/completions",
                    Map.of("model","qwen3-asr-flash","messages",List.of(msg),"stream",false,"asr_options",Map.of("enable_itn",false)));
            String transcript = result.path("choices").path(0).path("message").path("content").asText("").strip();
            if (transcript.isEmpty()) throw ApiException.bad("没有识别到语音，请重新录制或改用文字");
            return transcript;
        });
    }

    private static boolean wave(byte[] bytes) {
        return bytes.length >= 44 && bytes[0]=='R' && bytes[1]=='I' && bytes[2]=='F' && bytes[3]=='F'
                && bytes[8]=='W' && bytes[9]=='A' && bytes[10]=='V' && bytes[11]=='E';
    }

    static boolean validRecording(byte[] bytes) {
        if (!wave(bytes) || bytes.length < 3244 || bytes.length > 180*32000+44) return false;
        ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        return b.getShort(20)==1 && b.getShort(22)==1 && b.getInt(24)==16000 && b.getShort(34)==16
                && b.getInt(40)==bytes.length-44;
    }

    private JsonNode post(String path,Object body) throws Exception {
        var req = HttpRequest.newBuilder(URI.create(base + path))
                .header("Content-Type","application/json").header("Authorization","Bearer " + key)
                .timeout(Duration.ofSeconds(28)).POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(body))).build();
        return json.readTree(send(req, 12*1024*1024));
    }

    private byte[] send(HttpRequest request,int limit) throws Exception {
        var response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        try (var in = response.body()) {
            if (response.statusCode()!=200) throw new IOException("service");
            var bytes = in.readNBytes(limit+1);
            if (bytes.length>limit) throw new IOException("size");
            return bytes;
        }
    }

    @FunctionalInterface
    interface Operation<T> { T run() throws Exception; }

    private <T> T measured(String task,Operation<T> op) {
        if (!configured()) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,"语音服务未配置，可使用文字面试");
        long start = System.nanoTime();
        try {
            T result = op.run();
            log.record(task,"成功",start);
            return result;
        } catch (ApiException e) {
            log.record(task,"未识别",start);
            throw e;
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            log.record(task,e instanceof HttpTimeoutException ? "超时" : "服务异常",start);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,task+"暂时不可用，请重试或改用文字");
        }
    }
}
