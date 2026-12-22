package cn.mockround.interview;

import cn.mockround.auth.Current;
import cn.mockround.bank.Bank.Summary;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import static cn.mockround.interview.Interview.*;

@RestController
@RequestMapping("/api/interviews")
public class InterviewController {
    private final InterviewService interviews;
    private final InterviewStore store;

    private final JobMatcher matcher;

    public InterviewController(InterviewService interviews, InterviewStore store, JobMatcher matcher) {
        this.interviews = interviews;
        this.store = store;
        this.matcher = matcher;
    }

    @PostMapping("/match")
    JobMatcher.Result match(@RequestBody JobMatcher.Request request) { return matcher.match(request); }

    @PostMapping("/coaching")
    Screen coaching(@RequestBody Coaching.Config config) { return interviews.startCoach(Current.id(),config); }

    @PostMapping("/{id}/coaching/retry")
    Report retryCoach(@PathVariable long id) { return interviews.retryCoach(Current.id(),id); }

    @PostMapping
    Screen start(@RequestBody Start config) { return interviews.start(Current.id(),config); }

    @GetMapping
    List<Card> all() { return interviews.history(Current.id()); }

    @GetMapping("/{id}")
    Screen view(@PathVariable long id) { return interviews.view(Current.id(),id); }

    @PostMapping("/{id}/answer")
    Screen submit(@PathVariable long id,@RequestBody Submit body) { return interviews.submit(Current.id(),id,body); }

    @GetMapping("/{id}/report")
    Report report(@PathVariable long id) { return interviews.report(Current.id(),id); }

    @PostMapping("/{id}/retry/{index}")
    Report retry(@PathVariable long id, @PathVariable int index) { return interviews.retry(Current.id(),id,index); }

    @PostMapping("/{id}/retry-initial/{index}")
    Report retryInitial(@PathVariable long id, @PathVariable int index) {
        return interviews.retryInitial(Current.id(),id,index);
    }

    @PostMapping("/{id}/review/{index}")
    Summary assign(@PathVariable long id,@PathVariable int index) { return interviews.assign(Current.id(),id,index); }

    @DeleteMapping("/{id}")
    void delete(@PathVariable long id) { store.delete(Current.id(),id); }
}
