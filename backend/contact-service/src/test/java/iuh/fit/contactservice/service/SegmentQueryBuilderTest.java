package iuh.fit.contactservice.service;

import iuh.fit.contactservice.model.SegmentRule;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SegmentQueryBuilderTest {

    private static final ObjectMapper OM = JsonMapper.builder().build();

    private static SegmentQueryBuilder.SqlFragment build(SegmentRule rule, Map<String, List<String>> tagMatchedIds) {
        return SegmentQueryBuilder.build(rule, SegmentFieldRegistry.CONTACT_FIELDS, tagMatchedIds, OM, Map.of());
    }

    private static SegmentRule group(SegmentRule... children) {
        return SegmentRule.builder().operator("AND").conditions(new ArrayList<>(List.of(children))).build();
    }

    private static SegmentRule tag(String tagId) {
        return SegmentRule.builder().type("TAG").tagId(tagId).build();
    }

    @Test
    void emptyRootGroupMatchesEveryRecord() {
        SegmentQueryBuilder.SqlFragment fragment = build(group(), Map.of());

        assertThat(fragment.sql()).isEqualTo("1 = 1");
        assertThat(fragment.params()).isEmpty();
    }

    @Test
    void emptyNestedGroupIsStillRejected() {
        assertThatThrownBy(() -> build(group(group()), Map.of()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("at least 1 condition");
    }

    @Test
    void tagConditionNeedsOnlyTagId() {
        SegmentQueryBuilder.SqlFragment fragment = build(group(tag("tag-1")), Map.of("tag-1", List.of("c1", "c2")));

        assertThat(fragment.sql()).isEqualTo("(id IN (?, ?))");
        assertThat(fragment.params()).containsExactly("c1", "c2");
    }

    @Test
    void tagWithNoTaggedContactsMatchesNothing() {
        SegmentQueryBuilder.SqlFragment fragment = build(group(tag("new-tag")), Map.of());

        assertThat(fragment.sql()).isEqualTo("(1 = 0)");
    }
}
