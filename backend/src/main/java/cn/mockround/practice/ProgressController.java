package cn.mockround.practice;

import cn.mockround.auth.Current;
import cn.mockround.bank.BankService;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api")
public class ProgressController {
    private final ProgressService progress;
    private final BankService bank;

    public ProgressController(ProgressService progress, BankService bank) {
        this.progress = progress;
        this.bank = bank;
    }

    record Flag(String field, boolean value) {}

    @GetMapping("/progress")
    List<ProgressService.Progress> all() { return progress.all(Current.id()); }

    @PutMapping("/progress/{id}")
    List<ProgressService.Progress> mark(@PathVariable long id, @RequestBody Flag flag) {
        progress.set(Current.id(),id,flag.field(),flag.value());
        return all();
    }

    @GetMapping("/questions/{id}/hint")
    Map<String, String> hint(@PathVariable long id) {
        return Map.of("hint",bank.published(id).body().hint());
    }
}
