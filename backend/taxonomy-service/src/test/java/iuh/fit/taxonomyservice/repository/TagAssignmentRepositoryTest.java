package iuh.fit.taxonomyservice.repository;

import iuh.fit.taxonomyservice.model.EntityType;
import iuh.fit.taxonomyservice.model.TagAssignment;
import iuh.fit.taxonomyservice.model.TagDefinition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class TagAssignmentRepositoryTest {

    @Autowired
    private TagAssignmentRepository assignmentRepository;
    @Autowired
    private TagDefinitionRepository tagDefinitionRepository;

    private static final String TENANT = "tenant-1";

    private TagDefinition urgentTag;
    private TagDefinition vipTag;

    @BeforeEach
    void setUp() {
        urgentTag = tagDefinitionRepository.save(TagDefinition.builder()
                .tenantId(TENANT)
                .entityType(EntityType.CONTACT)
                .name("urgent")
                .build());
        vipTag = tagDefinitionRepository.save(TagDefinition.builder()
                .tenantId(TENANT)
                .entityType(EntityType.CONTACT)
                .name("vip")
                .build());

        assignmentRepository.save(assignment(urgentTag, EntityType.CONTACT, "contact-1"));
        assignmentRepository.save(assignment(urgentTag, EntityType.CONTACT, "contact-2"));
        assignmentRepository.save(assignment(urgentTag, EntityType.CONVERSATION, "conv-1"));
        assignmentRepository.save(assignment(vipTag, EntityType.CONTACT, "contact-1"));
    }

    private TagAssignment assignment(TagDefinition tag, EntityType entityType, String entityId) {
        return TagAssignment.builder()
                .tenantId(TENANT)
                .tag(tag)
                .entityType(entityType)
                .entityId(entityId)
                .createdBy("user-1")
                .build();
    }

    @Test
    void findByTenantIdAndEntityTypeAndEntityId_returnsAllTagsOfThatEntity() {
        List<TagAssignment> found = assignmentRepository
                .findByTenantIdAndEntityTypeAndEntityId(TENANT, EntityType.CONTACT, "contact-1");

        assertEquals(2, found.size());
        assertTrue(found.stream().allMatch(a -> a.getEntityId().equals("contact-1")));
    }

    @Test
    void findByTenantIdAndEntityTypeAndEntityIdIn_returnsAssignmentsOfAllRequestedEntities() {
        List<TagAssignment> found = assignmentRepository.findByTenantIdAndEntityTypeAndEntityIdIn(
                TENANT, EntityType.CONTACT, List.of("contact-1", "contact-2"));

        assertEquals(3, found.size());
    }

    @Test
    void findByTagIdAndEntityTypeAndEntityId_resolvesSingleAssignment() {
        assertTrue(assignmentRepository
                .findByTagIdAndEntityTypeAndEntityId(urgentTag.getId(), EntityType.CONTACT, "contact-1")
                .isPresent());
        assertTrue(assignmentRepository
                .findByTagIdAndEntityTypeAndEntityId(vipTag.getId(), EntityType.CONVERSATION, "conv-1")
                .isEmpty());
    }

    @Test
    void findByTagId_returnsEveryAssignmentOfThatTag() {
        assertEquals(3, assignmentRepository.findByTagId(urgentTag.getId()).size());
        assertEquals(1, assignmentRepository.findByTagId(vipTag.getId()).size());
    }

    @Test
    void findByTagIdAndEntityType_filtersByBoth() {
        assertEquals(2, assignmentRepository.findByTagIdAndEntityType(urgentTag.getId(), EntityType.CONTACT).size());
        assertEquals(1, assignmentRepository.findByTagIdAndEntityType(urgentTag.getId(), EntityType.CONVERSATION).size());
    }

    @Test
    void deleteByTagId_removesOnlyAssignmentsOfThatTag() {
        assignmentRepository.deleteByTagId(urgentTag.getId());

        assertTrue(assignmentRepository.findByTagId(urgentTag.getId()).isEmpty());
        assertEquals(1, assignmentRepository.findByTagId(vipTag.getId()).size());
        assertTrue(tagDefinitionRepository.findById(urgentTag.getId()).isPresent());
    }
}
