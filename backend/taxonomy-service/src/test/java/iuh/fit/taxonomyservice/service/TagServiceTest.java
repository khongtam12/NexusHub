package iuh.fit.taxonomyservice.service;

import iuh.fit.taxonomyservice.dto.request.AssignTagRequest;
import iuh.fit.taxonomyservice.dto.request.CreateTagRequest;
import iuh.fit.taxonomyservice.dto.response.TagResponse;
import iuh.fit.taxonomyservice.mapper.TaxonomyMapperImpl;
import iuh.fit.taxonomyservice.model.EntityType;
import iuh.fit.taxonomyservice.repository.TagAssignmentRepository;
import jakarta.persistence.EntityManager;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TagService.class, TaxonomyMapperImpl.class})
@TestPropertySource(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
class TagServiceTest {

    private static final String TENANT = "tenant-1";

    @Autowired
    private TagService tagService;
    @Autowired
    private TagAssignmentRepository assignmentRepository;
    @Autowired
    private EntityManager entityManager;

    private String urgentTagId;
    private String vipTagId;

    @BeforeEach
    void setUp() {
        urgentTagId = createTag("urgent");
        vipTagId = createTag("vip");
    }

    private String createTag(String name) {
        CreateTagRequest request = new CreateTagRequest();
        request.setEntityType(EntityType.CONTACT);
        request.setName(name);
        return tagService.createTag(TENANT, request).getId();
    }

    private void assign(String tagId, String entityId) {
        AssignTagRequest request = new AssignTagRequest();
        request.setEntityType(EntityType.CONTACT);
        request.setEntityId(entityId);
        request.setCreatedBy("user-1");
        tagService.assignTag(TENANT, tagId, request);
    }

    private Statistics statistics() {
        return entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
    }

    @Test
    void assignTag_persistsAssignmentPointingAtTheTag() {
        assign(urgentTagId, "contact-1");

        assertEquals(1, assignmentRepository.findByTagId(urgentTagId).size());
        assertEquals(urgentTagId, assignmentRepository.findByTagId(urgentTagId).get(0).getTag().getId());
    }

    @Test
    void assignTag_isIdempotentForTheSameEntity() {
        assign(urgentTagId, "contact-1");
        assign(urgentTagId, "contact-1");

        assertEquals(1, assignmentRepository.findByTagId(urgentTagId).size());
    }

    @Test
    void listTagsForEntity_returnsEveryTagOfThatEntity() {
        assign(urgentTagId, "contact-1");
        assign(vipTagId, "contact-1");
        assign(urgentTagId, "contact-2");

        List<TagResponse> tags = tagService.listTagsForEntity(TENANT, EntityType.CONTACT, "contact-1");

        assertEquals(2, tags.size());
        assertTrue(tags.stream().anyMatch(t -> t.getName().equals("urgent")));
        assertTrue(tags.stream().anyMatch(t -> t.getName().equals("vip")));
    }

    @Test
    void listEntityIdsForTag_returnsEntitiesCarryingThatTag() {
        assign(urgentTagId, "contact-1");
        assign(urgentTagId, "contact-2");
        assign(vipTagId, "contact-3");

        List<String> ids = tagService.listEntityIdsForTag(TENANT, urgentTagId, EntityType.CONTACT);

        assertEquals(2, ids.size());
        assertTrue(ids.containsAll(List.of("contact-1", "contact-2")));
    }

    @Test
    void unassignTag_removesOnlyThatAssignment() {
        assign(urgentTagId, "contact-1");
        assign(vipTagId, "contact-1");

        assertTrue(tagService.unassignTag(TENANT, urgentTagId, EntityType.CONTACT, "contact-1"));

        assertTrue(assignmentRepository.findByTagId(urgentTagId).isEmpty());
        assertEquals(1, assignmentRepository.findByTagId(vipTagId).size());
    }

    @Test
    void deleteTag_removesTagAndItsAssignments() {
        assign(urgentTagId, "contact-1");
        assign(urgentTagId, "contact-2");
        assign(vipTagId, "contact-1");

        assertTrue(tagService.deleteTag(TENANT, urgentTagId));

        assertTrue(assignmentRepository.findByTagId(urgentTagId).isEmpty());
        assertEquals(1, assignmentRepository.findByTagId(vipTagId).size());
        assertTrue(tagService.listTags(TENANT, EntityType.CONTACT).stream()
                .noneMatch(t -> t.getName().equals("urgent")));
    }

    /**
     * getTagsForEntities phai giu dung 2 truy van (1 cho assignments, 1 cho tag definitions)
     * bat ke co bao nhieu entity/tag -- neu ai do doi sang duyet assignment.getTag() truc tiep
     * thi so truy van se tang theo so tag va test nay se do.
     */
    @Test
    void getTagsForEntities_doesNotTriggerNPlusOneQueries() {
        assign(urgentTagId, "contact-1");
        assign(vipTagId, "contact-1");
        assign(urgentTagId, "contact-2");
        assign(vipTagId, "contact-2");
        assign(urgentTagId, "contact-3");
        entityManager.flush();
        entityManager.clear();

        Statistics statistics = statistics();
        statistics.clear();

        Map<String, List<TagResponse>> byEntity = tagService.getTagsForEntities(
                TENANT, EntityType.CONTACT, List.of("contact-1", "contact-2", "contact-3"));

        assertEquals(3, byEntity.size());
        assertEquals(2, byEntity.get("contact-1").size());
        assertEquals(2, byEntity.get("contact-2").size());
        assertEquals(1, byEntity.get("contact-3").size());
        assertEquals(2, statistics.getPrepareStatementCount(),
                "getTagsForEntities phai chay dung 2 cau truy van, khong duoc N+1");
    }

    @Test
    void getTagsForEntities_returnsEmptyMapForUnknownEntities() {
        assertTrue(tagService.getTagsForEntities(TENANT, EntityType.CONTACT, List.of("nope")).isEmpty());
        assertFalse(tagService.getTagsForEntities(TENANT, EntityType.CONTACT, List.of()).containsKey("x"));
    }
}
