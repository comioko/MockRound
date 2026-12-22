package cn.mockround.ai;

import cn.mockround.bank.Bank.Item;
import org.junit.jupiter.api.Test;
import java.util.List;
import static cn.mockround.ai.Evaluation.*;
import static org.assertj.core.api.Assertions.assertThat;

class GradingServiceTest {
    final Item item = new Item("要点",1,"条件","错误","补充？","依据？",1,"依据");
    final List<Turn> turns = List.of(new Turn("允许吗？","允许"),new Turn("几个？","一个"));

    @Test
    void neverGrantsDuplicatedPointsOrFabricatedEvidence() {
        var covered = new Decision(0,"已覆盖",1,"允许",0,"给出肯定答复",0,"");
        var invalid = new Decision(1,"已覆盖",1,"最多一个",1,"并非原话",0,"");
        var result = GradingService.validate(List.of(item,item),turns,new Judgment(List.of(covered,covered,invalid),""),List.of());
        assertThat(result.items()).hasSize(2).allMatch(m -> m.score()==0 && m.status().equals("待核查"));
    }

    @Test
    void preservesFollowUpEvidenceAndRejectsUnknownSource() {
        var invalid = new Decision(0,"已覆盖",1,"允许",0,"理由",3,"");
        var valid = new Decision(1,"已覆盖",1,"一个",1,"已补充",0,"");
        var result = GradingService.validate(List.of(item,item),turns,new Judgment(List.of(valid,invalid),""),List.of());
        assertThat(result.items().getFirst().status()).isEqualTo("待核查");
        assertThat(result.items().getLast().score()).isEqualTo(1);
        assertThat(result.items().getLast().turn()).isEqualTo(1);
    }

    @Test
    void retrievesRelevantMaterialAndIgnoresOtherSubjects() {
        var docs = List.of(new PassageSearch.Passage(1,"线程同步"), new PassageSearch.Passage(2,"HashMap 键比较依赖 equals"));
        assertThat(PassageSearch.rank("HashMap 的 equals 规则", docs, 2)).containsExactly(docs.getLast());
    }
}
