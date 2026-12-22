package cn.mockround.speech;

import cn.mockround.ai.ModelClient;
import cn.mockround.auth.Current;
import cn.mockround.common.ApiException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class SpeechController {
    private final SpeechService speech;
    private final ModelClient model;
    private final StringRedisTemplate redis;

    public SpeechController(SpeechService speech, ModelClient model, StringRedisTemplate redis) {
        this.speech = speech;
        this.model = model;
        this.redis = redis;
    }

    record Read(String text, String interviewer) {}

    @GetMapping("/services")
    Map<String,Boolean> status() {
        return Map.of("speech",speech.configured(),"llm",model.configured());
    }

    @PostMapping(value="/speech/speak",produces="audio/wav")
    ResponseEntity<byte[]> speak(@RequestBody Read read) {
        limit();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType("audio/wav"))
                .body(speech.speak(read.text(), read.interviewer()));
    }

    @PostMapping(value="/speech/transcribe",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    Map<String,String> hear(@RequestPart MultipartFile audio) throws IOException {
        limit();
        return Map.of("text",speech.transcribe(audio.getBytes()));
    }

    private void limit() {
        String key = "mr:speech:" + Current.id();
        var count = redis.opsForValue().increment(key);
        if (count != null && count==1) redis.expire(key,Duration.ofMinutes(1));
        if (count != null && count>35) throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,"请稍后重试语音服务");
    }
}
